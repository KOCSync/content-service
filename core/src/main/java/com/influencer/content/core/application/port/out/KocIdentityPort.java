package com.influencer.content.core.application.port.out;

import java.util.UUID;

/**
 * Outbound port: tra mã (code) + họ tên KOC theo kocProfileId, dùng cho bảng
 * "Bài đã đăng" của Business (hiển thị ai đăng bài). Gọi koc-service internal
 * endpoint; lỗi mạng → trả null (không chặn hiển thị bảng).
 */
public interface KocIdentityPort {

    /** @return định danh KOC, hoặc {@code null} nếu không tra được. */
    KocIdentity resolve(UUID kocId);

    record KocIdentity(String code, String fullName) {
    }
}
