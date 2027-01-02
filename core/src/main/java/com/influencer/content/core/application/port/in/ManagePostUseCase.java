package com.influencer.content.core.application.port.in;

import com.influencer.content.core.domain.model.ComplianceCheck;
import com.influencer.content.core.domain.model.ComplianceFlagResolution;
import com.influencer.content.core.domain.model.ComplianceRuleType;
import com.influencer.content.core.domain.model.CheckResult;
import com.influencer.content.core.domain.model.FlagResolution;
import com.influencer.content.core.domain.model.PlatformType;
import com.influencer.content.core.domain.model.PostPerformanceSnapshot;
import com.influencer.content.core.domain.model.PublishedPost;

import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;

/**
 * Bài đăng MXH + AI compliance:
 * BR-4.1 chỉ publish draft đã APPROVED; BR-4.2/4.4 AI check các rule;
 * BR-4.3 post INVALID trả KOC chỉnh sửa, không tính hoàn thành.
 */
public interface ManagePostUseCase {

    record PublishCommand(UUID draftId, PlatformType platform) {
    }

    record RepublishCommand() {
    }

    record ConfirmPublishCommand(String postUrl) {
    }

    /**
     * BIZ-5 — kết quả confirm: post đã ghi + productUrl (link sản phẩm TikTok Shop
     * lấy từ shipment qua obligation) để KOC gắn vào bài; null nếu post ngoài luồng shipment.
     */
    record ConfirmPublishResult(PublishedPost post, String productUrl) {
    }

    record CheckCommand(ComplianceRuleType ruleType, CheckResult result, String flagReason) {
    }

    /** BIZ-5 — kết quả final-verify một campaign: checked = passed + failed (đã verify). */
    record FinalVerifyResult(int checked, int passed, int failed, int skipped) {
    }

    record PayoutVerificationResult(boolean eligible, String reason, UUID postId) {
    }

    PublishedPost publish(UUID callerUserId, PublishCommand command);

    PublishedPost republish(UUID callerUserId, UUID postId, RepublishCommand command);

    ConfirmPublishResult confirmPublish(UUID callerUserId, UUID postId, ConfirmPublishCommand command);

    /** Như {@link #confirmPublish} nhưng do job nền gọi (không có JWT): bỏ kiểm trạng thái campaign. */
    default ConfirmPublishResult confirmPublishFromJob(UUID callerUserId, UUID postId, ConfirmPublishCommand command) {
        return confirmPublish(callerUserId, postId, command);
    }

    /** Ghi kết quả AI check — post chuyển VERIFIED (đủ điều kiện) hoặc INVALID (BR-4.3). */
    List<ComplianceCheck> runComplianceCheck(UUID postId, List<CheckCommand> commands);

    /** Moderator gỡ/giữ cờ vi phạm — post chuyển INVALID/VERIFIED nếu trạng thái thay đổi. */
    ComplianceFlagResolution resolveFlag(UUID postId, ComplianceRuleType ruleType,
                                          UUID moderatorId, FlagResolution resolution, String reason);

    List<PublishedPost> list(UUID businessId, UUID callerUserId, boolean isKoc, UUID campaignId);

    /** Lọc thêm theo task (draft thuộc task) — dùng cho trang khiếu nại của moderator. */
    default List<PublishedPost> list(UUID businessId, UUID callerUserId, boolean isKoc, UUID campaignId,
                                     UUID taskId) {
        return list(businessId, callerUserId, isKoc, campaignId);
    }

    PublishedPost getById(UUID businessId, UUID callerUserId, boolean isKoc, UUID postId);
    List<ComplianceCheck> checksOf(UUID businessId, UUID callerUserId, boolean isKoc,
                                          UUID postId);

    /** Lịch sử snapshot hiệu suất của 1 bài (append-only) — business/KOC/ADMIN xem. */
    List<PostPerformanceSnapshot> performanceOf(UUID businessId, UUID callerUserId, boolean isKoc,
                                                UUID postId);

    /**
     * BIZ-5 — final-verify sau chiến dịch: re-verify post VERIFIED của campaign qua
     * TikTok API (còn bài + mention {@code keyword}); fail → INVALID (BR-4.3).
     * Chống gian lận nâng cao: {@code minEngagementRate} (%, nullable) — bài có
     * stats từ API mà (like+comment+share)/view dưới ngưỡng → INVALID +
     * snapshot hiệu suất lưu append-only + koc-service cập nhật reputation.
     *
     * @param businessId null = ADMIN/MODERATOR (không lọc tenant)
     */
    FinalVerifyResult finalVerifyCampaign(UUID businessId, UUID campaignId, String keyword,
                                          BigDecimal minEngagementRate);

    default int reverifyPublishedPosts(int batchSize) {
        return 0;
    }
    default int collectDailyPerformance(int batchSize) { return 0; }

    /** Fresh platform check immediately before payment is completed. */
    default PayoutVerificationResult verifyForPayout(UUID campaignId, UUID kocId) {
        return new PayoutVerificationResult(false, "VERIFICATION_NOT_IMPLEMENTED", null);
    }
}
