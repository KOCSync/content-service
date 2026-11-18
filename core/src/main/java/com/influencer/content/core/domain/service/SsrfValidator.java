package com.influencer.content.core.domain.service;

import com.influencer.content.core.domain.exception.BadRequestException;

import java.net.URI;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * Chống SSRF (A6) cho postUrl — BR-4.2/5.1 buộc hệ thống tự truy cập URL do KOC
 * cung cấp nên URL phải được validate trước khi lưu/crawl:
 *
 * <p>1. Chỉ cho phép https (chặn http/ftp/file — tránh MITF + scheme injection).
 * 2. Chặn host IP nội bộ: loopback (127/8, ::1), private (10/8, 172.16/12, 192.168/16),
 *    link-local (169.254/16 — gồm AWS/GCP metadata service), 0.0.0.0, unspecified.
 * 3. Chặn tên host nội bộ (localhost, metadata.google.internal, *.local, *.internal).
 * 4. Domain allowlist — post chỉ được trỏ tới MXH phổ biến (OWASP API7).</p>
 */
public final class SsrfValidator {

    private static final Set<String> BLOCKED_HOSTS = Set.of(
            "localhost", "metadata.google.internal", "metadata", "0.0.0.0", "[::1]");

    private static final List<String> ALLOWED_DOMAINS = List.of(
            "tiktok.com", "facebook.com", "youtube.com", "instagram.com");

    private SsrfValidator() {
    }

    /** Ném BadRequestException nếu URL không an toàn — gọi trước khi lưu postUrl. */
    public static void validate(String url) {
        if (url == null || url.isBlank()) {
            throw new BadRequestException("postUrl không được để trống");
        }
        String trimmed = url.trim();

        URI uri;
        try {
            uri = URI.create(trimmed);
        } catch (IllegalArgumentException e) {
            throw new BadRequestException("postUrl không phải URL hợp lệ");
        }

        String scheme = uri.getScheme() == null ? "" : uri.getScheme().toLowerCase(Locale.ROOT);
        if (!"https".equals(scheme)) {
            throw new BadRequestException("postUrl phải dùng https (scheme: " + scheme + ")");
        }

        String host = uri.getHost();
        if (host == null || host.isBlank()) {
            throw new BadRequestException("postUrl thiếu host");
        }
        String normalized = host.toLowerCase(Locale.ROOT);

        if (BLOCKED_HOSTS.contains(normalized) || BLOCKED_HOSTS.contains("[" + normalized + "]")) {
            throw new BadRequestException("postUrl trỏ tới host nội bộ — không được phép (SSRF)");
        }

        if (isInternalHost(normalized)) {
            throw new BadRequestException("postUrl trỏ tới mạng nội bộ/metadata — không được phép (SSRF)");
        }

        if (!isAllowedDomain(normalized)) {
            throw new BadRequestException(
                    "postUrl phải thuộc MXH được hỗ trợ (tiktok.com, facebook.com, youtube.com, instagram.com)");
        }
    }

    /** Host dạng IP nội bộ (IPv4 dotted) hoặc tên host nội bộ (.local/.internal). */
    private static boolean isInternalHost(String host) {
        if (host.endsWith(".local") || host.endsWith(".internal")) {
            return true;
        }
        String[] parts = host.split("\\.");
        if (parts.length != 4) {
            return false;
        }
        try {
            int b1 = Integer.parseInt(parts[0]);
            int b2 = Integer.parseInt(parts[1]);
            return b1 == 0                                      // 0.0.0.0/8
                    || b1 == 10                                 // 10.0.0.0/8 private
                    || (b1 == 127)                              // loopback
                    || (b1 == 169 && b2 == 254)                 // link-local + cloud metadata
                    || (b1 == 172 && b2 >= 16 && b2 <= 31)      // 172.16.0.0/12 private
                    || (b1 == 192 && b2 == 168);                // 192.168.0.0/16 private
        } catch (NumberFormatException e) {
            return false;
        }
    }

    /** Host phải khớp exact hoặc subdomain của domain allowlist (không match chuỗi con bừa). */
    private static boolean isAllowedDomain(String host) {
        return ALLOWED_DOMAINS.stream()
                .anyMatch(d -> host.equals(d) || host.endsWith("." + d));
    }
}
