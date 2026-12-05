package com.influencer.content.infra.youtube;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.influencer.content.core.application.port.out.YouTubeQueuePort;
import com.influencer.content.core.application.port.out.YouTubeGatewayPort.Settings;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.stereotype.Component;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.*;
import javax.crypto.Cipher;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.SecretKeySpec;

@Component
public class YouTubeQueueAdapter implements YouTubeQueuePort {
    private final JdbcTemplate jdbc;
    private final ObjectMapper json;
    private final String stateKey;
    public YouTubeQueueAdapter(JdbcTemplate jdbc, ObjectMapper json,
            @Value("${app.youtube.upload-state-key:${app.tiktok-media.signing-key:}}") String stateKey,
            @Value("${app.youtube.publishing-enabled:false}") boolean enabled) {
        if (enabled && (stateKey == null || stateKey.length() < 32)) throw new IllegalStateException("Configure YOUTUBE_UPLOAD_STATE_KEY or TIKTOK_MEDIA_SIGNING_KEY (32 characters minimum)");
        this.jdbc = jdbc; this.json = json; this.stateKey = stateKey;
    }
    @Override public Optional<Job> findByDraft(UUID id) {
        return jdbc.query("SELECT * FROM youtube_posting_jobs WHERE draft_id=?", mapper(), id).stream().findFirst();
    }
    @Override public Optional<Job> findByPost(UUID id) {
        return jdbc.query("SELECT * FROM youtube_posting_jobs WHERE post_id=?", mapper(), id).stream().findFirst();
    }
    @Override public boolean enqueue(Job j) {
        String settings;
        try { settings = json.writeValueAsString(j.settings()); } catch (Exception e) { throw new IllegalArgumentException("Invalid YouTube metadata"); }
        return jdbc.update("""
                INSERT INTO youtube_posting_jobs(id,draft_id,campaign_id,user_id,koc_id,account_id,post_id,settings,
                  media_size,media_fingerprint,status,next_attempt_at,created_at,updated_at)
                VALUES (?,?,?,?,?,?,?,?::jsonb,?,?,'QUEUED',?,?,?) ON CONFLICT DO NOTHING
                """, j.id(), j.draftId(), j.campaignId(), j.userId(), j.kocId(), j.accountId(), j.postId(), settings,
                j.size(), j.fingerprint(), time(j.nextAttemptAt()), time(j.createdAt()), time(j.updatedAt())) == 1;
    }
    @Override public Optional<Job> claim(Instant now) {
        return jdbc.query("""
                WITH due AS (
                  SELECT id FROM youtube_posting_jobs
                  WHERE (status IN ('QUEUED','UPLOADING','PROCESSING','WAITING_QUOTA','RETRYING')
                    OR (status='FAILED' AND last_error='DRAFT_OR_POST_CONFLICT'
                      AND video_id ~ '^[A-Za-z0-9_-]{11}$')) AND next_attempt_at <= ?
                    AND (lease_until IS NULL OR lease_until < ?) ORDER BY next_attempt_at,created_at
                  FOR UPDATE SKIP LOCKED LIMIT 1
                )
                UPDATE youtube_posting_jobs j SET lease_token=?,lease_until=?,
                  status=CASE WHEN j.status='FAILED' THEN 'PROCESSING' ELSE j.status END
                FROM due WHERE j.id=due.id RETURNING j.*
                """, mapper(), time(now), time(now), UUID.randomUUID(), time(now.plusSeconds(180))).stream().findFirst();
    }
    @Override public boolean progress(Job j, String status, String session, long offset, String video,
            int failures, Instant next, String error, Instant now) {
        return jdbc.update("""
                UPDATE youtube_posting_jobs SET status=?,upload_session_encrypted=?,uploaded_bytes=?,video_id=?,
                  failures=?,next_attempt_at=?,last_error=?,updated_at=?,lease_token=NULL,lease_until=NULL
                WHERE id=? AND lease_token=? AND lease_until > ?
                """, status, encrypt(session), offset, video, failures, time(next), error, time(now), j.id(), j.lease(), time(now)) == 1;
    }
    @Override public boolean retry(UUID id, UUID koc, Instant now) {
        return jdbc.update("""
                UPDATE youtube_posting_jobs SET status='RETRYING',failures=0,last_error=NULL,next_attempt_at=?,updated_at=?
                WHERE id=? AND koc_id=?
                  AND (status IN ('NEEDS_REAUTH','ACTION_REQUIRED','UPLOADED_PRIVATE')
                    OR (status='FAILED' AND last_error='COMPLIANCE_FAILED' AND uploaded_bytes=0
                      AND video_id IS NULL AND upload_session_encrypted IS NULL
                      AND EXISTS (SELECT 1 FROM published_posts p WHERE p.id=youtube_posting_jobs.post_id
                        AND p.status='VERIFIED' AND p.post_url IS NULL)))
                  AND (lease_until IS NULL OR lease_until < ?) AND next_attempt_at <= ?
                """, time(now), time(now), id, koc, time(now), time(now)) == 1;
    }
    private RowMapper<Job> mapper() {
        return (r, n) -> {
            Settings settings;
            try { settings = json.readValue(r.getString("settings"), Settings.class); }
            catch (Exception e) { throw new IllegalStateException("Stored YouTube metadata is invalid"); }
            return new Job(r.getObject("id", UUID.class), r.getObject("draft_id", UUID.class), r.getObject("campaign_id", UUID.class),
                    r.getObject("user_id", UUID.class), r.getObject("koc_id", UUID.class), r.getObject("account_id", UUID.class),
                    r.getObject("post_id", UUID.class), settings, r.getLong("media_size"), r.getString("media_fingerprint"),
                    r.getString("status"), decrypt(r.getString("upload_session_encrypted")), r.getLong("uploaded_bytes"),
                    r.getString("video_id"), r.getInt("failures"), r.getTimestamp("next_attempt_at").toInstant(),
                    r.getString("last_error"), r.getObject("lease_token", UUID.class), r.getTimestamp("created_at").toInstant(),
                    r.getTimestamp("updated_at").toInstant());
        };
    }
    private static Timestamp time(Instant value) { return Timestamp.from(value); }
    private SecretKeySpec key() throws Exception {
        if (stateKey == null || stateKey.length() < 32) throw new IllegalStateException("YouTube upload state key unavailable");
        return new SecretKeySpec(java.security.MessageDigest.getInstance("SHA-256")
                .digest(("KOCSync:YouTubeUploadSession:v1:" + stateKey).getBytes(java.nio.charset.StandardCharsets.UTF_8)), "AES");
    }
    private String encrypt(String value) {
        if (value == null) return null;
        try {
            byte[] nonce = new byte[12]; new java.security.SecureRandom().nextBytes(nonce);
            var cipher = Cipher.getInstance("AES/GCM/NoPadding"); cipher.init(Cipher.ENCRYPT_MODE, key(), new GCMParameterSpec(128, nonce));
            byte[] encrypted = cipher.doFinal(value.getBytes(java.nio.charset.StandardCharsets.UTF_8));
            return Base64.getEncoder().encodeToString(java.nio.ByteBuffer.allocate(nonce.length + encrypted.length).put(nonce).put(encrypted).array());
        } catch (Exception e) { throw new IllegalStateException("YouTube upload state encryption failed"); }
    }
    private String decrypt(String value) {
        if (value == null) return null;
        try {
            byte[] data = Base64.getDecoder().decode(value); if (data.length < 28) throw new IllegalArgumentException();
            var cipher = Cipher.getInstance("AES/GCM/NoPadding");
            cipher.init(Cipher.DECRYPT_MODE, key(), new GCMParameterSpec(128, Arrays.copyOfRange(data, 0, 12)));
            return new String(cipher.doFinal(Arrays.copyOfRange(data, 12, data.length)), java.nio.charset.StandardCharsets.UTF_8);
        } catch (Exception e) { throw new IllegalStateException("YouTube upload state decryption failed; check configured state key"); }
    }
}
