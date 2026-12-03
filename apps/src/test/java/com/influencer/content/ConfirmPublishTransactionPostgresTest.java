package com.influencer.content;

import com.influencer.content.core.application.port.out.*;
import com.influencer.content.core.application.service.PostService;
import com.influencer.content.core.application.port.in.ManagePostUseCase;
import com.influencer.content.core.domain.model.*;
import com.influencer.content.infra.persistence.adapter.*;
import com.influencer.content.infra.persistence.repository.*;
import org.junit.jupiter.api.*;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.data.jpa.repository.support.JpaRepositoryFactory;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.springframework.orm.jpa.*;
import org.springframework.orm.jpa.vendor.HibernateJpaVendorAdapter;
import java.time.*;
import java.util.*;
import java.util.concurrent.*;
import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;
import static org.mockito.ArgumentMatchers.*;

/** Real PostgreSQL, Hibernate repositories/row locks and the production transaction adapter. */
@EnabledIfEnvironmentVariable(named="YOUTUBE_TEST_POSTGRES_URL", matches="jdbc:postgresql://127\\.0\\.0\\.1:[0-9]+/postgres")
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
class ConfirmPublishTransactionPostgresTest {
    private final String schema = "confirm_tx_test_" + UUID.randomUUID().toString().replace("-", "");
    private final Instant now = Instant.parse("2026-12-03T10:00:00Z");
    private final UUID campaign = UUID.randomUUID(), business = UUID.randomUUID(), koc = UUID.randomUUID(), user = UUID.randomUUID();
    private JdbcTemplate admin;
    private LocalContainerEntityManagerFactoryBean factory;
    private BatchTransactionAdapter transactions;
    private PublishedPostPersistenceAdapter posts;
    private ObligationPersistenceAdapter obligations;
    private PostService service;
    private ContentAuditLogPort audit;
    private PlatformVideoQueryPort youtube;
    private PublishedPost post;
    private PublishingObligation obligation;

    @BeforeAll void start() {
        String url = System.getenv("YOUTUBE_TEST_POSTGRES_URL");
        admin = new JdbcTemplate(new DriverManagerDataSource(url, "kyc_e2e", ""));
        admin.execute("CREATE SCHEMA " + schema);
        var data = new DriverManagerDataSource(url + "?currentSchema=" + schema, "kyc_e2e", "");
        factory = new LocalContainerEntityManagerFactoryBean();
        factory.setDataSource(data);
        factory.setPackagesToScan("com.influencer.content.infra.persistence.entity");
        factory.setJpaVendorAdapter(new HibernateJpaVendorAdapter());
        factory.setJpaPropertyMap(Map.of("hibernate.hbm2ddl.auto", "create-drop", "hibernate.default_schema", schema));
        factory.afterPropertiesSet();
        var emf = Objects.requireNonNull(factory.getObject());
        transactions = new BatchTransactionAdapter(new JpaTransactionManager(emf));
        var repositories = new JpaRepositoryFactory(SharedEntityManagerCreator.createSharedEntityManager(emf));
        posts = new PublishedPostPersistenceAdapter(repositories.getRepository(PublishedPostJpaRepository.class),
                repositories.getRepository(PostPerformanceSnapshotJpaRepository.class));
        obligations = new ObligationPersistenceAdapter(repositories.getRepository(ObligationJpaRepository.class));
    }

    @AfterAll void stop() {
        if (factory != null) factory.destroy();
        if (admin != null) admin.execute("DROP SCHEMA IF EXISTS " + schema + " CASCADE");
    }

    @BeforeEach void seed() {
        admin.execute("TRUNCATE " + schema + ".published_posts," + schema + ".publishing_obligations CASCADE");
        audit = mock(ContentAuditLogPort.class);
        youtube = mock(PlatformVideoQueryPort.class);
        when(youtube.fetchVideoInfo(koc, "Abc_def-123")).thenReturn(
                new PlatformVideoQueryPort.VideoInfo(true, true, "Owned fixture", "", List.of(), 1, 1, 0, null));
        var kocs = mock(KocResolvePort.class); when(kocs.resolveKocId(user)).thenReturn(koc);
        var agreements = mock(CampaignAgreementPort.class); when(agreements.existsJoined(campaign, koc)).thenReturn(true);
        var shipments = mock(ShipmentRepositoryPort.class);
        when(shipments.findById(any())).thenThrow(new AssertionError("No shipment lookup is valid for this fixture"));
        PlatformCapabilityPort capabilities = () -> Map.of(PlatformType.YOUTUBE,
                new PlatformCapabilityPort.Capability(PlatformType.YOUTUBE, "YouTube", true, true));
        service = new PostService(mock(DraftRepositoryPort.class), posts, mock(ComplianceCheckRepositoryPort.class),
                kocs, mock(EventBusPort.class), obligations, Map.of(PlatformType.YOUTUBE, youtube), shipments,
                agreements, mock(PostPerformanceRepositoryPort.class), mock(KocReputationPort.class), audit,
                Clock.fixed(now, ZoneOffset.UTC), capabilities, Duration.ofDays(7), PlatformApiRateLimiterPort.NO_OP, transactions);
        obligation = PublishingObligation.createWithoutShipment(campaign, koc, business, 1, 7, now);
        post = PublishedPost.create(UUID.randomUUID(), campaign, business, koc, PlatformType.YOUTUBE, obligation.getId(), now);
        post.markChecked(PostStatus.VERIFIED);
        transactions.requiresNew(() -> { obligations.save(obligation); posts.save(post); });
    }

