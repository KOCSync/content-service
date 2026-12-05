package com.influencer.content;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.influencer.content.core.application.port.out.YouTubeGatewayPort;
import com.influencer.content.core.application.port.out.YouTubeQueuePort.Job;
import com.influencer.content.infra.youtube.*;
import liquibase.*;
import liquibase.database.jvm.JdbcConnection;
import liquibase.resource.ClassLoaderResourceAccessor;
import org.junit.jupiter.api.*;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import java.time.*;
import java.util.*;
import java.util.concurrent.*;
import static org.assertj.core.api.Assertions.*;

@EnabledIfEnvironmentVariable(named="YOUTUBE_TEST_POSTGRES_URL",matches="jdbc:postgresql://127\\.0\\.0\\.1:[0-9]+/postgres")
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
class YouTubeQueuePostgresTest {
    private static final String KEY="synthetic-upload-state-key-minimum-32-characters";
    private final String schema="youtube_jobs_test_"+UUID.randomUUID().toString().replace("-","");
    private final Instant now=Instant.parse("2026-12-03T05:00:00Z");
    private JdbcTemplate admin,jdbc;
    private YouTubeQueueAdapter queue;
    private DriverManagerDataSource data;
    @BeforeAll void migrate() throws Exception {
        String url=System.getenv("YOUTUBE_TEST_POSTGRES_URL");
        admin=new JdbcTemplate(new DriverManagerDataSource(url,"kyc_e2e",""));admin.execute("CREATE SCHEMA "+schema);
        data=new DriverManagerDataSource(url+"?currentSchema="+schema,"kyc_e2e","");jdbc=new JdbcTemplate(data);
        jdbc.execute("CREATE TABLE content_drafts(id uuid PRIMARY KEY)");
        jdbc.execute("CREATE TABLE published_posts(id uuid PRIMARY KEY,draft_id uuid NOT NULL CONSTRAINT uq_published_posts_draft_id UNIQUE,platform varchar(20) NOT NULL,status varchar(30),post_url text)");
        try(var l=new Liquibase("db/changelog/changes/038-youtube-publishing.xml",new ClassLoaderResourceAccessor(),new JdbcConnection(data.getConnection()))) {l.update(new Contexts());}
        queue=new YouTubeQueueAdapter(jdbc,new ObjectMapper(),KEY,true);
    }
    @AfterAll void cleanup(){if(admin!=null)admin.execute("DROP SCHEMA IF EXISTS "+schema+" CASCADE");}
    @BeforeEach void clear(){jdbc.execute("TRUNCATE youtube_analytics_sync,youtube_video_analytics,youtube_posting_jobs,published_posts,content_drafts");}
    private Job fixture() {
        UUID draft=UUID.randomUUID(),post=UUID.randomUUID();
        jdbc.update("INSERT INTO content_drafts VALUES (?)",draft);
        jdbc.update("INSERT INTO published_posts VALUES (?,?,'YOUTUBE')",post,draft);
        return new Job(UUID.randomUUID(),draft,UUID.randomUUID(),UUID.randomUUID(),UUID.randomUUID(),UUID.randomUUID(),post,
                new YouTubeGatewayPort.Settings("Title","Description","public",false,false,true),1024,"a".repeat(64),"QUEUED",null,0,null,0,now,null,null,now,now);
    }
    @Test void sameDraftSupportsMultiplePlatformsButNeverDuplicatePlatform() {
        var j=fixture();jdbc.update("INSERT INTO published_posts VALUES (?,?,'TIKTOK')",UUID.randomUUID(),j.draftId());
        assertThatThrownBy(()->jdbc.update("INSERT INTO published_posts VALUES (?,?,'YOUTUBE')",UUID.randomUUID(),j.draftId()))
                .isInstanceOf(org.springframework.dao.DuplicateKeyException.class);
        assertThat(jdbc.queryForObject("SELECT count(*) FROM published_posts WHERE draft_id=?",Integer.class,j.draftId())).isEqualTo(2);
    }
    @Test void retryRequiresVerifiedUnpublishedPostAndCannotQueueTwice() {
        var j = fixture();
        assertThat(queue.enqueue(j)).isTrue();
        var claimed = queue.claim(now).orElseThrow();
        assertThat(queue.progress(claimed, "FAILED", null, 0, null, 0, now, "COMPLIANCE_FAILED", now)).isTrue();
        jdbc.update("UPDATE published_posts SET status='INVALID' WHERE id=?", j.postId());
        assertThat(queue.retry(j.id(), j.kocId(), now)).isFalse();
        jdbc.update("UPDATE published_posts SET status='VERIFIED' WHERE id=?", j.postId());
        assertThat(queue.retry(j.id(), j.kocId(), now)).isTrue();
        assertThat(queue.retry(j.id(), j.kocId(), now)).isFalse();
        assertThat(queue.findByDraft(j.draftId()).orElseThrow().status()).isEqualTo("RETRYING");
    }
    @Test void concurrentEnqueueAndClaimHaveOnlyOneWinner() throws Exception {
        var j=fixture();var pool=Executors.newFixedThreadPool(4);
        try {
            var inserts=new ArrayList<CompletableFuture<Boolean>>();
            for(int i=0;i<12;i++)inserts.add(CompletableFuture.supplyAsync(()->queue.enqueue(j),pool));
            CompletableFuture.allOf(inserts.toArray(CompletableFuture[]::new)).get(20,TimeUnit.SECONDS);
            assertThat(inserts.stream().filter(CompletableFuture::join).count()).isEqualTo(1);
            var claims=new ArrayList<CompletableFuture<Optional<Job>>>();
            for(int i=0;i<4;i++)claims.add(CompletableFuture.supplyAsync(()->queue.claim(now),pool));
            CompletableFuture.allOf(claims.toArray(CompletableFuture[]::new)).get(20,TimeUnit.SECONDS);
            assertThat(claims.stream().filter(f->f.join().isPresent()).count()).isEqualTo(1);
        }finally{pool.shutdownNow();}
    }
    @Test void encryptedSessionSurvivesRestartAndRejectsStaleLease() {
        var j=fixture();queue.enqueue(j);var claim=queue.claim(now).orElseThrow();
        String session="https://www.googleapis.com/upload/youtube/v3/videos?upload_id=secret-marker";
        assertThat(queue.progress(claim,"UPLOADING",session,0,null,0,now.plusSeconds(20),null,now)).isTrue();
        String encrypted=jdbc.queryForObject("SELECT upload_session_encrypted FROM youtube_posting_jobs WHERE id=?",String.class,j.id());
        assertThat(encrypted).doesNotContain("secret-marker","googleapis");
        var restarted=new YouTubeQueueAdapter(jdbc,new ObjectMapper(),KEY,true);
        assertThat(restarted.findByDraft(j.draftId()).orElseThrow().sessionUrl()).isEqualTo(session);
        assertThat(queue.progress(claim,"FAILED",null,0,null,0,now,null,now)).isFalse();
        assertThat(restarted.findByDraft(j.draftId()).orElseThrow().status()).isEqualTo("UPLOADING");
    }
    @Test void quotaWaitingIsNotClaimedBeforeItsReset() {
        var j=fixture();queue.enqueue(j);var claim=queue.claim(now).orElseThrow();
        var reset=Instant.parse("2026-12-03T08:00:05Z");
        queue.progress(claim,"WAITING_QUOTA",null,0,null,0,reset,"QUOTA_UPLOAD",now);
        assertThat(queue.claim(reset.minusSeconds(1))).isEmpty();assertThat(queue.claim(reset)).isPresent();
    }
    @Test void legacyUploadedConflictIsClaimedForFinalizationOnceAndKeepsItsVideo() {
        var j=fixture();queue.enqueue(j);var claim=queue.claim(now).orElseThrow();
        queue.progress(claim,"FAILED",null,1024,"abcdefghijk",0,now,"DRAFT_OR_POST_CONFLICT",now);
        var recovered=queue.claim(now).orElseThrow();
        assertThat(recovered.id()).isEqualTo(j.id());
        assertThat(recovered.status()).isEqualTo("PROCESSING");
        assertThat(recovered.videoId()).isEqualTo("abcdefghijk");
        assertThat(recovered.offset()).isEqualTo(1024);
        queue.progress(recovered,"ACTION_REQUIRED",null,1024,"abcdefghijk",0,now,"FINALIZATION_CONFLICT",now);
        assertThat(queue.claim(now.plusSeconds(300))).isEmpty();
    }
    @Test void unknownFailuresMissingVideoIdsAndUncertainRequestsAreNotAutomaticallyRecovered() {
        for(int i=0;i<4;i++) {
            var j=fixture();queue.enqueue(j);var claim=queue.claim(now).orElseThrow();
            String video=i==0?null:i==1?"invalid":"abcdefghijk";
            queue.progress(claim,i==3?"UNCERTAIN":"FAILED",null,0,video,0,now,
                    i==2?"UPLOAD_REJECTED":"DRAFT_OR_POST_CONFLICT",now);
            assertThat(queue.claim(now.plusSeconds(300))).isEmpty();
        }
    }
    @Test void concurrentWorkersRecoverOnlyOneLeaseForTheSameUploadedFailure() throws Exception {
        var j=fixture();queue.enqueue(j);var claim=queue.claim(now).orElseThrow();
        queue.progress(claim,"FAILED",null,1024,"abcdefghijk",0,now,"DRAFT_OR_POST_CONFLICT",now);
        var pool=Executors.newFixedThreadPool(4);
        try {
            var claims=new ArrayList<CompletableFuture<Optional<Job>>>();
            for(int i=0;i<8;i++)claims.add(CompletableFuture.supplyAsync(()->queue.claim(now),pool));
            CompletableFuture.allOf(claims.toArray(CompletableFuture[]::new)).get(20,TimeUnit.SECONDS);
            assertThat(claims.stream().filter(f->f.join().isPresent()).count()).isEqualTo(1);
            assertThat(queue.findByDraft(j.draftId()).orElseThrow().videoId()).isEqualTo("abcdefghijk");
        }finally{pool.shutdownNow();}
    }
    @Test void emptyAnalyticsResponseRetainsPreviouslyAvailableRowsAndThrottlesRefresh() {
        var j=fixture();var cache=new YouTubeAnalyticsCacheAdapter(jdbc);
        assertThat(cache.claim(j.postId(),now)).isTrue();assertThat(cache.claim(j.postId(),now)).isFalse();
        cache.success(j.postId(),List.of(new YouTubeGatewayPort.AnalyticsDay("2026-12-01",10,2,12,1)),now);
        assertThat(cache.claim(j.postId(),now.plusSeconds(3599))).isFalse();
        assertThat(cache.claim(j.postId(),now.plusSeconds(3600))).isTrue();
        cache.success(j.postId(),List.of(),now.plusSeconds(3600));
        assertThat(cache.read(j.postId(),LocalDate.parse("2026-11-01")).rows()).hasSize(1);
        cache.failed(j.postId(),"QUOTA_ANALYTICS",now.plusSeconds(86400));
        assertThat(cache.read(j.postId(),LocalDate.parse("2026-11-01")).rows().get(0).views()).isEqualTo(10);
    }
}
