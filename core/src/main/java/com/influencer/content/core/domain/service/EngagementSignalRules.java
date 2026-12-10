package com.influencer.content.core.domain.service;

import com.influencer.content.core.domain.model.PostPerformanceSnapshot;
import java.math.BigDecimal;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

public final class EngagementSignalRules {
    private static final EngagementRuleConfig CONFIG = EngagementRuleConfig.CURRENT;

    public record Signal(String code, String status, Double observed, Double reference, int sampleCount,
                         Double threshold, Double interactionRatio, Double interactionThreshold) {}
    public record Result(String version, List<Signal> signals, Double medianViews, int viewSamples) {
        public boolean hasComputedSignals() {
            return signals.stream().anyMatch(signal -> !"INSUFFICIENT_DATA".equals(signal.status()));
        }
    }

    public Result evaluate(List<PostPerformanceSnapshot> snapshots, List<PostPerformanceSnapshot> baseline) {
        List<PostPerformanceSnapshot> sorted = snapshots.stream()
                .sorted(Comparator.comparing(PostPerformanceSnapshot::getCheckedAt)).toList();
        PostPerformanceSnapshot current = sorted.isEmpty() ? null : sorted.get(sorted.size() - 1);
        List<Signal> signals = new ArrayList<>();
        ratio(signals, "R1", current == null ? null : current.getLikeRate(), baseline.stream().map(PostPerformanceSnapshot::getLikeRate).toList(), CONFIG.likeLow(), true);
        ratio(signals, "R2", current == null ? null : current.getLikeRate(), baseline.stream().map(PostPerformanceSnapshot::getLikeRate).toList(), CONFIG.likeHigh(), false);
        ratio(signals, "R3_LOW", current == null ? null : current.getCommentRate(), baseline.stream().map(PostPerformanceSnapshot::getCommentRate).toList(), CONFIG.commentLow(), true);
        ratio(signals, "R3_HIGH", current == null ? null : current.getCommentRate(), baseline.stream().map(PostPerformanceSnapshot::getCommentRate).toList(), CONFIG.commentHigh(), false);
        ratio(signals, "R4_LOW", current == null ? null : current.getShareRate(), baseline.stream().map(PostPerformanceSnapshot::getShareRate).toList(), CONFIG.shareLow(), true);
        ratio(signals, "R4_HIGH", current == null ? null : current.getShareRate(), baseline.stream().map(PostPerformanceSnapshot::getShareRate).toList(), CONFIG.shareHigh(), false);
        List<Double> views = baseline.stream().map(PostPerformanceSnapshot::getViewCount)
                .filter(v -> v != null && v >= 0).map(Integer::doubleValue).toList();
        Double medianViews = views.isEmpty() ? null : median(views);
        List<Double> rates = new ArrayList<>();
        Signal r5 = insufficient("R5", views.size());
        for (int index = 1; index < sorted.size(); index++) {
            var before = sorted.get(index - 1);
            var after = sorted.get(index);
            double hours = Duration.between(before.getCheckedAt(), after.getCheckedAt()).toNanos() / 3_600_000_000_000.0;
            Long viewDelta = delta(before.getViewCount(), after.getViewCount());
            if (hours <= 0 || viewDelta == null) {
                rates.clear();
                continue;
            }
            double rate = viewDelta / hours;
            rates.add(rate);
            Long likes = delta(before.getLikeCount(), after.getLikeCount());
            Long comments = delta(before.getCommentCount(), after.getCommentCount());
            Long shares = delta(before.getShareCount(), after.getShareCount());
            if (viewDelta > 0 && likes != null && comments != null && shares != null
                    && views.size() >= CONFIG.minimumBaseline() && medianViews != null && medianViews > 0) {
                double interactionRatio = (likes + comments + shares) / (double) viewDelta;
                double threshold = scaled(medianViews, CONFIG.viewFraction());
                r5 = new Signal("R5", state(rate >= threshold && interactionRatio <= CONFIG.interactionFraction()),
                        rate, medianViews, views.size(), threshold, interactionRatio, CONFIG.interactionFraction());
            }
        }
        signals.add(r5);
        if (rates.size() < 2) {
            signals.add(insufficient("R6", rates.size()));
            signals.add(insufficient("R7", rates.size()));
        } else {
            double latest = rates.get(rates.size() - 1);
            List<Double> prior = rates.subList(0, rates.size() - 1);
            double priorMedian = median(prior);
            double peak = prior.stream().max(Double::compare).orElseThrow();
            signals.add(compare("R6", latest, priorMedian, prior.size(), CONFIG.spikeFactor(), false));
            signals.add(compare("R7", latest, peak, prior.size(), CONFIG.flatFraction(), true));
        }
        return new Result(CONFIG.version(), List.copyOf(signals), medianViews, views.size());
    }

    private static Long delta(Integer before, Integer after) {
        return before == null || after == null || before < 0 || after < before ? null : (long) after - before;
    }

    private static String state(boolean matches) {
        return matches ? "TRIGGERED" : "NOT_TRIGGERED";
    }

    private static Signal insufficient(String code, int sampleCount) {
        return new Signal(code, "INSUFFICIENT_DATA", null, null, sampleCount, null, null, null);
    }

    private static Signal compare(String code, double observed, double reference, int count, double factor, boolean low) {
        if (reference <= 0) return new Signal(code, "INSUFFICIENT_DATA", observed, reference, count, null, null, null);
        double threshold = scaled(reference, factor);
        return new Signal(code, state(low ? observed <= threshold : observed >= threshold),
                observed, reference, count, threshold, null, null);
    }

    private static void ratio(List<Signal> signals, String code, BigDecimal value, List<BigDecimal> samples,
                              double threshold, boolean low) {
        List<Double> present = samples.stream().filter(v -> v != null && v.signum() >= 0)
                .map(BigDecimal::doubleValue).toList();
        Double reference = present.isEmpty() ? null : median(present);
        if (value == null || value.signum() < 0 || present.size() < CONFIG.minimumBaseline() || reference == null || reference <= 0) {
            signals.add(new Signal(code, "INSUFFICIENT_DATA", value == null ? null : value.doubleValue(), reference, present.size(), null, null, null));
            return;
        }
        signals.add(compare(code, value.doubleValue(), reference, present.size(), threshold, low));
    }

    private static double median(List<Double> values) {
        List<Double> sorted = values.stream().sorted().toList();
        int middle = sorted.size() / 2;
        return sorted.size() % 2 == 1 ? sorted.get(middle)
                : BigDecimal.valueOf(sorted.get(middle - 1)).add(BigDecimal.valueOf(sorted.get(middle)))
                        .divide(BigDecimal.valueOf(2)).doubleValue();
    }

    private static double scaled(double value, double factor) {
        return BigDecimal.valueOf(value).multiply(BigDecimal.valueOf(factor)).doubleValue();
    }
}
