package com.influencer.content.infra.persistence.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.time.Instant;
import java.util.UUID;

/** Caption mới nhất của bài (1 dòng / bài), dùng cho AI tính độ hợp ngách. Hashtag lưu cách nhau bởi dấu cách. */
@Entity
@Table(name = "post_captions")
public class PostCaptionJpaEntity {

    public static final int TITLE_MAX = 500;
    public static final int DESCRIPTION_MAX = 5000;
    public static final int HASHTAGS_MAX = 2000;

    @Id
    @Column(name = "post_id")
    public UUID postId;

    @Column(name = "koc_id")
    public UUID kocId;

    @Column(name = "title", length = TITLE_MAX)
    public String title;

    @Column(name = "description", length = DESCRIPTION_MAX)
    public String description;

    @Column(name = "hashtags", length = HASHTAGS_MAX)
    public String hashtags;

    @Column(name = "created_at")
    public Instant createdAt;

    @Column(name = "created_by")
    public String createdBy;

    @Column(name = "updated_at")
    public Instant updatedAt;

    @Column(name = "updated_by")
    public String updatedBy;
}
