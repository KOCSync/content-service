package com.influencer.content.core.application.service;

import com.influencer.content.core.application.port.out.ComplianceCheckRepositoryPort;
import com.influencer.content.core.application.port.out.ComplianceFlagResolutionRepositoryPort;
import com.influencer.content.core.application.port.out.PostRepositoryPort;
import com.influencer.content.core.domain.model.*;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.*;

class ComplianceServiceTest {
    private static final String LEGACY_REASON =
            "Mock AI: phat hien noi dung media co dau hieu khong phu hop (mediaUrl chua 'bad')";
    private final UUID postId = UUID.randomUUID();
    private final Instant time = Instant.parse("2026-12-05T04:55:09Z");
    private final PostRepositoryPort posts = mock(PostRepositoryPort.class);
    private final ComplianceCheckRepositoryPort checks = mock(ComplianceCheckRepositoryPort.class);
    private final ComplianceFlagResolutionRepositoryPort resolutions = mock(ComplianceFlagResolutionRepositoryPort.class);
    private final PublishedPost post = mock(PublishedPost.class);
    private final ComplianceService service = new ComplianceService(posts, checks, resolutions);

    @BeforeEach void setUp() {
        when(posts.findById(postId)).thenReturn(Optional.of(post));
        when(post.getStatus()).thenReturn(PostStatus.PENDING_CHECK);
    }

    @Test void newPostWithoutFindingsDoesNotCreateInventedCheckResults() {
        assertThat(service.runChecks(postId)).isEmpty();
        verify(post).markChecked(PostStatus.VERIFIED);
        verify(checks).findByPostId(postId);
        verifyNoMoreInteractions(checks);
    }

    @Test void removesOnlyLegacyUrlFindingsFromTheDecision() {
        when(checks.findByPostId(postId)).thenReturn(List.of(
                failure(ComplianceRuleType.MANDATORY_HASHTAG, LEGACY_REASON),
                failure(ComplianceRuleType.INAPPROPRIATE_CONTENT, LEGACY_REASON)));
        assertThat(service.runChecks(postId)).isEmpty();
        verify(post).markChecked(PostStatus.VERIFIED);
    }

    @Test void realFindingsAndModeratorDecisionsStillBlockThePost() {
        var real = failure(ComplianceRuleType.MANDATORY_HASHTAG, "Required campaign hashtag is missing");
        var reviewed = failure(ComplianceRuleType.INAPPROPRIATE_CONTENT, LEGACY_REASON);
        when(checks.findByPostId(postId)).thenReturn(List.of(real, reviewed));
        when(resolutions.findLatest(postId, reviewed.getRuleType())).thenReturn(Optional.of(
                ComplianceFlagResolution.create(postId, reviewed.getRuleType(), UUID.randomUUID(),
                        FlagResolution.UPHELD, "Reviewed", time.plusSeconds(1))));
        assertThat(service.runChecks(postId)).containsExactly(real, reviewed);
        verify(post).markChecked(PostStatus.INVALID);
    }

    private ComplianceCheck failure(ComplianceRuleType rule, String reason) {
        return ComplianceCheck.create(postId, rule, CheckResult.FAIL, reason, time);
    }
}
