package com.influencer.content.infra.persistence.repository;

import com.influencer.content.infra.persistence.entity.FileReplacedOutboxJpaEntity;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

import java.util.List;
import java.util.UUID;

public interface FileReplacedOutboxJpaRepository extends JpaRepository<FileReplacedOutboxJpaEntity, UUID> {

    @Query(value = "SELECT * FROM content_file_replaced_outbox WHERE published_at IS NULL "
            + "ORDER BY occurred_at ASC LIMIT 100 FOR UPDATE SKIP LOCKED", nativeQuery = true)
    List<FileReplacedOutboxJpaEntity> claimPendingBatch();
}
