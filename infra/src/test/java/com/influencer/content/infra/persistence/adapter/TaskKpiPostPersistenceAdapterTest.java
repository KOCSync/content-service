package com.influencer.content.infra.persistence.adapter;

import com.influencer.content.core.domain.model.PlatformType;
import org.junit.jupiter.api.Test;

import java.sql.Timestamp;
import java.time.Instant;
import java.time.LocalDateTime;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

class TaskKpiPostPersistenceAdapterTest {

    @Test
    void candidateSqlOnlyVerifiedPostsOfTasksWithUnreportedOrRepublishedPost() {
        String sql = TaskKpiPostPersistenceAdapter.CANDIDATES_SQL;
        assertThat(sql).contains("JOIN content_drafts d ON d.id = p.draft_id",
                "p.status = 'VERIFIED'", "p2.status = 'VERIFIED'", "d2.task_id IS NOT NULL",
                "p.post_url IS NOT NULL", "p2.post_url IS NOT NULL",
                "(p2.kpi_reported_at IS NULL OR p2.kpi_reported_at < p2.published_at)",
                "ORDER BY d.task_id, p.id");
        assertThat(sql).doesNotContain("%");
    }

    @Test
    void markSqlIsConditionalSoReRunsKeepFirstTimestamp() {
        String sql = TaskKpiPostPersistenceAdapter.MARK_SQL;
        assertThat(sql).contains("SET kpi_reported_at = :reportedAt", "p.id IN (:ids)",
                "p.status = 'VERIFIED'", "(p.kpi_reported_at IS NULL OR p.kpi_reported_at < p.published_at)");
        assertThat(sql).doesNotContain("%");
    }

    @Test
    void mapsRowWithUtcTimestampAndNullableColumns() {
        UUID post = UUID.randomUUID();
        UUID task = UUID.randomUUID();
        UUID koc = UUID.randomUUID();
        var row = TaskKpiPostPersistenceAdapter.toTaskPost(new Object[]{post, task.toString(), koc, null,
                "YOUTUBE", null, "https://youtu.be/x", Timestamp.valueOf(LocalDateTime.of(2027, 1, 1, 10, 0))});

        assertThat(row.postId()).isEqualTo(post);
        assertThat(row.taskId()).isEqualTo(task);
        assertThat(row.kocId()).isEqualTo(koc);
        assertThat(row.campaignId()).isNull();
        assertThat(row.platform()).isEqualTo(PlatformType.YOUTUBE);
        assertThat(row.externalPostId()).isNull();
        assertThat(row.postUrl()).isEqualTo("https://youtu.be/x");
        assertThat(row.publishedAt()).isEqualTo(Instant.parse("2027-01-01T10:00:00Z"));
    }
}
