package com.influencer.content.core.application.port.out;

import com.influencer.content.core.domain.model.ShopOrder.Status;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface ShopCheckoutPort {
    record Link(UUID id, UUID kocId) {}
    record Price(BigDecimal subtotal, BigDecimal discount, BigDecimal total) {}
    record Receipt(String orderCode, Price price) {}
    record Delivery(String name, String phone, String address) {}
    record Order(UUID id, UUID campaignId, UUID businessId, UUID productId, UUID kocId, UUID linkId,
                 String productName, int quantity, long unitPrice, BigDecimal commissionRate,
                 String coupon, String source, Delivery delivery, Receipt receipt, Status status, Instant createdAt) {}
    record Sales(long completedOrders, long units, BigDecimal revenue, BigDecimal estimatedCommission) {}

    Link getOrCreateLink(UUID campaignId, UUID productId, UUID kocId, UUID id, String tokenHash);
    Optional<Link> findLink(UUID campaignId, UUID productId, String tokenHash);
    Optional<UUID> findCouponKoc(UUID businessId, UUID campaignId, String code);
    void ensureCoupon(UUID businessId, UUID campaignId, UUID kocId);
    Optional<Order> findOrder(UUID campaignId, UUID id);
    void insert(Order order);
    List<Order> listOrders(UUID businessId, UUID campaignId, int page);
    boolean transition(UUID businessId, UUID campaignId, UUID id, Status previous, Status next);
    Sales sales(UUID campaignId, UUID kocId);
}
