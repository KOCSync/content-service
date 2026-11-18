package com.influencer.content.core.domain.model;

/**
 * ERD enum {@code draft_status}: submitted → revision_requested → approved.
 * (Lưu uppercase theo convention code — ERD ghi lowercase.)
 */
public enum DraftStatus {
    SUBMITTED,
    REVISION_REQUESTED,
    APPROVED
}
