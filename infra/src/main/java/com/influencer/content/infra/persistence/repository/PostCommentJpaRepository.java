package com.influencer.content.infra.persistence.repository;

import com.influencer.content.infra.persistence.entity.PostCommentJpaEntity;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.UUID;

public interface PostCommentJpaRepository extends JpaRepository<PostCommentJpaEntity, UUID> {

    List<PostCommentJpaEntity> findByPostIdOrderByLikeCountDesc(UUID postId);

    long deleteByPostId(UUID postId);
}
