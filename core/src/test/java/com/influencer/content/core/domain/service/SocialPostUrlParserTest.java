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
        assertThatThrownBy(() -> SocialPostUrlParser.parse(PlatformType.YOUTUBE,
                "https://www.youtube.com/watch?v=abc"))
                .isInstanceOf(OwnershipVerificationException.class);
    }
}
