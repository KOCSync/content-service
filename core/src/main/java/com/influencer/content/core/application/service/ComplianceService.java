package com.influencer.content.core.application.service;

import com.influencer.content.core.application.port.in.RunComplianceUseCase;
import com.influencer.content.core.application.port.out.ComplianceCheckRepositoryPort;
import com.influencer.content.core.application.port.out.DraftRepositoryPort;
import com.influencer.content.core.application.port.out.PostRepositoryPort;
import com.influencer.content.core.domain.model.CheckResult;
import com.influencer.content.core.domain.model.ComplianceCheck;
import com.influencer.content.core.domain.model.ComplianceRuleType;
import com.influencer.content.core.domain.model.ContentDraft;
import com.influencer.content.core.domain.model.PostStatus;
import com.influencer.content.core.domain.model.PublishedPost;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * MOCK AI compliance (BR-4.2/4.4) — deterministic rules, khong phai AI that.
 *
 * <p>5 rule co ban (BR-4.2) luon chay. 4 rule violation (BR-4.4) chi ghi row khi co FAIL
 * (MISSING_REQUIRED_ELEMENT, DUPLICATE_CONTENT, UNAUTHORIZED_AI_CONTENT luon PASS -> khong ghi).
 * INAPPROPRIATE_CONTENT FAIL neu draft mediaUrl chua "bad".</p>
 *
 * <p>Sau nay thay bang AI that chi can doi phan thuc thi trong method nay —
 * port/chu ky GUI event khong doi.</p>
 */
public class ComplianceService implements RunComplianceUseCase {

    private final PostRepositoryPort posts;
    private final ComplianceCheckRepositoryPort checks;
    private final DraftRepositoryPort drafts;

    public ComplianceService(PostRepositoryPort posts,
                             ComplianceCheckRepositoryPort checks,
                             DraftRepositoryPort drafts) {
        this.posts = posts;
        this.checks = checks;
        this.drafts = drafts;
    }

    @Override
    public List<ComplianceCheck> runChecks(UUID postId) {
        PublishedPost post = posts.findById(postId)
                .orElseThrow(() -> new RuntimeException("Khong tim thay post " + postId));
        if (post.getStatus() != PostStatus.PENDING_CHECK) {
            return List.of();
        }
        Instant now = Instant.now();

        boolean recheckAfterFail = checks.findByPostId(postId).stream()
                .anyMatch(c -> c.getResult() == CheckResult.FAIL);
        boolean badContent = !recheckAfterFail
                && drafts.findById(post.getDraftId())
                .map(ContentDraft::getMediaUrl)
                .map(url -> url.contains("bad"))
                .orElse(false);

        List<ComplianceCheck> rows = new ArrayList<>();
        rows.add(rule(postId, ComplianceRuleType.MANDATORY_HASHTAG, badContent, now));
        rows.add(rule(postId, ComplianceRuleType.BRAND_TAG, false, now));
        rows.add(rule(postId, ComplianceRuleType.PROMO_LINK, false, now));
        rows.add(rule(postId, ComplianceRuleType.DISCOUNT_CODE, false, now));
        rows.add(rule(postId, ComplianceRuleType.PUBLISH_DEADLINE, false, now));

        if (badContent) {
            rows.add(ComplianceCheck.create(postId, ComplianceRuleType.INAPPROPRIATE_CONTENT,
                    CheckResult.FAIL,
                    "Mock AI: phat hien noi dung media co dau hieu khong phu hop (mediaUrl chua 'bad')",
                    now));
        }

        boolean allPass = rows.stream().allMatch(r -> r.getResult() == CheckResult.PASS);
        post.markChecked(allPass ? PostStatus.VERIFIED : PostStatus.INVALID);
        posts.save(post);
        return checks.saveAll(rows);
    }

    private ComplianceCheck rule(UUID postId, ComplianceRuleType type, boolean fail, Instant now) {
        if (!fail) {
            return ComplianceCheck.create(postId, type, CheckResult.PASS, null, now);
        }
        return ComplianceCheck.create(postId, type, CheckResult.FAIL,
                "Mock AI: phat hien noi dung media co dau hieu khong phu hop (mediaUrl chua 'bad')",
                now);
    }
}