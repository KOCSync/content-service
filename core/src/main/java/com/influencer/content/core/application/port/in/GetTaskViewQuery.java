package com.influencer.content.core.application.port.in;

import com.influencer.content.core.domain.model.TaskView;

import java.util.List;
import java.util.UUID;

/**
 * F15 — query task view (computed from obligation + draft + post).
 * Phase 1: KOC GET /mine (campaignId optional). Phase 2: Business GET /tasks?campaignId=
 */
public interface GetTaskViewQuery {

    /**
     * Phân trang in-memory (số lượng obligation/KOC nhỏ). Trả về slice và tổng số.
     */
    TaskPage listForKoc(UUID kocId, UUID campaignId, int page, int size);

    record TaskPage(List<TaskView> items, int page, int size, long total) {
    }
}