package com.influencer.content.api.web.dto;

/** Request cấp presigned PUT URL — filename tùy chọn (mặc định video.mp4). */
public record DraftVideoUploadUrlRequest(String filename) {
}
