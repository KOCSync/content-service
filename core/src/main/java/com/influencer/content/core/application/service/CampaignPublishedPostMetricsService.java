package com.influencer.content.core.application.service;

import com.influencer.content.core.application.port.in.GetCampaignPublishedPostMetricsUseCase;
import com.influencer.content.core.application.port.out.CampaignOwnerPort;
import com.influencer.content.core.application.port.out.KocIdentityPort;
import com.influencer.content.core.application.port.out.PostRepositoryPort;
import com.influencer.content.core.domain.exception.OperationNotPermittedException;
import com.influencer.content.core.domain.model.PublishedPostMetrics;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;

/**
 * Business xem bảng "Bài đã đăng" của một campaign: đọc latest_* trên published_posts
 * (không JOIN snapshot), kèm tổng số snapshot + anomaly gần nhất, và tra mã/tên KOC
 * (cache trong adapter). BUSINESS chỉ thấy campaign của mình — kiểm chủ sở hữu qua
 * campaign-service. ADMIN/MODERATOR (businessId = null) bỏ qua kiểm chủ.
 */
public final class CampaignPublishedPostMetricsService
        implements GetCampaignPublishedPostMetricsUseCase {

    private final PostRepositoryPort posts;
    private final CampaignOwnerPort campaignOwners;
    private final KocIdentityPort kocIdentities;

    public CampaignPublishedPostMetricsService(PostRepositoryPort posts,
                                               CampaignOwnerPort campaignOwners,
                                               KocIdentityPort kocIdentities) {
        this.posts = Objects.requireNonNull(posts, "posts");
        this.campaignOwners = Objects.requireNonNull(campaignOwners, "campaignOwners");
        this.kocIdentities = Objects.requireNonNull(kocIdentities, "kocIdentities");
    }

    @Override
    public List<PublishedPostMetrics> publishedPostMetrics(UUID businessId, UUID campaignId) {
        if (campaignId == null) {
            throw new OperationNotPermittedException("campaignId is required");
        }
        if (businessId != null) {
            UUID owner = campaignOwners.requireBusinessId(campaignId);
            if (!businessId.equals(owner)) {
                throw new OperationNotPermittedException(
                        "Chỉ chủ chiến dịch mới xem được bài đã đăng của chiến dịch này");
            }
        }
        List<PublishedPostMetrics> rows = posts.findByCampaignIdWithMetrics(campaignId);
        if (rows.isEmpty()) {
            return rows;
        }
        // Resolve KOC code/name một lần / kocId (adapter đã cache), tránh N lần gọi.
        Map<UUID, KocIdentityPort.KocIdentity> identities = new HashMap<>();
        return rows.stream().map(row -> {
            UUID kocId = row.post().getKocId();
            if (kocId == null) {
                return row;
            }
            KocIdentityPort.KocIdentity id = identities.computeIfAbsent(kocId,
                    kocIdentities::resolve);
            if (id == null) {
                return row;
            }
            return row.withKocIdentity(id.code(), id.fullName());
        }).toList();
    }
}
