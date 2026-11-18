package com.influencer.content.core.domain.model;

import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Audit log append-only theo chuan ERD muc 10 — mirror cua kyc KycAuditLogTest.
 */
class ContentAuditLogTest {

    private static final Instant NOW = Instant.parse("2026-01-01T00:00:00Z");

    @Test
    void append_taoLogMoiKhongChoSuaThongTin() {
        UUID businessId = UUID.randomUUID();
        UUID kocId = UUID.randomUUID();
        UUID entityId = UUID.randomUUID();
        ContentAuditLog log = ContentAuditLog.append(businessId, kocId, ContentAuditLog.ENTITY_SHIPMENT,
                entityId, ContentAuditEventType.SHIPMENT_CREATED, null, "PENDING",
                businessId, null, NOW);

        assertThat(log.getId()).isNotNull();
        assertThat(log.getBusinessId()).isEqualTo(businessId);
        assertThat(log.getKocId()).isEqualTo(kocId);
        assertThat(log.getEntityType()).isEqualTo("SAMPLE_SHIPMENT");
        assertThat(log.getEntityId()).isEqualTo(entityId);
        assertThat(log.getEventType()).isEqualTo(ContentAuditEventType.SHIPMENT_CREATED);
        assertThat(log.getStatusFrom()).isNull();
        assertThat(log.getStatusTo()).isEqualTo("PENDING");
        assertThat(log.getActorId()).isEqualTo(businessId);
        assertThat(log.getPayloadSummary()).isNull();
        assertThat(log.getOccurredAt()).isEqualTo(NOW);
    }

    @Test
    void append_batBuocEntityTypeVaEventVaThoiDiem() {
        assertThatThrownBy(() -> ContentAuditLog.append(UUID.randomUUID(), null, null,
                UUID.randomUUID(), ContentAuditEventType.SHIPMENT_CREATED, null, null,
                null, null, NOW))
                .isInstanceOf(NullPointerException.class);
        assertThatThrownBy(() -> ContentAuditLog.append(UUID.randomUUID(), null,
                ContentAuditLog.ENTITY_POST, UUID.randomUUID(), null, null, null,
                null, null, NOW))
                .isInstanceOf(NullPointerException.class);
        assertThatThrownBy(() -> ContentAuditLog.append(UUID.randomUUID(), null,
                ContentAuditLog.ENTITY_POST, UUID.randomUUID(), ContentAuditEventType.POST_PUBLISHED,
                null, null, null, null, null))
                .isInstanceOf(NullPointerException.class);
    }

    @Test
    void json_boCapCoGiaTriNullVaRong() {
        assertThat(ContentAuditLog.json("campaignId", UUID.randomUUID(), "reason", null,
                "note", "  ")).doesNotContain("reason").doesNotContain("note");
        assertThat(ContentAuditLog.json("a", null)).isNull();
        assertThat(ContentAuditLog.json()).isNull();
        String json = ContentAuditLog.json("platform", "TIKTOK", "allPass", true);
        assertThat(json).isEqualTo("{\"platform\":\"TIKTOK\",\"allPass\":\"true\"}");
    }
}
