package com.influencer.content.core.domain.service;

import com.influencer.content.core.domain.exception.BadRequestException;
import com.influencer.content.core.domain.exception.OwnershipVerificationException;
import com.influencer.content.core.domain.model.PlatformType;
import com.influencer.content.core.domain.model.PermanentFailureReason;

import java.net.URI;
import java.net.URISyntaxException;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Pure URL parser: never opens the URL and never follows redirects. */
public final class SocialPostUrlParser {
    private static final Pattern TIKTOK_PATH =
            Pattern.compile("^/(@[A-Za-z0-9._-]+)/((?:video|photo))/(\\d+?)/?$");

    private SocialPostUrlParser() {
    }

    public static ParsedPostUrl parse(PlatformType platform, String rawUrl) {
        if (rawUrl == null || rawUrl.isBlank()) {
            throw new BadRequestException("postUrl không được để trống");
        }
        if (platform != PlatformType.TIKTOK) {
            throw new OwnershipVerificationException(PermanentFailureReason.UNSUPPORTED_PLATFORM,
                    "Ownership verification unsupported for " + platform);
        }
        final URI uri;
        try {
            uri = new URI(rawUrl.trim());
        } catch (URISyntaxException e) {
            throw new BadRequestException("TikTok URL không hợp lệ");
        }
        String host = uri.getHost();
        if (!"https".equalsIgnoreCase(uri.getScheme())
                || host == null
                || !(host.equalsIgnoreCase("tiktok.com")
                || host.equalsIgnoreCase("www.tiktok.com"))
                || uri.getUserInfo() != null
                || uri.getPort() != -1) {
            throw new BadRequestException("Chỉ chấp nhận URL https://tiktok.com hoặc https://www.tiktok.com");
        }
        Matcher matcher = TIKTOK_PATH.matcher(uri.getPath());
        if (!matcher.matches()) {
            throw new BadRequestException("TikTok URL phải có dạng /@username/video/{id} hoặc /@username/photo/{id}");
        }
        String canonical = "https://www.tiktok.com/" + matcher.group(1) + "/"
                + matcher.group(2) + "/" + matcher.group(3);
        return new ParsedPostUrl(canonical, matcher.group(3));
    }

    public record ParsedPostUrl(String canonicalUrl, String externalPostId) {
    }
}
