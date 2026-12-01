package com.influencer.content.core.application.port.in;

import com.influencer.content.core.domain.model.PostPerformanceSnapshot;

import java.util.UUID;

/**
 * Làm mới số liệu (view/like/comment/share) của một bài đã đăng, ngay lập tức.
 *
 * <p>Quyền: KOC chủ bài, BUSINESS của campaign, ADMIN, MODERATOR.
 * Cooldown 60 giây/bài để không đốt rate limit của platform API.</p>
 */
public interface RefreshPostMetricsUseCase {

    int COOLDOWN_SECONDS = 60;

    PostPerformanceSnapshot refresh(UUID callerUserId, UUID callerBusinessId, boolean isKoc,
                                    boolean isModerator, UUID postId);
}
