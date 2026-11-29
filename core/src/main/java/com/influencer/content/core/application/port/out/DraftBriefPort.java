package com.influencer.content.core.application.port.out;

import java.util.UUID;

/**
 * Yêu cầu nội dung của bản nháp từ campaign-service (gọi bằng JWT của KOC đang đăng nhập):
 * tên chiến dịch + brand guideline + nền tảng, mô tả nhiệm vụ. Lỗi → VerificationTemporarilyUnavailableException;
 * KOC không thuộc chiến dịch → OperationNotPermittedException.
 */
public interface DraftBriefPort {

    /** platform: nền tảng đầu tiên của chiến dịch (chữ thường), null nếu không có. taskDescription null nếu không có task. */
    record Brief(String campaignName, String brandGuidelines, String platform, String taskTitle,
                 String taskDescription) {
    }

    Brief brief(UUID campaignId, UUID taskId);
}
