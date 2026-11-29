package com.influencer.content.filereplaced;

import com.influencer.content.infra.persistence.entity.FileReplacedOutboxJpaEntity;
import com.influencer.content.infra.persistence.repository.FileReplacedOutboxJpaRepository;
import org.junit.jupiter.api.Test;
import org.springframework.kafka.core.KafkaTemplate;

import java.time.Instant;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class FileReplacedOutboxPublisherTest {

    private final FileReplacedOutboxJpaRepository repo = mock(FileReplacedOutboxJpaRepository.class);
    @SuppressWarnings("unchecked")
    private final KafkaTemplate<String, String> kafka = mock(KafkaTemplate.class);
    private final FileReplacedOutboxPublisher publisher = new FileReplacedOutboxPublisher(repo, kafka);

    private static FileReplacedOutboxJpaEntity event() {
        return FileReplacedOutboxJpaEntity.of(UUID.randomUUID(), UUID.randomUUID(), "{\"eventType\":\"FILE_REPLACED\"}",
                Instant.parse("2026-11-29T03:00:00Z"));
    }

    @Test
    void sendsToUploadTopicKeyedByDraftAndMarksPublished() {
        var a = event();
        var b = event();
        when(repo.claimPendingBatch()).thenReturn(List.of(a, b));
        when(kafka.send(anyString(), anyString(), anyString())).thenReturn(CompletableFuture.completedFuture(null));

        publisher.publishPending();

        verify(kafka).send(eq("upload.file-replaced"), eq(a.entityId.toString()), eq(a.payload));
        verify(kafka).send(eq("upload.file-replaced"), eq(b.entityId.toString()), eq(b.payload));
        assertThat(a.publishedAt).isNotNull();
        assertThat(b.publishedAt).isNotNull();
        assertThat(a.attempts).isEqualTo(1);
    }

    @Test
    void kafkaFailureStopsBatchWithoutMarkingPublished() {
        var a = event();
        var b = event();
        when(repo.claimPendingBatch()).thenReturn(List.of(a, b));
        when(kafka.send(anyString(), anyString(), anyString()))
                .thenReturn(CompletableFuture.failedFuture(new RuntimeException("broker down")));

        publisher.publishPending();

        assertThat(a.publishedAt).isNull();
        assertThat(a.attempts).isEqualTo(1);
        verify(kafka, never()).send(anyString(), eq(b.entityId.toString()), anyString());   // dừng lô
    }
}
