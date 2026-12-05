package com.influencer.content.core.domain.model;

import com.influencer.content.core.domain.exception.BadRequestException;
import org.junit.jupiter.api.Test;
import java.math.BigDecimal;
import java.time.Instant;
import static org.assertj.core.api.Assertions.*;

class ShopDiscountTest {
    private final Instant now = Instant.parse("2026-12-05T00:00:00Z");

    @Test void percentageDiscountReducesActualTotalAndRoundsToDong() {
        var discount = new ShopDiscount(new BigDecimal("10"), now, now.plusSeconds(60), true);
        assertThat(discount.discountFor(125001, 2, now)).isEqualByComparingTo("25000");
    }

    @Test void expiredOrInactiveCouponIsRejected() {
        var discount = new ShopDiscount(BigDecimal.TEN, null, now, true);
        assertThatThrownBy(() -> discount.discountFor(100, 1, now)).isInstanceOf(BadRequestException.class);
        assertThat(new ShopDiscount(BigDecimal.TEN, null, null, false).validAt(now)).isFalse();
    }

    @Test void disallowsRateAboveOneHundredPercent() {
        assertThatThrownBy(() -> new ShopDiscount(new BigDecimal("100.01"), null, null, true))
                .isInstanceOf(BadRequestException.class);
    }
}
