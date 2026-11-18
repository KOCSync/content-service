package com.influencer.content.api.web;

import com.influencer.content.core.application.port.in.GetTaskViewQuery.TaskPage;
import com.influencer.content.core.domain.model.TaskView;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

public record TaskResponse(
        List<TaskItem> tasks,
        int page,
        int size,
        long total) {

    record TaskItem(UUID taskId, UUID campaignId, UUID kocId, Instant deadline,
                    String status, int requiredPosts, int verifiedPosts,
                    String draftStatus, String postStatus) {
    }

    static TaskResponse from(TaskPage page) {
        List<TaskItem> items = page.items().stream()
                .map(view -> new TaskItem(view.taskId(), view.campaignId(), view.kocId(), view.deadline(),
                        view.status().name(), view.requiredPosts(), view.verifiedPosts(),
                        view.draftStatus(), view.postStatus()))
                .toList();
        return new TaskResponse(items, page.page(), page.size(), page.total());
    }
}