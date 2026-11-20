package com.influencer.content.infra.persistence.repository;

import com.influencer.content.infra.persistence.entity.PostCaptionJpaEntity;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.UUID;

public interface PostCaptionJpaRepository extends JpaRepository<PostCaptionJpaEntity, UUID> {
}
