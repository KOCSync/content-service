package com.influencer.content.core.domain.model;

import com.influencer.content.core.domain.exception.BadRequestException;
import com.influencer.content.core.domain.exception.ConflictException;

import java.time.Duration;
import java.time.Instant;
import java.util.Objects;
import java.util.UUID;

/**
 * A5 — nghĩa vụ đăng bài gắn 1-1 với (campaignId, kocId) — UNIQUE ở DB
 * (migration 026). View Task tính trạng thái từ bản ghi này + draft + post.
 *
 * <p>Nguồn deadline theo loại campaign (quyết định nhóm 03/11):
 * có mẫu — receivedAt + campaignDurationDays (không đổi hành vi hiện có);
 * không mẫu — confirmedAt + campaignDurationDays (KOC confirm terms).</p>
 *
 * <p>Lưu ý: obligation không có shipment (campaign không mẫu) sau này nếu
 * Business tạo shipment mẫu và KOC xác nhận, deadline được rebase về
 * receivedAt + days khi KOC nhận hàng trong khi shipmentId đang rỗng.</p>
 */
public final class PublishingObligation {

    private final UUID id;
    private UUID shipmentId;
    private final UUID campaignId;
    private final UUID kocId;
    private final UUID businessId;
    private final Instant confirmedAt;
    private int requiredPosts;
    private int verifiedPostCount;
    private Instant deadline;
    private ObligationStatus status;
    private final Instant createdAt;
    private Instant updatedAt;

    private PublishingObligation(UUID id, UUID shipmentId, UUID campaignId, UUID kocId,
                                 UUID businessId, Instant confirmedAt, int requiredPosts,
                                 int verifiedPostCount, Instant deadline, ObligationStatus status,
                                 Instant createdAt, Instant updatedAt) {
        this.id = Objects.requireNonNull(id, "id");
        this.shipmentId = shipmentId;
        this.campaignId = Objects.requireNonNull(campaignId, "campaignId");
        this.kocId = Objects.requireNonNull(kocId, "kocId");
        this.businessId = businessId;
        this.confirmedAt = confirmedAt;
        this.requiredPosts = requiredPosts;
        this.verifiedPostCount = verifiedPostCount;
        this.deadline = Objects.requireNonNull(deadline, "deadline");
        this.status = Objects.requireNonNull(status, "status");
        this.createdAt = Objects.requireNonNull(createdAt, "createdAt");
        this.updatedAt = updatedAt;
    }

    /** Hành vi hiện có (campaign có mẫu): obligation mở khi KOC nhận hàng. */
    public static PublishingObligation create(UUID shipmentId, UUID campaignId, UUID kocId,
                                              int requiredPosts, int campaignDurationDays,
                                              Instant receivedAt) {
        return create(shipmentId, campaignId, kocId, null, requiredPosts,
                campaignDurationDays, receivedAt);
    }

    /** Campaign có mẫu — deadline = receivedAt + campaignDurationDays. */
    public static PublishingObligation create(UUID shipmentId, UUID campaignId, UUID kocId,
                                              UUID businessId, int requiredPosts,
                                              int campaignDurationDays, Instant receivedAt) {
        if (shipmentId == null) {
            throw new BadRequestException("shipmentId không được để trống");
        }
        int[] bounds = requireCounts(requiredPosts, campaignDurationDays);
        Instant received = Objects.requireNonNull(receivedAt, "receivedAt");
        return new PublishingObligation(UUID.randomUUID(), shipmentId, campaignId, kocId,
                businessId, null, bounds[0], 0, received.plus(Duration.ofDays(bounds[1])),
                ObligationStatus.OPEN, received, null);
    }

    /** Campaign không mẫu — deadline = confirmedAt + campaignDurationDays. */
    public static PublishingObligation createWithoutShipment(UUID campaignId, UUID kocId,
                                                             UUID businessId, int requiredPosts,
                                                             int campaignDurationDays,
                                                             Instant confirmedAt) {
        int[] bounds = requireCounts(requiredPosts, campaignDurationDays);
        Instant confirmed = Objects.requireNonNull(confirmedAt, "confirmedAt");
        return new PublishingObligation(UUID.randomUUID(), null, campaignId, kocId, businessId,
                confirmed, bounds[0], 0, confirmed.plus(Duration.ofDays(bounds[1])),
                ObligationStatus.OPEN, confirmed, null);
    }

