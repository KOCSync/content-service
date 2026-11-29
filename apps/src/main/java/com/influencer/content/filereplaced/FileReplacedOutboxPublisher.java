package com.influencer.content.filereplaced;

import com.influencer.content.infra.persistence.repository.FileReplacedOutboxJpaRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.concurrent.TimeUnit;

/**
 * Gửi outbox thay tệp bản nháp lên Kafka topic {@code upload.file-replaced} (key = id bản nháp) cho upload-service
 * xoá tệp cũ. Giống outbox của business-service: send() thành công (get 10s) mới đánh dấu published; lỗi giữa lô thì
 * dừng lô, chu kỳ sau gửi lại (upload-service xử lý idempotent).
 *
 * <p>Tắt mặc định (APP_FILE_REPLACED_OUTBOX_ENABLED): chưa bật thì event nằm chờ trong outbox, bật lên là gửi.</p>
 */
@Component
@ConditionalOnProperty(name = "app.file-replaced-outbox.enabled", havingValue = "true")
public class FileReplacedOutboxPublisher {

    public static final String KAFKA_TOPIC = "upload.file-replaced";
    private static final Logger log = LoggerFactory.getLogger(FileReplacedOutboxPublisher.class);

    private final FileReplacedOutboxJpaRepository repository;
    private final KafkaTemplate<String, String> kafka;

    public FileReplacedOutboxPublisher(FileReplacedOutboxJpaRepository repository,
                                       KafkaTemplate<String, String> kafka) {
        this.repository = repository;
        this.kafka = kafka;
    }

    @Scheduled(fixedDelayString = "${app.file-replaced-outbox.publish-delay-ms:2000}")
    @Transactional
    public void publishPending() {
        for (var event : repository.claimPendingBatch()) {
            event.markAttempt(Instant.now());
            try {
                kafka.send(KAFKA_TOPIC, event.entityId.toString(), event.payload).get(10, TimeUnit.SECONDS);
            } catch (InterruptedException failure) {
                Thread.currentThread().interrupt();
                log.warn("Kafka publish bị ngắt cho event {} — dừng lô, thử lại chu kỳ sau", event.eventId, failure);
                repository.save(event);
                return;
            } catch (Exception failure) {
                log.warn("Kafka publish lỗi cho event {} — dừng lô, thử lại chu kỳ sau", event.eventId, failure);
                repository.save(event);
                return;
            }
            event.markPublished(Instant.now());
            repository.save(event);
        }
    }
}
