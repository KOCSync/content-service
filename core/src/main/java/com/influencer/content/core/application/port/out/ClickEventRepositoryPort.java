package com.influencer.content.core.application.port.out;

import com.influencer.content.core.domain.model.ClickEvent;

/** Lưu/đếm click vào tracking URL của bài đăng — append-only. */
public interface ClickEventRepositoryPort {

    void save(ClickEvent event);

    long countByPostId(java.util.UUID postId);

    long countByCampaignId(java.util.UUID campaignId);
}
