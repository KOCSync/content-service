package com.influencer.content.infra.persistence.adapter;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.influencer.content.core.application.port.out.DraftFileReplacementPort.FileReplacedEvent;
import com.influencer.content.core.domain.model.ContentDraft;
import com.influencer.content.core.domain.model.DraftStatus;
import com.influencer.content.infra.persistence.entity.ContentDraftEntity;
import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

class DraftFileReplacementAdapterTest {

    /** Đúng hợp đồng FileReplacedEvent của upload-service (apps/.../event/FileReplacedEvent.java). */
    @Test
    void payloadMatchesUploadServiceContract() throws Exception {
        var adapter = new DraftFileReplacementAdapter(null, null);
        var e = new FileReplacedEvent(UUID.randomUUID(), UUID.randomUUID(), UUID.randomUUID(), "CONTENT_DRAFT",
                UUID.randomUUID(), UUID.randomUUID(), Instant.parse("2026-11-29T03:00:00Z"));

        JsonNode p = new ObjectMapper().readTree(adapter.payload(e));

        assertThat(p.get("eventType").asText()).isEqualTo("FILE_REPLACED");
        assertThat(p.get("producer").asText()).isEqualTo("content-service");
        assertThat(p.get("eventId").asText()).isEqualTo(e.eventId().toString());
        assertThat(p.get("oldFileId").asText()).isEqualTo(e.oldFileId().toString());
        assertThat(p.get("newFileId").asText()).isEqualTo(e.newFileId().toString());
        assertThat(p.get("entityType").asText()).isEqualTo("CONTENT_DRAFT");
        assertThat(p.get("entityId").asText()).isEqualTo(e.entityId().toString());
        assertThat(p.get("ownerUserId").asText()).isEqualTo(e.ownerUserId().toString());
        assertThat(p.get("occurredAt").asText()).isEqualTo("2026-11-29T03:00:00Z");
    }

    /** Bug đã có: apply() không chép uploadFileId → thay tệp chỉ đổi mediaUrl, DB vẫn trỏ tệp cũ. */
    @Test
    void entityApplyKeepsReplacedUploadFileId() {
        ContentDraft d = ContentDraft.restore(UUID.randomUUID(), UUID.randomUUID(), UUID.randomUUID(),
                UUID.randomUUID(), UUID.randomUUID(), 1, "https://old", DraftStatus.SUBMITTED,
                Instant.parse("2026-11-29T02:00:00Z"), null, 0);
        UUID old = UUID.randomUUID();
        d.referenceUpload(old);
        ContentDraftEntity entity = ContentDraftEntity.from(d);

        UUID replaced = UUID.randomUUID();
        d.replaceUpload(replaced, "https://new");
        entity.apply(d);

        ContentDraft back = entity.toDomain();
        assertThat(back.getUploadFileId()).isEqualTo(replaced);
        assertThat(back.getMediaUrl()).isEqualTo("https://new");
    }
}
