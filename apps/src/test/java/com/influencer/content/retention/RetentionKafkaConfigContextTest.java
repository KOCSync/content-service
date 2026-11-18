package com.influencer.content.retention;

import org.junit.jupiter.api.Test;
import org.springframework.boot.autoconfigure.kafka.KafkaAutoConfiguration;
import org.springframework.boot.autoconfigure.AutoConfigurations;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;

import static org.assertj.core.api.Assertions.assertThat;

class RetentionKafkaConfigContextTest {

    private final ApplicationContextRunner runner = new ApplicationContextRunner()
            .withConfiguration(AutoConfigurations.of(KafkaAutoConfiguration.class))
            .withUserConfiguration(RetentionKafkaConfig.class, KafkaRetentionEventListener.class);

    @Test
    void khiKhongSetProperty_cacBeanKafkaKhongTonTai() {
        runner.run(ctx -> {
            assertThat(ctx).doesNotHaveBean(RetentionKafkaConfig.class);
            assertThat(ctx).doesNotHaveBean(KafkaRetentionEventListener.class);
        });
    }

    @Test
    void khiBatProperty_contextKhongCrashMacDuKhongCoBroker() {
        new ApplicationContextRunner()
                .withPropertyValues("app.retention.kafka-listener.enabled=true",
                        "spring.kafka.bootstrap-servers=localhost:9092")
                .withConfiguration(AutoConfigurations.of(KafkaAutoConfiguration.class))
                .withUserConfiguration(RetentionKafkaConfig.class)
                .run(ctx -> {
                    assertThat(ctx).hasSingleBean(RetentionKafkaConfig.class);
                });
    }
}