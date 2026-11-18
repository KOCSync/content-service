package com.influencer.content.retention;

import org.apache.kafka.clients.consumer.Consumer;
import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.apache.kafka.clients.producer.ProducerRecord;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.kafka.listener.DefaultErrorHandler;
import org.springframework.kafka.listener.ListenerExecutionFailedException;
import org.springframework.kafka.listener.MessageListenerContainer;
import org.springframework.kafka.support.SendResult;

import java.util.concurrent.CompletableFuture;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class RetentionKafkaConfigTest {

    @SuppressWarnings("unchecked")
    private final KafkaTemplate<String, String> kafkaTemplate = mock(KafkaTemplate.class);
    private final Consumer<?, ?> consumer = mock(Consumer.class);
    private final MessageListenerContainer container = mock(MessageListenerContainer.class);

    private DefaultErrorHandler handler;

    @BeforeEach
    void setUp() {
        handler = new RetentionKafkaConfig().kafkaErrorHandler(kafkaTemplate);
        when(container.isRunning()).thenReturn(true);
    }

    @AfterEach
    void clearRetryState() {
        handler.clearThreadState();
    }

    @Test
    @SuppressWarnings({"rawtypes", "unchecked"})
    void unknownKey_publishesOnceToDlt() {
        SendResult<String, String> sendResult = mock(SendResult.class);
        when(kafkaTemplate.send(any(ProducerRecord.class)))
                .thenReturn(CompletableFuture.completedFuture(sendResult));
        ConsumerRecord<String, String> record = unknownRecord();

        boolean recovered = handler.handleOne(
                listenerFailure(new IllegalArgumentException("Unknown retention event key: unknown.key")),
                record,
                consumer,
                container
        );

        assertThat(recovered).isTrue();
        var captor = org.mockito.ArgumentCaptor.forClass(ProducerRecord.class);
        verify(kafkaTemplate, times(1)).send(captor.capture());
        ProducerRecord<String, String> published = captor.getValue();
        assertThat(published.topic()).isEqualTo(RetentionKafkaConfig.DLT_TOPIC);
        assertThat(published.partition()).isNull();
        assertThat(published.key()).isEqualTo(record.key());
        assertThat(published.value()).isEqualTo(record.value());
    }

    @Test
    @SuppressWarnings({"rawtypes", "unchecked"})
    void dltPublishFailure_isNotRecovered() {
        CompletableFuture<SendResult<String, String>> failedSend = new CompletableFuture<>();
        failedSend.completeExceptionally(new IllegalStateException("DLT unavailable"));
        when(kafkaTemplate.send(any(ProducerRecord.class))).thenReturn(failedSend);

        boolean recovered = handler.handleOne(
                listenerFailure(new IllegalArgumentException("Unknown retention event key: unknown.key")),
                unknownRecord(),
                consumer,
                container
        );

        assertThat(recovered).isFalse();
        verify(kafkaTemplate, times(1)).send(any(ProducerRecord.class));
    }

    @Test
    @SuppressWarnings({"rawtypes", "unchecked"})
    void transientFailure_retriesTwice_thenPublishesToDlt() {
        SendResult<String, String> sendResult = mock(SendResult.class);
        when(kafkaTemplate.send(any(ProducerRecord.class)))
                .thenReturn(CompletableFuture.completedFuture(sendResult));
        ConsumerRecord<String, String> record = new ConsumerRecord<>(
                KafkaRetentionEventListener.TOPIC,
                0,
                11L,
                "koc.profile.deleted",
                "{}"
        );
        ListenerExecutionFailedException failure =
                listenerFailure(new IllegalStateException("temporary failure"));

        assertThat(handler.handleOne(failure, record, consumer, container)).isFalse();
        verify(kafkaTemplate, never()).send(any(ProducerRecord.class));

        assertThat(handler.handleOne(failure, record, consumer, container)).isFalse();
        verify(kafkaTemplate, never()).send(any(ProducerRecord.class));

        assertThat(handler.handleOne(failure, record, consumer, container)).isTrue();
        verify(kafkaTemplate, times(1)).send(any(ProducerRecord.class));
    }

    private ConsumerRecord<String, String> unknownRecord() {
        return new ConsumerRecord<>(
                KafkaRetentionEventListener.TOPIC,
                0,
                10L,
                "unknown.key",
                "{}"
        );
    }

    private ListenerExecutionFailedException listenerFailure(RuntimeException cause) {
        return new ListenerExecutionFailedException("Listener failed", "content-retention", cause);
    }
}
