package com.influencer.content.core.domain.exception;

/** Recoverable account action; never treat missing OAuth permissions as a service outage. */
public class SocialAccountActionRequiredException extends BadRequestException {
    public SocialAccountActionRequiredException(String platform, String reason) {
        super("PERMISSION_REQUIRED".equals(reason)
                ? "Vui lòng xác thực lại " + platform + " và cấp quyền đọc video của kênh trước khi xác nhận bài đăng."
                : "Phiên xác thực " + platform + " không còn hợp lệ. Vui lòng xác thực lại tài khoản rồi xác nhận bài đăng.");
    }
}
