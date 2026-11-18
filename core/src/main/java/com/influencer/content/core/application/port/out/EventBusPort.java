package com.influencer.content.core.application.port.out;

public interface EventBusPort {
    void publish(PostPublishedEvent event);
}