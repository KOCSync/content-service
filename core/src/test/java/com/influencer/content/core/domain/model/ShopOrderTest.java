package com.influencer.content.core.domain.model;

import com.influencer.content.core.domain.exception.BadRequestException;
import com.influencer.content.core.domain.exception.ConflictException;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class ShopOrderTest {
    private ShopOrder order() {
        return new ShopOrder(UUID.randomUUID(), UUID.randomUUID(), UUID.randomUUID(), 2,
                new BigDecimal("125000"), new BigDecimal("10"), Instant.parse("2026-12-05T00:00:00Z"));
    }

    @Test void commissionRequiresBusinessConfirmationAndCompletion() {
        var order = order();
        assertThat(order.estimatedCommission()).isEqualByComparingTo("0");
        order.confirm();
        assertThat(order.estimatedCommission()).isEqualByComparingTo("0");
        order.complete();
        assertThat(order.total()).isEqualByComparingTo("250000");
        assertThat(order.estimatedCommission()).isEqualByComparingTo("25000");
    }

    @Test void cancelledOrdersCannotBecomeCompleted() {
        var order = order();
        order.cancel();
        assertThatThrownBy(order::complete).isInstanceOf(ConflictException.class);
        assertThat(order.estimatedCommission()).isEqualByComparingTo("0");
    }

    @Test void rejectsInvalidQuantityAndRate() {
        assertThatThrownBy(() -> new ShopOrder(UUID.randomUUID(), UUID.randomUUID(), UUID.randomUUID(), 0,
                BigDecimal.ONE, new BigDecimal("101"), Instant.now())).isInstanceOf(BadRequestException.class);
    }
}
