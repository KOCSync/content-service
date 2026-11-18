package com.influencer.content.infra.koc;

import com.influencer.content.core.application.port.out.PlatformApiRateLimiterPort;
import com.influencer.content.core.domain.model.PlatformType;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.util.EnumMap;
import java.util.Map;
import java.util.concurrent.locks.LockSupport;

/** Simple per-platform fixed-spacing limiter shared by scheduled and payout verification. */
@Component
public class PlatformApiRateLimiterAdapter implements PlatformApiRateLimiterPort {

    private final long intervalNanos;
    private final Map<PlatformType, Long> nextAllowed = new EnumMap<>(PlatformType.class);

    public PlatformApiRateLimiterAdapter(
            @Value("${app.post-verification.rate-limit-per-second:10}") int callsPerSecond) {
        if (callsPerSecond < 1) {
            throw new IllegalArgumentException("rate-limit-per-second phải lớn hơn 0");
        }
        this.intervalNanos = 1_000_000_000L / callsPerSecond;
    }

    @Override
    public void acquire(PlatformType platform) {
        long waitNanos;
        synchronized (nextAllowed) {
            long now = System.nanoTime();
            long allowedAt = nextAllowed.getOrDefault(platform, now);
            waitNanos = Math.max(0, allowedAt - now);
            nextAllowed.put(platform, Math.max(now, allowedAt) + intervalNanos);
        }
        if (waitNanos > 0) {
            LockSupport.parkNanos(waitNanos);
        }
        if (Thread.currentThread().isInterrupted()) {
            throw new IllegalStateException("Bị ngắt khi chờ rate limit cho " + platform);
        }
    }
}
