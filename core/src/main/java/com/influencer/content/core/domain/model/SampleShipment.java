package com.influencer.content.core.domain.model;

import com.influencer.content.core.domain.exception.BadRequestException;
import com.influencer.content.core.domain.exception.ConflictException;

import java.time.Instant;
import java.util.UUID;

/**
 * ERD table {@code sample_shipments} (FR-09): yêu cầu vận chuyển sản phẩm mẫu.
 *
 * <p>State machine: {@code PENDING → SHIPPED → DELIVERED} (không lùi).
 * {@code receivedAt} set ở DELIVERED — gate bắt buộc cho BR-3.1/3.2
 * (KOC chỉ upload draft sau khi xác nhận nhận hàng).</p>
 *
 * <p>Ship/cancel chỉ được gọi khi inventory (cùng campaignId + productName) đã được
 * cập nhật — use case service điều phối cả hai trong 1 transaction.</p>
 */
public final class SampleShipment {

    private final UUID id;
    private final UUID campaignId;
    private final UUID businessId;
    private final UUID kocId;
    private final String productName;
    /** BIZ-5 — link san pham TikTok Shop de KOC gan vao bai (khong redirect boi server). */
    private final String productUrl;
    private final int requiredPosts;
    private final int campaignDurationDays;
    private String trackingNo;
    private ShipmentStatus status;
    private final Instant createdAt;
    private Instant shippedAt;
    private Instant receivedAt;

    private SampleShipment(UUID id, UUID campaignId, UUID businessId, UUID kocId, String productName,
                           String productUrl, int requiredPosts, int campaignDurationDays,
                           String trackingNo, ShipmentStatus status, Instant createdAt,
                           Instant shippedAt, Instant receivedAt) {
        this.id = id;
        this.campaignId = campaignId;
        this.businessId = businessId;
        this.kocId = kocId;
        this.productName = productName;
        this.productUrl = productUrl;
        this.requiredPosts = requiredPosts;
        this.campaignDurationDays = campaignDurationDays;
        this.trackingNo = trackingNo;
        this.status = status;
        this.createdAt = createdAt;
        this.shippedAt = shippedAt;
        this.receivedAt = receivedAt;
    }

    /** Tạo yêu cầu mới — luôn bắt đầu ở PENDING (FR-09), không kèm link sản phẩm. */
    public static SampleShipment create(UUID campaignId, UUID businessId, UUID kocId,
                                        String productName, int requiredPosts,
                                        int campaignDurationDays, Instant now) {
        return create(campaignId, businessId, kocId, productName, null,
                requiredPosts, campaignDurationDays, now);
    }

    /**
     * Tạo yêu cầu mới (BIZ-5) — kèm link sản phẩm TikTok Shop để KOC
     * gắn vào bài đăng (productUrl blank → null).
     */
    public static SampleShipment create(UUID campaignId, UUID businessId, UUID kocId,
                                        String productName, String productUrl,
                                        int requiredPosts, int campaignDurationDays, Instant now) {
        if (kocId == null) {
            throw new BadRequestException("kocId không được để trống");
        }
        String name = productName == null ? null : productName.trim();
        if (name == null || name.isBlank()) {
            throw new BadRequestException("productName không được để trống");
        }
        if (requiredPosts < 1) {
            throw new BadRequestException("requiredPosts phải >= 1");
        }
        if (campaignDurationDays < 1) {
            throw new BadRequestException("campaignDurationDays phải >= 1");
        }
        String url = productUrl == null || productUrl.trim().isBlank() ? null : productUrl.trim();
        Instant nowRef = now == null ? Instant.now() : now;
        return new SampleShipment(UUID.randomUUID(), campaignId, businessId, kocId, name, url,
                requiredPosts, campaignDurationDays, null, ShipmentStatus.PENDING, nowRef,
                null, null);
    }

    /** Khôi phục từ persistence. */
    public static SampleShipment restore(UUID id, UUID campaignId, UUID businessId, UUID kocId,
                                         String productName, String productUrl,
                                         int requiredPosts, int campaignDurationDays,
                                         String trackingNo, ShipmentStatus status,
                                         Instant createdAt, Instant shippedAt, Instant receivedAt) {
        return new SampleShipment(id, campaignId, businessId, kocId, productName, productUrl,
                requiredPosts, campaignDurationDays, trackingNo, status, createdAt,
                shippedAt, receivedAt);
    }

    /** PENDING → SHIPPED (Business xác nhận đã gửi hàng). */
    public void markShipped(String newTrackingNo, Instant now) {
        if (status != ShipmentStatus.PENDING) {
            throw new ConflictException(
                    "Chỉ chuyển sang SHIPPED khi đang PENDING (hiện tại: " + status + ")");
        }
        String tracking = newTrackingNo == null || newTrackingNo.isBlank()
                ? this.trackingNo : newTrackingNo.trim();
        this.trackingNo = tracking;
        this.status = ShipmentStatus.SHIPPED;
        this.shippedAt = now;
    }

    /** SHIPPED → DELIVERED (FR-10 — KOC xác nhận đã nhận, gate BR-3.1/3.2). */
    public void markDelivered(Instant now) {
        if (status != ShipmentStatus.SHIPPED) {
            throw new ConflictException(
                    "Chỉ chuyển sang DELIVERED khi đang SHIPPED (hiện tại: " + status + ")");
        }
        this.status = ShipmentStatus.DELIVERED;
        this.receivedAt = now;
    }

    public UUID getId() {
        return id;
    }

    public UUID getCampaignId() {
        return campaignId;
    }

    public UUID getBusinessId() {
        return businessId;
    }

    public UUID getKocId() {
        return kocId;
    }

    public String getProductName() {
        return productName;
    }

    /** BIZ-5 — link sản phẩm (TikTok Shop) để KOC gắn vào bài. */
    public String getProductUrl() {
        return productUrl;
    }

    /** A5 — số bài KOC phải đăng để hoàn thành nghĩa vụ. */
    public int getRequiredPosts() {
        return requiredPosts;
    }

    /** A5 — số ngày từ lúc nhận hàng tới chót đăng bài. */
    public int getCampaignDurationDays() {
        return campaignDurationDays;
    }

    public String getTrackingNo() {
        return trackingNo;
    }

    public ShipmentStatus getStatus() {
        return status;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }

    public Instant getShippedAt() {
        return shippedAt;
    }

    public Instant getReceivedAt() {
        return receivedAt;
    }
}
