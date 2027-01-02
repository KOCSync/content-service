package com.influencer.content.infra.persistence.entity;

import com.influencer.content.core.domain.model.ContentDraft;
import com.influencer.content.core.domain.model.PlatformType;
import com.influencer.content.core.domain.model.PostStatus;
import com.influencer.content.core.domain.model.PublishedPost;
import com.influencer.content.core.domain.model.PermanentFailureReason;
import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

class PersistenceEntityRoundTripTest {

    private static final Instant NOW = Instant.parse("2026-01-01T00:00:00Z");

    @Test
    void publishedPost_postNotFound_roundTrips() {
        PublishedPost post = PublishedPost.create(UUID.randomUUID(), UUID.randomUUID(),
                UUID.randomUUID(), UUID.randomUUID(), PlatformType.TIKTOK, null, NOW);
        post.markChecked(PostStatus.VERIFIED);
        post.markVerificationFailed(PermanentFailureReason.POST_NOT_FOUND, NOW);

        PublishedPost restored = PublishedPostEntity.from(post).toDomain();

        assertThat(restored.getVerificationFailureReason())
                .isEqualTo(PermanentFailureReason.POST_NOT_FOUND);
    }

    @Test
    void contentDraft_previousDraftId_roundTripsWithoutVideoCopy() {
        ContentDraft previous = ContentDraft.create(UUID.randomUUID(), UUID.randomUUID(),
                UUID.randomUUID(), UUID.randomUUID(), 4, "https://cdn.example.com/old.mp4", NOW);
        previous.storeVideo(previous.getId() + "/old.mp4", 42);
        ContentDraft next = ContentDraft.resubmit(previous, 5,
                "https://cdn.example.com/new.mp4", NOW.plusSeconds(1));

        ContentDraft restored = ContentDraftEntity.from(next).toDomain();

        assertThat(restored.getPreviousDraftId()).isEqualTo(previous.getId());
        assertThat(restored.getVersion()).isEqualTo(5);
        assertThat(restored.hasVideo()).isFalse();
    }

    @Test
    void contentDraft_videoDeletedAt_roundTripsAndApplyNeverClearsIt() {
        ContentDraft draft = ContentDraft.create(UUID.randomUUID(), UUID.randomUUID(),
                UUID.randomUUID(), UUID.randomUUID(), 1, "https://cdn.example.com/a.mp4", NOW);
        assertThat(ContentDraftEntity.from(draft).toDomain().isVideoDeleted()).isFalse();

        draft.markVideoDeleted(NOW.plusSeconds(5));
        draft.markVideoDeleted(NOW.plusSeconds(99));   // idempotent: giữ mốc đầu
        ContentDraftEntity entity = ContentDraftEntity.from(draft);
        assertThat(entity.toDomain().getVideoDeletedAt()).isEqualTo(NOW.plusSeconds(5));

        // bản domain cũ (chưa biết đã xoá) lưu đè không được mở lại tệp
        ContentDraft stale = ContentDraft.create(draft.getCampaignId(), null, null, draft.getKocId(), 1,
                "https://cdn.example.com/a.mp4", NOW);
        entity.apply(stale);
        assertThat(entity.toDomain().getVideoDeletedAt()).isEqualTo(NOW.plusSeconds(5));
    }
}
