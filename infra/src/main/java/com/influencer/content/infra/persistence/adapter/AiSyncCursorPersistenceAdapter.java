package com.influencer.content.infra.persistence.adapter;

import com.influencer.content.core.application.port.out.AiSyncCursorPort;
import com.influencer.content.infra.persistence.entity.AiSyncCursorJpaEntity;
import com.influencer.content.infra.persistence.repository.AiSyncCursorJpaRepository;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.Optional;

@Component
public class AiSyncCursorPersistenceAdapter implements AiSyncCursorPort {

    private final AiSyncCursorJpaRepository repository;

    public AiSyncCursorPersistenceAdapter(AiSyncCursorJpaRepository repository) {
        this.repository = repository;
    }

    @Override
    @Transactional(readOnly = true)
    public Optional<Cursor> find(String name) {
        return repository.findById(name)
                .filter(e -> e.cursorAt != null && e.cursorId != null)
                .map(e -> new Cursor(e.cursorAt, e.cursorId));
    }

    @Override
    @Transactional
    public void save(String name, Cursor cursor, Instant now) {
        AiSyncCursorJpaEntity e = repository.findById(name).orElseGet(() -> {
            AiSyncCursorJpaEntity created = new AiSyncCursorJpaEntity();
            created.name = name;
            created.createdAt = now;
            created.createdBy = PostCaptionPersistenceAdapter.SYSTEM;
            return created;
        });
        e.cursorAt = cursor.at();
        e.cursorId = cursor.id();
        e.updatedAt = now;
        e.updatedBy = PostCaptionPersistenceAdapter.SYSTEM;
        repository.save(e);
    }
}
