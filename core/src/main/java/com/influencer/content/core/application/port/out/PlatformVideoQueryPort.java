package com.influencer.content.core.application.port.out;

import com.influencer.content.core.domain.model.PlatformType;

import java.util.List;
import java.util.UUID;

/**
 * BIZ-5 (multi-platform) — tra cứu bài MXH qua koc-service (OAuth token đã linked):
 * xác minh bài còn tồn tại (bị xóa → exists=false) + tiêu đề/mô tả/hashtag
 * để check mention sản phẩm. Mỗi platform một adapter (TikTok ban đầu,
 * Facebook + Instagram qua Meta Graph).
 *
 * <p>{@code available=false} = KOC chưa link platform OAuth / chưa có token
 * (không verify được — final-verify đánh FAIL, không skip).</p>
 */
public interface PlatformVideoQueryPort {

    /**
     * @param viewCount/likeCount/commentCount/shareCount hiệu suất bài MXH —
     *        null khi platform không trả (Facebook/Instagram hiện tại)
     */
    record VideoInfo(boolean available, boolean exists, String title,
                     String description, List<String> hashtags,
                     Integer viewCount, Integer likeCount,
                     Integer commentCount, Integer shareCount) {
    }

    /** Platform adapter phục vụ — dùng để registry Map&lt;PlatformType, port&gt;. */
    PlatformType platform();

    VideoInfo fetchVideoInfo(UUID kocId, String videoId);
}
