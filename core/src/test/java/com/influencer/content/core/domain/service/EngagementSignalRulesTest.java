package com.influencer.content.core.domain.service;

import com.influencer.content.core.domain.model.PostPerformanceSnapshot;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import static org.assertj.core.api.Assertions.assertThat;

class EngagementSignalRulesTest {
    private static final UUID POST = UUID.randomUUID();
    private static final UUID KOC = UUID.randomUUID();
    private static final UUID CAMPAIGN = UUID.randomUUID();
    private static final Instant START = Instant.parse("2026-12-10T00:00:00Z");

    private static PostPerformanceSnapshot sample(int hour, int views, int likes) {
        return PostPerformanceSnapshot.createManualRefresh(POST, KOC, CAMPAIGN, views, likes, 0, 0, START.plusSeconds(hour * 3600L));
    }

    @ParameterizedTest
    @CsvSource({
        "R1,499,TRIGGERED", "R1,500,TRIGGERED", "R1,501,NOT_TRIGGERED",
        "R2,2999,NOT_TRIGGERED", "R2,3000,TRIGGERED", "R2,3001,TRIGGERED",
        "R3_LOW,249,TRIGGERED", "R3_LOW,250,TRIGGERED", "R3_LOW,251,NOT_TRIGGERED",
        "R3_HIGH,3999,NOT_TRIGGERED", "R3_HIGH,4000,TRIGGERED", "R3_HIGH,4001,TRIGGERED",
        "R4_LOW,249,TRIGGERED", "R4_LOW,250,TRIGGERED", "R4_LOW,251,NOT_TRIGGERED",
        "R4_HIGH,3999,NOT_TRIGGERED", "R4_HIGH,4000,TRIGGERED", "R4_HIGH,4001,TRIGGERED"
    })
    void ratioBoundaries(String rule, int count, String expected) {
        var current = PostPerformanceSnapshot.createManualRefresh(POST, KOC, CAMPAIGN,
                10000, count, count, count, START);
        assertThat(signal(List.of(current), baseline(10000), rule)).isEqualTo(expected);
    }

    @ParameterizedTest
    @CsvSource({
        "999,0,NOT_TRIGGERED", "1000,1,TRIGGERED", "1001,1,TRIGGERED",
        "1000,0,TRIGGERED", "1000,2,NOT_TRIGGERED"
    })
    void r5RequiresBothAbsoluteViewPaceAndRelativeInteractionLimits(int views, int interactions, String expected) {
        assertThat(signal(List.of(sample(0, 100, 0), sample(1, 100 + views, interactions)),
                baseline(10000), "R5")).isEqualTo(expected);
    }

    @ParameterizedTest
    @CsvSource({
        "R6,299,NOT_TRIGGERED", "R6,300,TRIGGERED", "R6,301,TRIGGERED",
        "R7,9,TRIGGERED", "R7,10,TRIGGERED", "R7,11,NOT_TRIGGERED"
    })
    void speedBoundariesUseElapsedHours(String rule, int rate, String expected) {
        var history = List.of(sample(0, 100, 0), sample(1, 200, 0), sample(3, 200 + rate * 2, 0));
        assertThat(signal(history, List.of(), rule)).isEqualTo(expected);
    }

    @Test
    void noHistoryOrOnePointWithFewerThanFiveSamplesHasNoComputedSignals() {
        var rules = new EngagementSignalRules();
        assertThat(rules.evaluate(List.of(), baseline(10000)).hasComputedSignals()).isFalse();
        assertThat(rules.evaluate(List.of(sample(0, 100, 1)), baseline(10000).subList(0, 4))
                .hasComputedSignals()).isFalse();
        assertThat(rules.evaluate(List.of(sample(0, 100, 1)), baseline(0)).hasComputedSignals()).isFalse();
    }

    @Test
    void missingSharesReduceOnlyShareBaselineSampleCount() {
        var samples = new java.util.ArrayList<>(baseline(10000).subList(0, 4));
        samples.add(PostPerformanceSnapshot.createManualRefresh(POST, KOC, CAMPAIGN, 10000, 1000, 1000, null, START));
        var history = List.of(PostPerformanceSnapshot.createManualRefresh(POST, KOC, CAMPAIGN, 10000, 1000, 1000, 1000, START));
        assertThat(signal(history, samples, "R4_HIGH")).isEqualTo("INSUFFICIENT_DATA");
        assertThat(signal(history, samples, "R2")).isEqualTo("NOT_TRIGGERED");
    }

    @Test
    void duplicateTimestampBreaksConsecutiveSpeedWindows() {
        assertThat(signal(List.of(sample(0, 100, 0), sample(1, 200, 0), sample(1, 300, 0), sample(2, 700, 0)),
                List.of(), "R6")).isEqualTo("INSUFFICIENT_DATA");
    }

    private static String signal(List<PostPerformanceSnapshot> history, List<PostPerformanceSnapshot> baseline, String code) {
        return new EngagementSignalRules().evaluate(history, baseline).signals().stream()
                .filter(value -> value.code().equals(code)).findFirst().orElseThrow().status();
    }

    private static List<PostPerformanceSnapshot> baseline(int views) {
        return java.util.stream.IntStream.range(0, 5).mapToObj(hour ->
                PostPerformanceSnapshot.createManualRefresh(POST, KOC, CAMPAIGN, views, views / 10,
                        views / 10, views / 10, START.plusSeconds(hour))).toList();
    }

    @Test
    void usesValidBaselineSamplesAndTimeIntervals() {
        var baseline = List.of(sample(0, 100, 10), sample(0, 200, 20), sample(0, 300, 30), sample(0, 400, 40), sample(0, 500, 50));
        var result = new EngagementSignalRules().evaluate(List.of(sample(0, 100, 5), sample(1, 200, 5), sample(2, 700, 5)), baseline);
        assertThat(result.medianViews()).isEqualTo(300);
        assertThat(result.viewSamples()).isEqualTo(5);
        assertThat(result.signals()).filteredOn(s -> s.code().equals("R6"))
                .singleElement().satisfies(s -> assertThat(s.status()).isEqualTo("TRIGGERED"));
    }

    @Test
    void counterDecreaseDoesNotProduceSpeedSignal() {
        var result = new EngagementSignalRules().evaluate(List.of(sample(0, 100, 1), sample(1, 80, 1), sample(2, 90, 1)), List.of());
        assertThat(result.signals()).filteredOn(s -> s.code().equals("R6"))
                .singleElement().satisfies(s -> assertThat(s.status()).isEqualTo("INSUFFICIENT_DATA"));
    }
}
