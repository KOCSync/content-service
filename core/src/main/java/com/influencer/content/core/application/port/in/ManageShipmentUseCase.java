package com.influencer.content.core.application.port.in;

import com.influencer.content.core.domain.model.PublishingObligation;
import com.influencer.content.core.domain.model.SampleShipment;

import java.util.List;
import java.util.UUID;

/**
 * FR-09 — Tạo / theo dõi yêu cầu vận chuyển sản phẩm mẫu.
 * FR-10 — KOC xác nhận đã nhận hàng (deliver).
 * A5 — nghĩa vụ đăng bài (publishing_obligations) + scheduler BREACHED.
 */
public interface ManageShipmentUseCase {

    /**
     * requiredPosts null → 1; campaignDurationDays null → 7 (mặc định A5).
     * productUrl (BIZ-5) optional — link sản phẩm TikTok Shop cho KOC gắn bài.
     */
    record CreateCommand(UUID campaignId, UUID kocId, String productName,
                         Integer requiredPosts, Integer campaignDurationDays, String productUrl) {
        public CreateCommand(UUID campaignId, UUID kocId, String productName) {
            this(campaignId, kocId, productName, null, null, null);
        }

        public CreateCommand(UUID campaignId, UUID kocId, String productName,
                             Integer requiredPosts, Integer campaignDurationDays) {
            this(campaignId, kocId, productName, requiredPosts, campaignDurationDays, null);
        }
    }

    SampleShipment create(UUID businessId, CreateCommand command);

    /** Business đánh dấu đã gửi (PENDING → SHIPPED) — kèm trackingNo nếu có. */
    SampleShipment ship(UUID businessId, UUID shipmentId, String trackingNo);

    /** Business huỷ yêu cầu còn PENDING (giữ chỗ được trả lại). */
    void cancel(UUID businessId, UUID shipmentId);

    /** FR-10 — KOC xác nhận nhận hàng (SHIPPED → DELIVERED, set receivedAt + tạo obligation A5). */
    SampleShipment deliver(UUID callerUserId, boolean isAdmin, UUID shipmentId);

    /** FR-09 — theo dõi trạng thái giao hàng theo chiến dịch. */
    List<SampleShipment> list(UUID businessId, UUID campaignId);

    /** KOC xem lô hàng của chính mình (resolve userId → kocId). */
    List<SampleShipment> listMineShipments(UUID callerUserId);

    SampleShipment getById(UUID businessId, UUID shipmentId);

    /** Scheduler — quét obligation OPEN quá deadline → BREACHED. Trả số dòng chuyển. */
    int checkOverdue(java.time.Instant now);

    /** A5 — danh sách obligation của KOC đang đăng nhập (resolve userId → kocId). */
    List<PublishingObligation> listMine(UUID callerUserId);

    /**
     * A5 — xem 1 obligation: KOC chủ obligation, hoặc BUSINESS/ADMIN chủ lô hàng
     * (businessId null = ADMIN không lọc tenant).
     */
    PublishingObligation getObligation(UUID callerUserId, boolean isKoc, UUID businessId,
                                       UUID obligationId);
}
