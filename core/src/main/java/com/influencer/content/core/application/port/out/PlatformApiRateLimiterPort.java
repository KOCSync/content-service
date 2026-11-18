package com.influencer.content.core.application.port.out;

import com.influencer.content.core.domain.model.PlatformType;

/** Throttles outbound platform verification calls without coupling core to an implementation. */
public interface PlatformApiRateLimiterPort {

    PlatformApiRateLimiterPort NO_OP = platform -> { };

    void acquire(PlatformType platform);
}
