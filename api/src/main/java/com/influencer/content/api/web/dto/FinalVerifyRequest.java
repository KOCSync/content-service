package com.influencer.content.api.web.dto;

import java.math.BigDecimal;

/**
 * BIZ-5 — final-verify sau chiến dịch.
 * keyword = một phần tên sản phẩm KOC phải mention (bỏ trống = chỉ check bài còn tồn tại).
 * minEngagementRate = ngưỡng (%) (like+comment+share)/view — null = bỏ qua check hiệu suất.
 */
public record FinalVerifyRequest(String keyword, BigDecimal minEngagementRate) {
}
