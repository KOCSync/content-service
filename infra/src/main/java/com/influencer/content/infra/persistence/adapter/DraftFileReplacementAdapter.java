package com.influencer.content.infra.persistence.adapter;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.influencer.content.core.application.port.out.DraftFileReplacementPort;
import com.influencer.content.core.application.port.out.DraftRepositoryPort;
import com.influencer.content.core.domain.model.ContentDraft;
import com.influencer.content.infra.persistence.entity.FileReplacedOutboxJpaEntity;
import com.influencer.content.infra.persistence.repository.FileReplacedOutboxJpaRepository;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Lưu bản nháp + outbox upload.file-replaced trong 1 transaction (DraftRepositoryPort.save tham gia transaction này).
 * Payload đúng hợp đồng FileReplacedEvent của upload-service.
 */
@Component
public class DraftFileReplacementAdapter implements DraftFileReplacementPort {

    static final String EVENT_TYPE = "FILE_REPLACED";
    static final String PRODUCER = "content-service";

    private final DraftRepositoryPort drafts;
    private final FileReplacedOutboxJpaRepository outbox;
    private final ObjectMapper json = new ObjectMapper();

    public DraftFileReplacementAdapter(DraftRepositoryPort drafts, FileReplacedOutboxJpaRepository outbox) {
        this.drafts = drafts;
        this.outbox = outbox;
    }

    @Override
    @Transactional
    public ContentDraft saveWithEvent(ContentDraft draft, FileReplacedEvent event) {
        ContentDraft saved = drafts.save(draft);
        outbox.save(FileReplacedOutboxJpaEntity.of(event.eventId(), event.entityId(), payload(event),
                event.occurredAt()));
        return saved;
    }

    String payload(FileReplacedEvent e) {
        Map<String, Object> p = new LinkedHashMap<>();
        p.put("eventId", e.eventId().toString());
        p.put("eventType", EVENT_TYPE);
        p.put("producer", PRODUCER);
        p.put("oldFileId", e.oldFileId().toString());
        p.put("newFileId", e.newFileId().toString());
        p.put("entityType", e.entityType());
        p.put("entityId", e.entityId().toString());
        p.put("ownerUserId", e.ownerUserId().toString());
        p.put("occurredAt", e.occurredAt().toString());
        try {
            return json.writeValueAsString(p);
        } catch (JsonProcessingException ex) {
            // fail-closed: không ghi được outbox thì không thay tệp (rollback cả transaction)
            throw new IllegalStateException("Không ghi được outbox file-replaced " + e.eventId(), ex);
        }
    }
}
