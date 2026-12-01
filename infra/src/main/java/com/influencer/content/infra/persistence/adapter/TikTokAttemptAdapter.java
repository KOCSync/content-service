package com.influencer.content.infra.persistence.adapter;

import com.influencer.content.core.application.port.out.TikTokAttemptPort;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.sql.Timestamp;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

@Component
public class TikTokAttemptAdapter implements TikTokAttemptPort {
    private final JdbcTemplate jdbc;
    public TikTokAttemptAdapter(JdbcTemplate jdbc) { this.jdbc = jdbc; }

    @Override
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public boolean reserve(Attempt a) {
        return jdbc.update("""
                INSERT INTO tiktok_posting_attempts
                (id, draft_id, campaign_id, koc_id, social_account_id, status, created_at, updated_at)
                VALUES (?, ?, ?, ?, ?, 'RESERVED', ?, ?) ON CONFLICT (draft_id) DO NOTHING
                """, a.id(), a.draftId(), a.campaignId(), a.kocId(), a.socialAccountId(),
                Timestamp.from(a.createdAt()), Timestamp.from(a.updatedAt())) == 1;
    }

    @Override
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public boolean replaceUncertain(UUID previousAttemptId, Attempt a) {
        return jdbc.update("""
                UPDATE tiktok_posting_attempts
                SET id=?, social_account_id=?, status='RESERVED', created_at=?, updated_at=?
                WHERE id=? AND draft_id=? AND koc_id=? AND campaign_id=?
                    AND status='UNCERTAIN' AND publish_id IS NULL
                """, a.id(), a.socialAccountId(), Timestamp.from(a.createdAt()), Timestamp.from(a.updatedAt()),
                previousAttemptId, a.draftId(), a.kocId(), a.campaignId()) == 1;
    }

    @Override
    @Transactional(readOnly = true)
    public Optional<Attempt> findByDraftId(UUID draftId) {
        return jdbc.query("SELECT * FROM tiktok_posting_attempts WHERE draft_id = ?", (r, n) ->
                new Attempt(r.getObject("id", UUID.class), r.getObject("draft_id", UUID.class),
                        r.getObject("campaign_id", UUID.class), r.getObject("koc_id", UUID.class),
                        r.getObject("social_account_id", UUID.class), r.getString("status"),
                        r.getString("publish_id"), r.getTimestamp("created_at").toInstant(),
                        r.getTimestamp("updated_at").toInstant()), draftId).stream().findFirst();
    }

    @Override
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public boolean setSubmitted(UUID id, String publishId, Instant now) {
        if (publishId == null || publishId.isBlank() || publishId.length() > 128) throw new IllegalArgumentException("Invalid publish ID");
        return jdbc.update("UPDATE tiktok_posting_attempts SET status='SUBMITTED', publish_id=?, updated_at=? WHERE id=? AND status='RESERVED'",
                publishId, Timestamp.from(now), id) == 1;
    }

    @Override
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public boolean markUncertain(UUID id, Instant now) {
        return jdbc.update("UPDATE tiktok_posting_attempts SET status='UNCERTAIN', updated_at=? WHERE id=? AND status='RESERVED'",
                Timestamp.from(now), id) == 1;
    }

    @Override
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public boolean releaseReservation(UUID id) {
        return jdbc.update(
                "DELETE FROM tiktok_posting_attempts WHERE id=? AND status='RESERVED' AND publish_id IS NULL",
                id) == 1;
    }
}
