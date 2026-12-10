package com.influencer.content.infra.persistence.adapter;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.influencer.content.core.application.port.out.EngagementRuleAuditStore;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

@Repository
public class EngagementRuleAuditJdbcAdapter implements EngagementRuleAuditStore {
    private static final String SELECT = """
            SELECT a.*, r.moderator_id, r.reason, r.reviewed_at
            FROM engagement_rule_audits a LEFT JOIN engagement_rule_reviews r ON r.audit_id = a.id
            """;
    private final JdbcTemplate jdbc;
    private final ObjectMapper json;

    public EngagementRuleAuditJdbcAdapter(JdbcTemplate jdbc, ObjectMapper json) {
        this.jdbc = jdbc;
        this.json = json;
    }

    @Override
    public Optional<Audit> latest(UUID postId) {
        return jdbc.query(SELECT + " WHERE a.post_id = ? ORDER BY a.computed_at DESC, a.id DESC LIMIT 1",
                this::map, postId).stream().findFirst();
    }

    @Override
    @Transactional
    public Audit saveOrReuse(Audit candidate, Instant cutoff) {
        jdbc.queryForObject("SELECT id FROM published_posts WHERE id = ? FOR UPDATE", UUID.class, candidate.postId());
        var existing = latest(candidate.postId()).filter(audit -> audit.computedAt().isAfter(cutoff)
                && audit.evidence().config().version().equals(candidate.evidence().config().version()));
        if (existing.isPresent()) return existing.get();
        jdbc.update("""
                INSERT INTO engagement_rule_audits (id, post_id, computed_at, evidence, summary_status)
                VALUES (?, ?, ?, CAST(? AS jsonb), ?)
                """, candidate.id(), candidate.postId(), Timestamp.from(candidate.computedAt()),
                serialize(candidate.evidence()), candidate.summaryStatus());
        return candidate;
    }

    @Override
    public void completeSummary(UUID id, String text, String status) {
        jdbc.update("UPDATE engagement_rule_audits SET summary = ?, summary_status = ? WHERE id = ? AND summary_status = 'PENDING'",
                text, status, id);
    }

    @Override
    public Optional<Audit> find(UUID postId, UUID assessmentId) {
        return jdbc.query(SELECT + " WHERE a.post_id = ? AND a.id = ?", this::map, postId, assessmentId)
                .stream().findFirst();
    }

    @Override
    @Transactional
    public Optional<Audit> review(UUID postId, UUID assessmentId, Review review) {
        jdbc.update("""
                INSERT INTO engagement_rule_reviews (audit_id, moderator_id, reason, reviewed_at)
                SELECT id, ?, ?, ? FROM engagement_rule_audits WHERE id = ? AND post_id = ?
                ON CONFLICT (audit_id) DO NOTHING
                """, review.moderatorId(), review.reason(), Timestamp.from(review.reviewedAt()), assessmentId, postId);
        return find(postId, assessmentId);
    }

    private Audit map(ResultSet row, int rowNum) throws SQLException {
        UUID moderator = row.getObject("moderator_id", UUID.class);
        Review review = moderator == null ? null : new Review(moderator, row.getString("reason"),
                row.getTimestamp("reviewed_at").toInstant());
        try {
            return new Audit(row.getObject("id", UUID.class), row.getObject("post_id", UUID.class),
                    row.getTimestamp("computed_at").toInstant(), json.readValue(row.getString("evidence"), Evidence.class),
                    row.getString("summary"), row.getString("summary_status"), review);
        } catch (JsonProcessingException error) {
            throw new SQLException("Cannot read engagement audit evidence", error);
        }
    }

    private String serialize(Evidence evidence) {
        try {
            return json.writeValueAsString(evidence);
        } catch (JsonProcessingException error) {
            throw new IllegalStateException("Cannot serialize engagement audit evidence", error);
        }
    }
}
