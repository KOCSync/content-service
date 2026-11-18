package com.influencer.content.core.domain.model;

/**
 * Trạng thái task view (F15) — computed từ obligation + draft + post.
 * Thứ tự ưu tiên (theo đúng SM2): DONE > SUBMITTED > OVERDUE > IN_PROGRESS > PENDING.
 * Task DONE kể cả obligation BREACHED; late submit → SUBMITTED dù OVERDUE.
 */
public enum TaskStatus {
    PENDING,
    IN_PROGRESS,
    SUBMITTED,
    DONE,
    OVERDUE
}