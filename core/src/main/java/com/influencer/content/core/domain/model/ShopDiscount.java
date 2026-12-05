package com.influencer.content.core.domain.model;

import com.influencer.content.core.domain.exception.BadRequestException;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Instant;

/** Monetary calculation for an explicitly configured percentage coupon. */
public record ShopDiscount(BigDecimal percentage, Instant startsAt, Instant expiresAt, boolean active) {
    public ShopDiscount {
        if (percentage == null || percentage.scale() > 4 || percentage.signum() < 0
                || percentage.compareTo(BigDecimal.valueOf(100)) > 0
                || (startsAt != null && expiresAt != null && !startsAt.isBefore(expiresAt))) {
            throw new BadRequestException("Thông tin mã giảm giá không hợp lệ");
        }
    }

    public boolean validAt(Instant now) {
        return active && now != null && (startsAt == null || !now.isBefore(startsAt))
                && (expiresAt == null || now.isBefore(expiresAt));
    }

    public BigDecimal discountFor(long priceVnd, int quantity, Instant now) {
        if (priceVnd <= 0 || quantity <= 0) throw new BadRequestException("Giá hoặc số lượng không hợp lệ");
        if (!validAt(now)) throw new BadRequestException("Mã giảm giá không còn hiệu lực");
        return BigDecimal.valueOf(priceVnd).multiply(BigDecimal.valueOf(quantity))
                .multiply(percentage).divide(BigDecimal.valueOf(100), 0, RoundingMode.HALF_UP);
    }
}
