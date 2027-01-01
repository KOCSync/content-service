package com.influencer.content.infra.persistence.adapter;

import com.influencer.content.core.application.port.out.TaskKpiPostPort;
import com.influencer.content.core.domain.model.PlatformType;
import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.Collection;
import java.util.List;
import java.util.UUID;

/**
 * Native SQL cho job đo KPI nhiệm vụ. Cột {@code kpi_reported_at} không map vào
 * {@code PublishedPostEntity} — chỉ job này đọc/ghi, save() của entity không đụng tới.
 * Thời gian lưu {@code timestamp} không múi giờ = UTC (cùng quy ước {@code published_at}).
 */
@Component
public class TaskKpiPostPersistenceAdapter implements TaskKpiPostPort {

    /** Bài "chưa báo": chưa có mốc, hoặc mốc cũ hơn published_at (bài INVALID được đăng lại). */
    static final String UNREPORTED = "(%1$s.kpi_reported_at IS NULL OR %1$s.kpi_reported_at < %1$s.published_at)";

    static final String CANDIDATES_SQL = """
            SELECT p.id, d.task_id, p.koc_id, p.campaign_id, p.platform, p.external_post_id,
                   p.post_url, p.published_at
            FROM published_posts p
            JOIN content_drafts d ON d.id = p.draft_id
            WHERE p.status = 'VERIFIED'
              AND p.post_url IS NOT NULL
              AND d.task_id IN (
                  SELECT d2.task_id
                  FROM published_posts p2
                  JOIN content_drafts d2 ON d2.id = p2.draft_id
                  WHERE p2.status = 'VERIFIED'
                    AND p2.post_url IS NOT NULL
                    AND d2.task_id IS NOT NULL
                    AND %s)
            ORDER BY d.task_id, p.id
            """.formatted(UNREPORTED.formatted("p2"));

    static final String MARK_SQL = """
            UPDATE published_posts p
               SET kpi_reported_at = :reportedAt
             WHERE p.id IN (:ids)
               AND p.status = 'VERIFIED'
               AND %s
            """.formatted(UNREPORTED.formatted("p"));

    @PersistenceContext
    private EntityManager em;

    @Override
    @Transactional(readOnly = true)
    @SuppressWarnings("unchecked")
    public List<TaskPost> findVerifiedPostsOfUnreportedTasks() {
        List<Object[]> rows = em.createNativeQuery(CANDIDATES_SQL).getResultList();
        return rows.stream().map(TaskKpiPostPersistenceAdapter::toTaskPost).toList();
    }

    @Override
    @Transactional
    public int markReported(Collection<UUID> postIds, Instant reportedAt) {
        if (postIds == null || postIds.isEmpty()) return 0;
        return em.createNativeQuery(MARK_SQL)
                .setParameter("reportedAt", LocalDateTime.ofInstant(reportedAt, ZoneOffset.UTC))
                .setParameter("ids", postIds)
                .executeUpdate();
    }

    static TaskPost toTaskPost(Object[] r) {
        return new TaskPost(
                AiIngestSourceAdapter.toUuid(r[0]),
                AiIngestSourceAdapter.toUuid(r[1]),
                AiIngestSourceAdapter.toUuid(r[2]),
                AiIngestSourceAdapter.toUuid(r[3]),
                r[4] == null ? null : PlatformType.valueOf(r[4].toString()),
                r[5] == null ? null : r[5].toString(),
                r[6] == null ? null : r[6].toString(),
                AiIngestSourceAdapter.toInstant(r[7]));
    }
}
