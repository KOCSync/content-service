package com.influencer.content.core.application.service;

import com.influencer.content.core.domain.exception.CampaignClosedException;
import com.influencer.content.core.domain.exception.VerificationTemporarilyUnavailableException;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class CampaignOpenGuardTest {

    private static final UUID CAMPAIGN = UUID.randomUUID();

    @ParameterizedTest
    @ValueSource(strings = {"CANCELLED", "COMPLETED", "cancelled", " completed "})
    void campaignDaDungHoacKetThuc_tra422(String status) {
        assertThatThrownBy(() -> new CampaignOpenGuard(id -> status).assertOpen(CAMPAIGN))
                .isInstanceOf(CampaignClosedException.class)
                .hasMessage("Chiến dịch đã dừng/kết thúc");
    }

    @ParameterizedTest
    @ValueSource(strings = {"ACTIVE", "READY_TO_RECRUIT", "DRAFT"})
    void campaignChuaDung_choQua(String status) {
        assertThatCode(() -> new CampaignOpenGuard(id -> status).assertOpen(CAMPAIGN)).doesNotThrowAnyException();
    }

    @Test
    void khongDocDuocTrangThai_khongChoQua503() {
        assertThatThrownBy(() -> new CampaignOpenGuard(id -> null).assertOpen(CAMPAIGN))
                .isInstanceOf(VerificationTemporarilyUnavailableException.class);
        assertThatThrownBy(() -> new CampaignOpenGuard(id -> " ").assertOpen(CAMPAIGN))
                .isInstanceOf(VerificationTemporarilyUnavailableException.class);
        assertThatThrownBy(() -> new CampaignOpenGuard(id -> {
            throw new VerificationTemporarilyUnavailableException("timeout", null);
        }).assertOpen(CAMPAIGN)).isInstanceOf(VerificationTemporarilyUnavailableException.class);
    }

    @ParameterizedTest
    @ValueSource(strings = {"CANCELLED", " cancelled "})
    void assertNotStopped_campaignDaDung_tra422(String status) {
        assertThatThrownBy(() -> new CampaignOpenGuard(id -> status).assertNotStopped(CAMPAIGN))
                .isInstanceOf(CampaignClosedException.class)
                .hasMessage("Chiến dịch đã dừng");
    }

    @ParameterizedTest
    @ValueSource(strings = {"COMPLETED", "ACTIVE", "READY_TO_RECRUIT", "DRAFT"})
    void assertNotStopped_chuaDung_choQua(String status) {
        assertThatCode(() -> new CampaignOpenGuard(id -> status).assertNotStopped(CAMPAIGN)).doesNotThrowAnyException();
    }

    @Test
    void assertNotStopped_khongDocDuocTrangThai_503() {
        assertThatThrownBy(() -> new CampaignOpenGuard(id -> null).assertNotStopped(CAMPAIGN))
                .isInstanceOf(VerificationTemporarilyUnavailableException.class);
    }
}
