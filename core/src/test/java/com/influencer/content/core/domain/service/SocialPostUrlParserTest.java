package com.influencer.content.core.domain.service;

import com.influencer.content.core.domain.exception.BadRequestException;
import com.influencer.content.core.domain.exception.OwnershipVerificationException;
import com.influencer.content.core.domain.model.PlatformType;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class SocialPostUrlParserTest {
    @Test
    void canonicalizesVideoAndDropsQueryAndFragment() {
        var parsed = SocialPostUrlParser.parse(PlatformType.TIKTOK,
                "https://tiktok.com/@creator/video/7123456789012345678?lang=en#comments");
        assertThat(parsed.externalPostId()).isEqualTo("7123456789012345678");
        assertThat(parsed.canonicalUrl())
                .isEqualTo("https://www.tiktok.com/@creator/video/7123456789012345678");
    }

    @Test
    void acceptsPhotoUrl() {
        assertThat(SocialPostUrlParser.parse(PlatformType.TIKTOK,
                "https://www.tiktok.com/@creator.name/photo/123").canonicalUrl())
                .endsWith("/@creator.name/photo/123");
    }

    @Test
    void rejectsShortHostSubdomainAndWrongPath() {
        assertThatThrownBy(() -> SocialPostUrlParser.parse(PlatformType.TIKTOK,
                "https://vt.tiktok.com/abc")).isInstanceOf(BadRequestException.class);
        assertThatThrownBy(() -> SocialPostUrlParser.parse(PlatformType.TIKTOK,
                "https://evil.tiktok.com/@creator/video/123")).isInstanceOf(BadRequestException.class);
        assertThatThrownBy(() -> SocialPostUrlParser.parse(PlatformType.TIKTOK,
                "https://www.tiktok.com/t/ZTRabc")).isInstanceOf(BadRequestException.class);
    }

    @Test
    void rejectsPlatformMismatchAsUnsupported() {
        assertThatThrownBy(() -> SocialPostUrlParser.parse(PlatformType.FACEBOOK,
                "https://www.facebook.com/posts/123"))
                .isInstanceOf(OwnershipVerificationException.class);
    }

    @Test
    void canonicalizesYouTubeShortsWatchAndShareLinksToTheSameVideo() {
        for (String url : java.util.List.of(
                "https://www.youtube.com/shorts/Abc_def-123?si=fixture#comments",
                "https://www.youtube.com/watch?feature=share&v=Abc_def-123&t=10",
                "https://m.youtube.com/watch?v=Abc_def-123",
                "https://youtu.be/Abc_def-123?si=fixture",
                "https://youtube.com/embed/Abc_def-123",
                "https://youtube.com/live/Abc_def-123")) {
            var parsed = SocialPostUrlParser.parse(PlatformType.YOUTUBE, url);
            assertThat(parsed.externalPostId()).isEqualTo("Abc_def-123");
            assertThat(parsed.canonicalUrl()).isEqualTo("https://www.youtube.com/watch?v=Abc_def-123");
        }
    }

    @Test
    void rejectsSpoofedHostsCredentialsPortsMalformedAndAmbiguousYouTubeIds() {
        for (String url : java.util.List.of(
                "http://www.youtube.com/watch?v=Abc_def-123", "https://youtube.com.evil.test/watch?v=Abc_def-123",
                "https://evil.youtube.com/watch?v=Abc_def-123", "https://youtube.com@evil.test/watch?v=Abc_def-123",
                "https://user@youtube.com/watch?v=Abc_def-123", "https://youtube.com:444/watch?v=Abc_def-123",
                "https://127.0.0.1/shorts/Abc_def-123", "https://youtube.com/watch?v=short",
                "https://youtube.com/watch?v=Abc_def-123&v=Abc_def-456", "https://youtube.com/watch?v=",
                "https://youtube.com/watch?v=Abc_def-123%2F", "https://youtube.com/shorts/Abc_def-123/extra")) {
            assertThatThrownBy(() -> SocialPostUrlParser.parse(PlatformType.YOUTUBE, url))
                    .as(url).isInstanceOf(BadRequestException.class);
        }
    }
}
