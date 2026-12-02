package com.influencer.content.core.application.port.in;

import com.influencer.content.core.domain.model.PublishedPostMetrics;

import java.util.List;
import java.util.UUID;

/**
 * Bảng "Bài đã đăng" cho Business ở Campaign Detail: mỗi bài kèm số liệu mới nhất
 * (latest_view/like/comment/share) + tổng snapshot + trạng thái bất thường gần nhất
 * + mã/tên KOC.
 */
public interface GetCampaignPublishedPostMetricsUseCase {

    /**
     * @param businessId null = ADMIN/MODERATOR (không kiểm tra chủ sở hữu);
     *                   BUSINESS phải là chủ campaign (kiểm qua campaign-service).
     */
    List<PublishedPostMetrics> publishedPostMetrics(UUID businessId, UUID campaignId);
}
