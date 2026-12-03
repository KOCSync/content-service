package com.influencer.content.core.domain.service;

import com.influencer.content.core.domain.exception.BadRequestException;
import com.influencer.content.core.domain.exception.OwnershipVerificationException;
import com.influencer.content.core.domain.model.PlatformType;
import com.influencer.content.core.domain.model.PermanentFailureReason;

import java.net.URI;
import java.net.URISyntaxException;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.util.Locale;
import java.util.Set;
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
        if (platform == PlatformType.YOUTUBE) return parseYouTube(rawUrl);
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

    private static ParsedPostUrl parseYouTube(String rawUrl) {
        final URI uri;
        try { uri = new URI(rawUrl.trim()); }
        catch (URISyntaxException e) { throw new BadRequestException("YouTube URL không hợp lệ"); }
        String host = uri.getHost() == null ? "" : uri.getHost().toLowerCase(Locale.ROOT);
        if (!"https".equalsIgnoreCase(uri.getScheme()) || uri.getUserInfo() != null || uri.getPort() != -1
                || !Set.of("youtube.com", "www.youtube.com", "m.youtube.com", "youtu.be").contains(host)) {
            throw new BadRequestException("Chỉ chấp nhận link HTTPS từ youtube.com hoặc youtu.be");
        }
        String path = uri.getRawPath();
        String id = null;
        if ("youtu.be".equals(host)) {
            Matcher match = Pattern.compile("^/([A-Za-z0-9_-]{11})/?$").matcher(path);
            if (match.matches()) id = match.group(1);
        } else if ("/watch".equals(path) || "/watch/".equals(path)) {
            if (uri.getRawQuery() != null) {
                for (String parameter : uri.getRawQuery().split("&")) {
                    String[] pair = parameter.split("=", 2);
                    try {
                        if ("v".equals(URLDecoder.decode(pair[0], StandardCharsets.UTF_8))) {
                            if (id != null || pair.length != 2) throw new BadRequestException("YouTube URL phải có đúng một video ID");
                            id = URLDecoder.decode(pair[1], StandardCharsets.UTF_8);
                        }
                    } catch (IllegalArgumentException e) { throw new BadRequestException("YouTube URL không hợp lệ"); }
                }
            }
        } else {
            Matcher match = Pattern.compile("^/(?:shorts|embed|live)/([A-Za-z0-9_-]{11})/?$").matcher(path);
            if (match.matches()) id = match.group(1);
        }
        if (id == null || !id.matches("[A-Za-z0-9_-]{11}")) {
            throw new BadRequestException("Link YouTube phải chứa video ID hợp lệ (watch, Shorts hoặc youtu.be)");
        }
        return new ParsedPostUrl("https://www.youtube.com/watch?v=" + id, id);
    }

    public record ParsedPostUrl(String canonicalUrl, String externalPostId) {
    }
}
