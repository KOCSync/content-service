package com.influencer.content.core.domain.exception;

/** Không có quyền thao tác (khác tenant / sai vai trò) — 403. */
public class OperationNotPermittedException extends DomainException {

    public OperationNotPermittedException(String message) {
        super(message);
    }
}
