package com.influencer.content.infra.persistence.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.time.Instant;
import java.util.UUID;

/**
 * Bình luận công khai lấy từ provider bên thứ ba (cache theo bài).
 * {@code (post_id, comment_id)} duy nhất để ghi đè nhiều lần không nhân bản.
 */
@Entity
@Table(name = "post_comments")
public class PostCommentJpaEntity {

    public static final int COMMENT_ID_MAX = 64;
    public static final int CONTENT_MAX = 2000;
    public static final int AUTHOR_NAME_MAX = 200;
    public static final int AUTHOR_AVATAR_MAX = 500;

    @Id
    @Column(name = "id")
    public UUID id;

    @Column(name = "post_id", nullable = false)
    public UUID postId;

    @Column(name = "comment_id", length = COMMENT_ID_MAX, nullable = false)
    public String commentId;

    @Column(name = "content", length = CONTENT_MAX)
    public String content;

    @Column(name = "like_count")
    public int likeCount;

    @Column(name = "reply_count")
    public int replyCount;

    @Column(name = "author_name", length = AUTHOR_NAME_MAX)
    public String authorName;

    @Column(name = "author_avatar", length = AUTHOR_AVATAR_MAX)
    public String authorAvatar;

    @Column(name = "replied_at")
    public Instant repliedAt;

    @Column(name = "fetched_at")
    public Instant fetchedAt;
}
