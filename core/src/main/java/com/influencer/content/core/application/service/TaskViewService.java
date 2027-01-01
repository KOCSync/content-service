package com.influencer.content.core.application.service;

import com.influencer.content.core.application.port.in.GetTaskViewQuery;
import com.influencer.content.core.application.port.out.DraftRepositoryPort;
import com.influencer.content.core.application.port.out.ObligationRepositoryPort;
import com.influencer.content.core.application.port.out.PostRepositoryPort;
import com.influencer.content.core.domain.model.ContentDraft;
import com.influencer.content.core.domain.model.DraftStatus;
import com.influencer.content.core.domain.model.ObligationStatus;
import com.influencer.content.core.domain.model.PostStatus;
import com.influencer.content.core.domain.model.PublishedPost;
import com.influencer.content.core.domain.model.PublishingObligation;
import com.influencer.content.core.domain.model.TaskStatus;
import com.influencer.content.core.domain.model.TaskView;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Collectors;

/**
 * F15 — computed task view từ obligation + draft + post.
 * Batch query: lấy obligations theo list → collect (campaignId,kocId) → query
 * draft & post 1 lần mỗi bảng → compute status per task.
 */
public class TaskViewService implements GetTaskViewQuery {

    private final ObligationRepositoryPort obligations;
    private final DraftRepositoryPort drafts;
    private final PostRepositoryPort posts;

    public TaskViewService(ObligationRepositoryPort obligations,
                           DraftRepositoryPort drafts,
                           PostRepositoryPort posts) {
        this.obligations = obligations;
        this.drafts = drafts;
        this.posts = posts;
    }

    @Override
    public TaskPage listForKoc(UUID kocId, UUID campaignId, int page, int size) {
        List<PublishingObligation> source = obligations.findByKocId(kocId);
        if (campaignId != null) {
            source = source.stream()
                    .filter(o -> campaignId.equals(o.getCampaignId()))
                    .toList();
        }
        List<TaskView> allViews = buildViews(source);
        int total = allViews.size();
        int safePage = Math.max(page, 0);
        int safeSize = Math.max(size, 0);
        int from = (int) Math.min((long) safePage * safeSize, total);
        int to = (int) Math.min(((long) safePage + 1) * safeSize, total);
        return new TaskPage(allViews.subList(from, to), page, size, total);
    }

    private List<TaskView> buildViews(List<PublishingObligation> source) {
        if (source.isEmpty()) {
            return List.of();
        }
        // Batch query: collect unique (campaignId, kocId) pairs
        // Vì tất cả obligations cùng một KOC (kocId đồng nhất), chỉ cần query draft+post theo campaign.
        UUID kocId = source.get(0).getKocId();
        List<UUID> campaignIds = source.stream()
                .map(PublishingObligation::getCampaignId)
                .distinct()
                .toList();

        Map<String, List<ContentDraft>> draftByCampaign = drafts.findByKocId(kocId).stream()
                .collect(Collectors.groupingBy(d -> d.getCampaignId() + "|" + kocId));

        // Với post: dùng findByCampaignIdAndKocId cho từng campaign riêng biệt
        Map<String, List<PublishedPost>> postByCampaign = campaignIds.stream()
                .collect(Collectors.toMap(
                        cid -> cid + "|" + kocId,
                        cid -> posts.findByCampaignIdAndKocId(cid, kocId)));

        List<TaskView> views = new ArrayList<>(source.size());
        for (PublishingObligation o : source) {
            String key = o.getCampaignId() + "|" + o.getKocId();
            List<ContentDraft> campaignDrafts = draftByCampaign.getOrDefault(key, List.of());
            List<PublishedPost> campaignPosts = postByCampaign.getOrDefault(key, List.of());
            views.add(buildTaskView(o, campaignDrafts, campaignPosts));
        }
        views.sort(Comparator.comparing(TaskView::deadline));
        return views;
    }

    static TaskView buildTaskView(PublishingObligation o,
                                  List<ContentDraft> drafts,
                                  List<PublishedPost> posts) {
        TaskStatus status = computeStatus(o, drafts, posts);

        String draftStatus = findLatestDraft(drafts).map(d -> d.getStatus().name()).orElse(null);
        String postStatus = findVerifiedPost(posts).map(p -> p.getStatus().name()).orElse(null);

        return new TaskView(
                o.getId(), o.getCampaignId(), o.getKocId(), o.getBusinessId(), o.getDeadline(),
                status, o.getRequiredPosts(), o.getVerifiedPostCount(),
                draftStatus, postStatus);
    }

    /**
     * Thứ tự ưu tiên (phê duyệt nhóm 03/11, sửa lỗi #1):
     * 1. DONE — có post VERIFIED (kể cả obligation BREACHED)
     * 2. SUBMITTED — có draft SUBMITTED, chưa DONE
     * 3. OVERDUE — obligation BREACHED, chưa DONE, chưa SUBMITTED
     * 4. IN_PROGRESS — có draft (bất kỳ status, kể cả REVISION_REQUESTED/APPROVED)
     * 5. PENDING — chưa có draft nào
     */
    static TaskStatus computeStatus(PublishingObligation o,
                                    List<ContentDraft> drafts,
                                    List<PublishedPost> posts) {
        // 1. DONE
        if (hasVerifiedPost(posts)) {
            return TaskStatus.DONE;
        }
        // 2. SUBMITTED
        if (hasSubmittedDraft(drafts)) {
            return TaskStatus.SUBMITTED;
        }
        // 3. OVERDUE
        if (o.getStatus() == ObligationStatus.BREACHED) {
            return TaskStatus.OVERDUE;
        }
        // 4. IN_PROGRESS
        if (!drafts.isEmpty()) {
            return TaskStatus.IN_PROGRESS;
        }
        // 5. PENDING
        return TaskStatus.PENDING;
    }

    static boolean hasVerifiedPost(List<PublishedPost> posts) {
        return posts.stream().anyMatch(p -> p.getStatus() == PostStatus.VERIFIED);
    }

    static boolean hasSubmittedDraft(List<ContentDraft> drafts) {
        return drafts.stream().anyMatch(d -> d.getStatus() == DraftStatus.SUBMITTED);
    }

    static java.util.Optional<ContentDraft> findLatestDraft(List<ContentDraft> drafts) {
        return drafts.stream()
                .max(Comparator.comparingInt(ContentDraft::getVersion));
    }

    static java.util.Optional<PublishedPost> findVerifiedPost(List<PublishedPost> posts) {
        return posts.stream()
                .filter(p -> p.getStatus() == PostStatus.VERIFIED)
                .findFirst();
    }
}