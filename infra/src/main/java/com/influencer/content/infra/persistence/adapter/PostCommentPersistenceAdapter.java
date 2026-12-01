package com.influencer.content.infra.persistence.adapter;

import com.influencer.content.core.application.port.out.PostCommentRepositoryPort;
import com.influencer.content.core.domain.model.PostComment;
import com.influencer.content.infra.persistence.entity.PostCommentJpaEntity;
import com.influencer.content.infra.persistence.repository.PostCommentJpaRepository;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.UUID;

@Component
public class PostCommentPersistenceAdapter implements PostCommentRepositoryPort {

    private final PostCommentJpaRepository repository;

    public PostCommentPersistenceAdapter(PostCommentJpaRepository repository) {
        this.repository = repository;
    }

    @Override
    @Transactional(readOnly = true)
    public List<PostComment> findByPostId(UUID postId) {
        return repository.findByPostIdOrderByLikeCountDesc(postId).stream()
                .map(PostCommentPersistenceAdapter::toDomain)
                .toList();
    }

    @Override
    @Transactional
    public void replaceForPost(UUID postId, List<PostComment> comments) {
        repository.deleteByPostId(postId);
        // Flush trước khi chèn để tránh đụng unique index (post_id, comment_id)
        // trong cùng transaction.
        repository.flush();
        if (comments == null || comments.isEmpty()) {
            return;
        }
        repository.saveAll(comments.stream()
                .map(PostCommentPersistenceAdapter::toEntity)
                .toList());
    }

    private static PostComment toDomain(PostCommentJpaEntity e) {
        return new PostComment(e.id, e.postId, e.commentId, e.content, e.likeCount, e.replyCount,
                e.authorName, e.authorAvatar, e.repliedAt, e.fetchedAt);
    }

    private static PostCommentJpaEntity toEntity(PostComment c) {
        PostCommentJpaEntity e = new PostCommentJpaEntity();
        e.id = c.id();
        e.postId = c.postId();
        e.commentId = cut(c.commentId(), PostCommentJpaEntity.COMMENT_ID_MAX);
        e.content = cut(c.content(), PostCommentJpaEntity.CONTENT_MAX);
        e.likeCount = Math.max(0, c.likeCount());
        e.replyCount = Math.max(0, c.replyCount());
        e.authorName = cut(c.authorName(), PostCommentJpaEntity.AUTHOR_NAME_MAX);
        e.authorAvatar = cut(c.authorAvatar(), PostCommentJpaEntity.AUTHOR_AVATAR_MAX);
        e.repliedAt = c.repliedAt();
        e.fetchedAt = c.fetchedAt();
        return e;
    }

    /** Cắt an toàn theo max, không cắt giữa cặp surrogate (emoji). */
    static String cut(String value, int max) {
        if (value == null) {
            return null;
        }
        String v = value.strip();
        if (v.isEmpty()) {
            return null;
        }
        if (v.length() <= max) {
            return v;
        }
        int end = Character.isHighSurrogate(v.charAt(max - 1)) ? max - 1 : max;
        return v.substring(0, end);
    }
}