    private static int[] requireCounts(int requiredPosts, int campaignDurationDays) {
        if (requiredPosts < 1) {
            throw new BadRequestException("requiredPosts phải >= 1");
        }
        if (campaignDurationDays < 1) {
            throw new BadRequestException("campaignDurationDays phải >= 1");
        }
        return new int[] {requiredPosts, campaignDurationDays};
    }

    /** Khôi phục từ persistence sau migration 026 (đầy đủ businessId + confirmedAt). */
    public static PublishingObligation restore(UUID id, UUID shipmentId, UUID campaignId,
                                               UUID kocId, UUID businessId, Instant confirmedAt,
                                               int requiredPosts, int verifiedPostCount,
                                               Instant deadline, ObligationStatus status,
                                               Instant createdAt, Instant updatedAt) {
        return new PublishingObligation(id, shipmentId, campaignId, kocId, businessId, confirmedAt,
                requiredPosts, verifiedPostCount, deadline, status, createdAt, updatedAt);
    }

    /** Khôi phục legacy (trước migration 026) — businessId=null, confirmedAt=null. */
    public static PublishingObligation restore(UUID id, UUID shipmentId, UUID campaignId,
                                               UUID kocId, int requiredPosts,
                                               int verifiedPostCount, Instant deadline,
                                               ObligationStatus status, Instant createdAt) {
        return new PublishingObligation(id, shipmentId, campaignId, kocId, null, null,
                requiredPosts, verifiedPostCount, deadline, status, createdAt, null);
    }

    /** Ghi 1 bài đã confirm hợp lệ (A5 gate): chỉ khi OPEN và chưa quá deadline.
     *  Đủ {@code requiredPosts} → FULFILLED. */
    public void confirmPost(Instant now) {
        if (status != ObligationStatus.OPEN) {
            throw new ConflictException(
                    "Chỉ ghi bài khi obligation còn OPEN (hiện tại: " + status + ")");
        }
        Instant nowRef = now == null ? Instant.now() : now;
        if (nowRef.isAfter(deadline)) {
            throw new ConflictException("Nghĩa vụ đã quá hạn chót đăng bài (deadline "
                    + deadline + ")");
        }
        verifiedPostCount++;
        if (verifiedPostCount >= requiredPosts) {
            status = ObligationStatus.FULFILLED;
        }
        touch(nowRef);
    }

    /** Scheduler: OPEN + quá deadline → BREACHED. Trả true nếu vừa chuyển. */
    public boolean markBreached(Instant now) {
        if (status != ObligationStatus.OPEN) {
            return false;
        }
        Instant nowRef = now == null ? Instant.now() : now;
        if (!nowRef.isAfter(deadline)) {
            return false;
        }
        status = ObligationStatus.BREACHED;
        touch(nowRef);
        return true;
    }

    /**
     * Campaign có mẫu nhưng obligation được tạo sớm từ confirm-terms (chưa có sample):
     * khi shipment thật được KOC xác nhận, deadline chuyển receivedAt + days theo
     * quy tắc nhóm — shipmentId được gắn, hành vi cũ không đổi. No-op khi đã có shipment.
     */
    public boolean attachShipment(UUID shipmentId, Integer requiredPosts,
                                  Integer campaignDurationDays, Instant receivedAt, Instant now) {
        if (this.shipmentId != null) {
            return false;
        }
        Objects.requireNonNull(shipmentId, "shipmentId");
        Instant received = Objects.requireNonNull(receivedAt, "receivedAt");
        this.shipmentId = shipmentId;
        if (requiredPosts != null && requiredPosts >= 1 && requiredPosts != this.requiredPosts) {
            this.requiredPosts = requiredPosts;
        }
        this.deadline = received.plus(Duration.ofDays(campaignDurationDays == null ? 7 : campaignDurationDays));
        touch(now == null ? received : now);
        return true;
    }

    private void touch(Instant now) {
        this.updatedAt = now;
    }

    public UUID getId() {
        return id;
    }

    public UUID getShipmentId() {
        return shipmentId;
    }

    public UUID getCampaignId() {
        return campaignId;
    }

    public UUID getKocId() {
        return kocId;
    }

    public UUID getBusinessId() {
        return businessId;
    }

    public Instant getConfirmedAt() {
        return confirmedAt;
    }

    public int getRequiredPosts() {
        return requiredPosts;
    }

    public int getVerifiedPostCount() {
        return verifiedPostCount;
    }

    public Instant getDeadline() {
        return deadline;
    }

    public ObligationStatus getStatus() {
        return status;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }

    public Instant getUpdatedAt() {
        return updatedAt;
    }
}
