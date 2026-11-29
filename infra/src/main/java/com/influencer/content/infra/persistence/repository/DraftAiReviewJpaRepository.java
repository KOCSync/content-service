package com.influencer.content.infra.persistence.repository;

import com.influencer.content.infra.persistence.entity.DraftAiReviewJpaEntity;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Optional;
import java.util.UUID;

public interface DraftAiReviewJpaRepository extends JpaRepository<DraftAiReviewJpaEntity, UUID> {

    Optional<DraftAiReviewJpaEntity> findFirstByDraftIdOrderByCreatedAtDescRunNoDesc(UUID draftId);

    long countByDraftId(UUID draftId);

    /** Lượt cũ (upload_file_id null, trước khi có thay tệp) tính cho tệp hiện tại. */
    @Query("select count(r) from DraftAiReviewJpaEntity r where r.draftId = :draftId "
            + "and (r.uploadFileId = :fileId or r.uploadFileId is null)")
    long countForFile(@Param("draftId") UUID draftId, @Param("fileId") UUID fileId);
}
