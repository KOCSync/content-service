package com.influencer.content.core.application.service;

import com.influencer.content.core.domain.model.PostPerformanceSnapshot;
import org.junit.jupiter.api.Test;
import java.math.BigDecimal; import java.time.Instant; import java.util.*;
import static org.assertj.core.api.Assertions.assertThat;

class DailyPerformanceTest {
 @Test void dailySnapshot_zeroViewsAndMissingFieldsYieldNullRates(){
  var s=PostPerformanceSnapshot.createDaily(UUID.randomUUID(),UUID.randomUUID(),UUID.randomUUID(),0,null,2,3,
    PostPerformanceSnapshot.AnomalyStatus.NORMAL,"",Instant.now());
  assertThat(s.getLikeRate()).isNull();assertThat(s.getCommentRate()).isNull();assertThat(s.getShareRate()).isNull();
  assertThat(s.isPassed()).isNull();assertThat(s.getSnapshotType()).isEqualTo(PostPerformanceSnapshot.SnapshotType.DAILY);
  assertThat(PostPerformanceSnapshot.rateOf(null, 10)).isNull();
  assertThat(PostPerformanceSnapshot.rateOf(0, 10)).isNull();
 }
 @Test void anomaly_requiresFivePostsWithMetricAndStrictlyMoreThanThreeTimesMedian(){
  var baseline=List.of(new BigDecimal(".10"),new BigDecimal(".11"),new BigDecimal(".09"),new BigDecimal(".10"),new BigDecimal(".12"));
  assertThat(PostService.isAnomaly(new BigDecimal(".30"),baseline)).isFalse();
  assertThat(PostService.isAnomaly(new BigDecimal(".31"),baseline)).isTrue();
  assertThat(PostService.isAnomaly(BigDecimal.ONE,List.of(BigDecimal.ZERO,BigDecimal.ZERO,BigDecimal.ZERO,BigDecimal.ZERO,BigDecimal.ZERO))).isFalse();
  assertThat(PostService.isAnomaly(BigDecimal.ONE,baseline.subList(0,4))).isFalse();
  assertThat(PostService.isAnomaly(BigDecimal.ONE,Arrays.asList(
          new BigDecimal(".10"),new BigDecimal(".11"),new BigDecimal(".09"),new BigDecimal(".10"),null))).isFalse();
 }
}
