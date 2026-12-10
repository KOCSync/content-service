package com.influencer.content.core.domain.service;

import java.util.List;

public record EngagementRuleConfig(String version, boolean provisional, int minimumBaseline,
        double likeLow, double likeHigh, double commentLow, double commentHigh, double shareLow,
        double shareHigh, double viewFraction, double interactionFraction, double spikeFactor,
        double flatFraction, List<Integer> weights) {
    public static final EngagementRuleConfig CURRENT = new EngagementRuleConfig("signals-v2", true, 5,
            0.5, 3, 0.25, 4, 0.25, 4, 0.10, 0.001, 3, 0.10,
            List.of(15, 15, 10, 10, 25, 15, 15));
}
