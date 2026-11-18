package com.influencer.content.core.application.port.out;

import java.util.UUID;

public record PostPublishedEvent(UUID postId, UUID kocId) {
}