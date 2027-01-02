package com.influencer.content.core.domain.exception;

/** Campaign đã dừng (CANCELLED) hoặc kết thúc (COMPLETED): không nhận thao tác ghi nội dung. HTTP 422. */
public class CampaignClosedException extends RuntimeException {
    public CampaignClosedException(String message) {
        super(message);
    }
}