    private ManagePostUseCase.ConfirmPublishResult confirm() {
        return service.confirmPublish(user, post.getId(),
                new ManagePostUseCase.ConfirmPublishCommand("https://www.youtube.com/shorts/Abc_def-123"));
    }

    @Test void noSampleConfirmationAndRepeatedRequestCommitExactlyOnce() {
        assertThat(confirm().post().getPostUrl()).isEqualTo("https://www.youtube.com/watch?v=Abc_def-123");
        confirm();
        assertThat(obligations.findById(obligation.getId()).orElseThrow().getVerifiedPostCount()).isEqualTo(1);
        verify(youtube, times(1)).fetchVideoInfo(koc, "Abc_def-123");
    }

    @Test void failureAfterPostAndObligationWritesRollsBackBoth() {
        doThrow(new IllegalStateException("synthetic audit failure")).when(audit).append(any());
        assertThatThrownBy(this::confirm).hasMessage("synthetic audit failure");
        var stored = obligations.findById(obligation.getId()).orElseThrow();
        assertThat(stored.getStatus()).isEqualTo(ObligationStatus.OPEN);
        assertThat(stored.getVerifiedPostCount()).isZero();
        assertThat(posts.findById(post.getId()).orElseThrow().getPostUrl()).isNull();
        reset(audit);
        assertThat(confirm().post().getPostUrl()).isNotNull();
    }

    @Test void legacyNoSampleHalfWriteUsesExistingCreditWithoutReopeningTheObligation() {
        obligation.confirmPost(now);
        transactions.requiresNew(() -> obligations.save(obligation));
        assertThat(confirm().post().getPostUrl()).isNotNull();
        var stored = obligations.findById(obligation.getId()).orElseThrow();
        assertThat(stored.getStatus()).isEqualTo(ObligationStatus.FULFILLED);
        assertThat(stored.getVerifiedPostCount()).isEqualTo(1);
    }

    @Test void concurrentRetriesSerializeOnTheSamePostAndDoNotDoubleCount() throws Exception {
        var pool = Executors.newFixedThreadPool(2);
        try {
            var first = CompletableFuture.supplyAsync(this::confirm, pool);
            var second = CompletableFuture.supplyAsync(this::confirm, pool);
            assertThat(first.get(30, TimeUnit.SECONDS).post().getPostUrl()).isNotNull();
            assertThat(second.get(30, TimeUnit.SECONDS).post().getPostUrl()).isNotNull();
            assertThat(obligations.findById(obligation.getId()).orElseThrow().getVerifiedPostCount()).isEqualTo(1);
            verify(youtube, times(1)).fetchVideoInfo(koc, "Abc_def-123");
        } finally { pool.shutdownNow(); }
    }

    @Test void twoDifferentPostsCannotConsumeTheSameLegacyOrphanCredit() throws Exception {
        obligation.confirmPost(now);
        var another = PublishedPost.create(UUID.randomUUID(), campaign, business, koc, PlatformType.YOUTUBE, obligation.getId(), now);
        another.markChecked(PostStatus.VERIFIED);
        transactions.requiresNew(() -> { obligations.save(obligation); posts.save(another); });
        var bothVerified = new CountDownLatch(2);
        when(youtube.fetchVideoInfo(eq(koc), anyString())).thenAnswer(call -> {
            bothVerified.countDown();
            if (!bothVerified.await(5, TimeUnit.SECONDS)) throw new IllegalStateException("Verification fixture timed out");
            return new PlatformVideoQueryPort.VideoInfo(true, true, "Owned fixture", "", List.of(), 1, 1, 0, null);
        });
        var pool = Executors.newFixedThreadPool(2);
        try {
            var attempts = List.of(post, another).stream().map(candidate -> CompletableFuture.supplyAsync(() -> {
                try {
                    service.confirmPublish(user, candidate.getId(), new ManagePostUseCase.ConfirmPublishCommand(
                            "https://youtu.be/" + (candidate == post ? "Abc_def-123" : "Def_ghi-456")));
                    return true;
                } catch (com.influencer.content.core.domain.exception.ConflictException e) { return false; }
            }, pool)).toList();
            int successful = 0;
            for (var attempt : attempts) if (attempt.get(30, TimeUnit.SECONDS)) successful++;
            assertThat(successful).isEqualTo(1);
            assertThat(posts.findByCampaignIdAndKocId(campaign, koc).stream()
                    .filter(p -> p.getPostUrl() != null).count()).isEqualTo(1);
            assertThat(obligations.findById(obligation.getId()).orElseThrow().getVerifiedPostCount()).isEqualTo(1);
        } finally { pool.shutdownNow(); }
    }
}
