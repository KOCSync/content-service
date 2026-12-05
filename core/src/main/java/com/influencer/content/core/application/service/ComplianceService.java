package com.influencer.content.core.application.service;

import com.influencer.content.core.application.port.in.RunComplianceUseCase;
import com.influencer.content.core.application.port.out.ComplianceCheckRepositoryPort;
import com.influencer.content.core.application.port.out.ComplianceFlagResolutionRepositoryPort;
import com.influencer.content.core.application.port.out.PostRepositoryPort;
import com.influencer.content.core.domain.exception.PostNotFoundException;
import com.influencer.content.core.domain.model.CheckResult;
import com.influencer.content.core.domain.model.ComplianceCheck;
import com.influencer.content.core.domain.model.ComplianceRuleType;
import com.influencer.content.core.domain.model.FlagResolution;
import com.influencer.content.core.domain.model.PostStatus;

import java.util.List;
import java.util.UUID;

/** Checks whether a post has unresolved compliance findings before it can proceed. */
public class ComplianceService implements RunComplianceUseCase {

    private static final String LEGACY_URL_FLAG =
            "Mock AI: phat hien noi dung media co dau hieu khong phu hop (mediaUrl chua 'bad')";

    private final PostRepositoryPort posts;
    private final ComplianceCheckRepositoryPort checks;
    private final ComplianceFlagResolutionRepositoryPort resolutions;

    public ComplianceService(PostRepositoryPort posts, ComplianceCheckRepositoryPort checks,
                             ComplianceFlagResolutionRepositoryPort resolutions) {
        this.posts = posts;
        this.checks = checks;
        this.resolutions = resolutions;
    }

    @Override
    public List<ComplianceCheck> runChecks(UUID postId) {
        var post = posts.findById(postId)
                .orElseThrow(() -> new PostNotFoundException("Không tìm thấy bài đăng " + postId));
        if (post.getStatus() != PostStatus.PENDING_CHECK) {
            return List.of();
        }

        // Keep the original findings for audit. This service evaluates existing findings only.
        var activeFailures = checks.findByPostId(postId).stream()
                .filter(check -> check.getResult() == CheckResult.FAIL)
                .filter(this::stillBlocksPublishing)
                .toList();
        post.markChecked(activeFailures.isEmpty() ? PostStatus.VERIFIED : PostStatus.INVALID);
        posts.save(post);
        return activeFailures;
    }

    private boolean stillBlocksPublishing(ComplianceCheck check) {
        var resolution = resolutions.findLatest(check.getPostId(), check.getRuleType())
                .filter(value -> !value.getResolvedAt().isBefore(check.getCheckedAt()));
        if (resolution.isPresent()) {
            return resolution.get().getResolution() != FlagResolution.OVERRULED;
        }
        boolean legacyRule = check.getRuleType() == ComplianceRuleType.MANDATORY_HASHTAG
                || check.getRuleType() == ComplianceRuleType.INAPPROPRIATE_CONTENT;
        return !legacyRule || !LEGACY_URL_FLAG.equals(check.getFlagReason());
    }
}
