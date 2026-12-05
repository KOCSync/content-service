package com.influencer.content.core.domain.model;

import com.influencer.content.core.domain.exception.BadRequestException;
import com.influencer.content.core.domain.exception.ConflictException;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Instant;
import java.util.Objects;
import java.util.UUID;

/** A COD order whose price and commission are fixed when the order is created. */
public final class ShopOrder {
    public enum Status { NEW, CONFIRMED, COMPLETED, CANCELLED }

    private final UUID id;
    private final UUID campaignId;
    private final UUID kocId;
    private final int quantity;
    private final BigDecimal unitPrice;
    private final BigDecimal commissionRate;
    private final Instant createdAt;
    private Status status;

    public ShopOrder(UUID id, UUID campaignId, UUID kocId, int quantity, BigDecimal unitPrice,
                     BigDecimal commissionRate, Instant createdAt) {
        this.id = Objects.requireNonNull(id);
        this.campaignId = Objects.requireNonNull(campaignId);
        this.kocId = Objects.requireNonNull(kocId);
        if (quantity <= 0 || unitPrice == null || unitPrice.signum() <= 0 || unitPrice.scale() > 0
                || commissionRate == null || commissionRate.signum() < 0
                || commissionRate.compareTo(BigDecimal.valueOf(100)) > 0) {
            throw new BadRequestException("Số lượng, giá hoặc tỷ lệ hoa hồng không hợp lệ");
        }
        this.quantity = quantity;
        this.unitPrice = unitPrice;
        this.commissionRate = commissionRate;
        this.createdAt = Objects.requireNonNull(createdAt);
        this.status = Status.NEW;
    }

    public void confirm() { transition(Status.NEW, Status.CONFIRMED); }
    public void complete() { transition(Status.CONFIRMED, Status.COMPLETED); }

    public void cancel() {
        if (status != Status.NEW && status != Status.CONFIRMED) {
            throw new ConflictException("Không thể hủy đơn ở trạng thái hiện tại");
        }
        status = Status.CANCELLED;
    }

    private void transition(Status expected, Status next) {
        if (status != expected) throw new ConflictException("Trạng thái đơn không hợp lệ");
        status = next;
    }

    public BigDecimal total() { return unitPrice.multiply(BigDecimal.valueOf(quantity)); }
    public BigDecimal estimatedCommission() {
        return status == Status.COMPLETED
                ? total().multiply(commissionRate).divide(BigDecimal.valueOf(100), 0, RoundingMode.HALF_UP)
                : BigDecimal.ZERO;
    }
    public UUID id() { return id; }
    public UUID campaignId() { return campaignId; }
    public UUID kocId() { return kocId; }
    public int quantity() { return quantity; }
    public Instant createdAt() { return createdAt; }
    public Status status() { return status; }
}
