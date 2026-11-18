package com.influencer.content.core.domain.model;

import com.influencer.content.core.domain.exception.BadRequestException;
import com.influencer.content.core.domain.exception.ConflictException;
import org.junit.jupiter.api.Test;

import java.time.Duration;
import java.time.Instant;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** A5 — nghĩa vụ đăng bài gắn với 1 lô hàng: deadline + đếm bài đạt. */
class PublishingObligationTest {

    private static final Instant NOW = Instant.parse("2026-01-01T00:00:00Z");
    private static final UUID SHIPMENT_ID = UUID.randomUUID();
    private static final UUID CAMPAIGN_ID = UUID.randomUUID();
    private static final UUID KOC_ID = UUID.randomUUID();

    private PublishingObligation open(int requiredPosts, int durationDays) {
        return PublishingObligation.create(SHIPMENT_ID, CAMPAIGN_ID, KOC_ID,
                requiredPosts, durationDays, NOW);
    }

    @Test
    void taoMoi_deadlineBangCongDurationDays() {
        PublishingObligation obligation = open(1, 7);

        assertThat(obligation.getDeadline()).isEqualTo(NOW.plus(Duration.ofDays(7)));
        assertThat(obligation.getStatus()).isEqualTo(ObligationStatus.OPEN);
        assertThat(obligation.getVerifiedPostCount()).isZero();
        assertThat(obligation.getRequiredPosts()).isEqualTo(1);
    }

    @Test
    void taoMoi_requiredPostsAm1_throws() {
        assertThatThrownBy(() -> open(0, 7))
                .isInstanceOf(BadRequestException.class)
                .hasMessageContaining("requiredPosts");
    }

    @Test
    void taoMoi_durationAm1_throws() {
        assertThatThrownBy(() -> open(1, 0))
                .isInstanceOf(BadRequestException.class)
                .hasMessageContaining("campaignDurationDays");
    }

    @Test
    void confirmPost_truocDeadline_tangCountVanOpen() {
        PublishingObligation obligation = open(2, 7);

        obligation.confirmPost(NOW.plus(Duration.ofDays(1)));

        assertThat(obligation.getVerifiedPostCount()).isEqualTo(1);
        assertThat(obligation.getStatus()).isEqualTo(ObligationStatus.OPEN);
    }

    @Test
    void confirmPost_datRequiredPosts_chuyenFulfilled() {
        PublishingObligation obligation = open(1, 7);

        obligation.confirmPost(NOW.plus(Duration.ofHours(1)));

        assertThat(obligation.getStatus()).isEqualTo(ObligationStatus.FULFILLED);
    }

    @Test
    void confirmPost_baiThuHaiMoiFulfilled() {
        PublishingObligation obligation = open(2, 7);

        obligation.confirmPost(NOW.plus(Duration.ofHours(1)));
        assertThat(obligation.getStatus()).isEqualTo(ObligationStatus.OPEN);

        obligation.confirmPost(NOW.plus(Duration.ofHours(2)));
        assertThat(obligation.getStatus()).isEqualTo(ObligationStatus.FULFILLED);
        assertThat(obligation.getVerifiedPostCount()).isEqualTo(2);
    }

    @Test
    void confirmPost_khiDaFulfilled_throws() {
        PublishingObligation obligation = open(1, 7);
        obligation.confirmPost(NOW.plus(Duration.ofHours(1)));

        assertThatThrownBy(() -> obligation.confirmPost(NOW.plus(Duration.ofHours(2))))
                .isInstanceOf(ConflictException.class)
                .hasMessageContaining("OPEN");
    }

    @Test
    void confirmPost_khiDaBreached_throws() {
        PublishingObligation obligation = open(1, 7);
        obligation.markBreached(NOW.plus(Duration.ofDays(8)));

        assertThatThrownBy(() -> obligation.confirmPost(NOW.plus(Duration.ofDays(9))))
                .isInstanceOf(ConflictException.class)
                .hasMessageContaining("OPEN");
    }

    @Test
    void confirmPost_vuotDeadline_throws() {
        PublishingObligation obligation = open(1, 7);

        assertThatThrownBy(() -> obligation.confirmPost(NOW.plus(Duration.ofDays(8))))
                .isInstanceOf(ConflictException.class)
                .hasMessageContaining("deadline");
        assertThat(obligation.getVerifiedPostCount()).isZero();
    }

    @Test
    void confirmPost_bangDeadline_vanChoPhep() {
        PublishingObligation obligation = open(1, 7);

        obligation.confirmPost(NOW.plus(Duration.ofDays(7)));

        assertThat(obligation.getStatus()).isEqualTo(ObligationStatus.FULFILLED);
    }

    @Test
    void markBreached_chuaQuaHan_false() {
        PublishingObligation obligation = open(1, 7);

        assertThat(obligation.markBreached(NOW.plus(Duration.ofDays(7)))).isFalse();
        assertThat(obligation.getStatus()).isEqualTo(ObligationStatus.OPEN);
    }

    @Test
    void markBreached_quaHanVanOpen_true() {
        PublishingObligation obligation = open(1, 7);

        assertThat(obligation.markBreached(NOW.plus(Duration.ofDays(7)).plusNanos(1))).isTrue();
        assertThat(obligation.getStatus()).isEqualTo(ObligationStatus.BREACHED);
    }

    @Test
    void markBreached_daFulfilled_false() {
        PublishingObligation obligation = open(1, 7);
        obligation.confirmPost(NOW.plus(Duration.ofHours(1)));

        assertThat(obligation.markBreached(NOW.plus(Duration.ofDays(8)))).isFalse();
        assertThat(obligation.getStatus()).isEqualTo(ObligationStatus.FULFILLED);
    }

    @Test
    void markBreached_daBreached_lanNua_false() {
        PublishingObligation obligation = open(1, 7);
        obligation.markBreached(NOW.plus(Duration.ofDays(8)));

        assertThat(obligation.markBreached(NOW.plus(Duration.ofDays(9)))).isFalse();
        assertThat(obligation.getStatus()).isEqualTo(ObligationStatus.BREACHED);
    }

    @Test
    void restore_docDung() {
        PublishingObligation restored = PublishingObligation.restore(
                UUID.randomUUID(), SHIPMENT_ID, CAMPAIGN_ID, KOC_ID, 3, 1,
                NOW.plus(Duration.ofDays(7)), ObligationStatus.BREACHED, NOW);

        assertThat(restored.getRequiredPosts()).isEqualTo(3);
        assertThat(restored.getVerifiedPostCount()).isEqualTo(1);
        assertThat(restored.getStatus()).isEqualTo(ObligationStatus.BREACHED);
    }
}
