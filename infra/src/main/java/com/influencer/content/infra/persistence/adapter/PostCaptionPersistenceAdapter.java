package com.influencer.content.infra.persistence.adapter;

import com.influencer.content.core.application.port.out.PostCaptionPort;
import com.influencer.content.infra.persistence.entity.PostCaptionJpaEntity;
import com.influencer.content.infra.persistence.repository.PostCaptionJpaRepository;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.List;
import java.util.Objects;
import java.util.UUID;
import java.util.stream.Collectors;

@Component
public class PostCaptionPersistenceAdapter implements PostCaptionPort {

    static final String SYSTEM = "system";

    private final PostCaptionJpaRepository repository;

    public PostCaptionPersistenceAdapter(PostCaptionJpaRepository repository) {
        this.repository = repository;
    }

    @Override
    @Transactional
    public void upsert(UUID postId, UUID kocId, String title, String description, List<String> hashtags,
                       Instant now) {
        Objects.requireNonNull(postId, "postId");
        PostCaptionJpaEntity e = repository.findById(postId).orElseGet(() -> {
            PostCaptionJpaEntity created = new PostCaptionJpaEntity();
            created.postId = postId;
            created.createdAt = now;
            created.createdBy = SYSTEM;
            return created;
        });
        e.kocId = kocId;
        e.title = cut(title, PostCaptionJpaEntity.TITLE_MAX);
        e.description = cut(description, PostCaptionJpaEntity.DESCRIPTION_MAX);
        e.hashtags = cut(joinHashtags(hashtags), PostCaptionJpaEntity.HASHTAGS_MAX);
        e.updatedAt = now;
        e.updatedBy = SYSTEM;
        repository.save(e);
    }

    @Override
    public java.util.Optional<PostCaptionPort.Caption> find(java.util.UUID postId) {
        return repository.findById(postId).map(e ->
                new PostCaptionPort.Caption(e.title, e.description, splitHashtags(e.hashtags)));
    }

    static String joinHashtags(List<String> hashtags) {
        if (hashtags == null || hashtags.isEmpty()) {
            return null;
        }
        String joined = hashtags.stream()
                .filter(Objects::nonNull)
                .map(String::strip)
                .filter(h -> !h.isEmpty())
                .map(h -> h.replaceAll("\\s+", ""))
                .collect(Collectors.joining(" "));
        return joined.isEmpty() ? null : joined;
    }

    static List<String> splitHashtags(String stored) {
        if (stored == null || stored.isBlank()) {
            return List.of();
        }
        return List.of(stored.strip().split("\\s+"));
    }

    private static String cut(String value, int max) {
        if (value == null) {
            return null;
        }
        String v = value.strip();
        if (v.isEmpty()) {
            return null;
        }
        // Không cắt giữa cặp surrogate (emoji)
        if (v.length() <= max) {
            return v;
        }
        int end = Character.isHighSurrogate(v.charAt(max - 1)) ? max - 1 : max;
        return v.substring(0, end);
    }
}
