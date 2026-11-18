package com.influencer.content.core.domain.service;

import com.influencer.content.core.domain.exception.BadRequestException;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** A6 — chống SSRF cho postUrl: https bắt buộc, chặn IP nội bộ/metadata, domain allowlist. */
class SsrfValidatorTest {

    @Test
    void allowTikTokUrl() {
        assertThatCode(() -> SsrfValidator.validate("https://www.tiktok.com/@user/video/123456"))
                .doesNotThrowAnyException();
    }

    @Test
    void allowSubdomainOfAllowedDomain() {
        assertThatCode(() -> SsrfValidator.validate("https://m.youtube.com/watch?v=abc"))
                .doesNotThrowAnyException();
    }

    @Test
    void blockHttpScheme() {
        assertThatThrownBy(() -> SsrfValidator.validate("http://www.tiktok.com/x"))
                .isInstanceOf(BadRequestException.class);
    }

    @Test
    void blockLoopbackIp() {
        assertThatThrownBy(() -> SsrfValidator.validate("https://127.0.0.1/admin"))
                .isInstanceOf(BadRequestException.class);
    }

    @Test
    void blockLoopbackHostname() {
        assertThatThrownBy(() -> SsrfValidator.validate("https://localhost:8080/actuator/env"))
                .isInstanceOf(BadRequestException.class);
    }

    @Test
    void blockCloudMetadataService() {
        assertThatThrownBy(() -> SsrfValidator.validate("https://169.254.169.254/latest/meta-data/"))
                .isInstanceOf(BadRequestException.class);
    }

    @Test
    void blockPrivateNetworkRanges() {
        assertThatThrownBy(() -> SsrfValidator.validate("https://10.0.0.5/secret"))
                .isInstanceOf(BadRequestException.class);
        assertThatThrownBy(() -> SsrfValidator.validate("https://172.16.1.1/secret"))
                .isInstanceOf(BadRequestException.class);
        assertThatThrownBy(() -> SsrfValidator.validate("https://192.168.1.1/router"))
                .isInstanceOf(BadRequestException.class);
    }

    @Test
    void blockGoogleMetadataHostname() {
        assertThatThrownBy(() -> SsrfValidator.validate("https://metadata.google.internal/computeMetadata/"))
                .isInstanceOf(BadRequestException.class);
    }

    @Test
    void blockDomainNotInAllowlist() {
        assertThatThrownBy(() -> SsrfValidator.validate("https://evil.com/tiktok"))
                .isInstanceOf(BadRequestException.class);
    }

    @Test
    void blockSubstringDomainSpoof() {
        // host = notiktok.com — KHONG phai subdomain cua tiktok.com
        assertThatThrownBy(() -> SsrfValidator.validate("https://notiktok.com/x"))
                .isInstanceOf(BadRequestException.class);
    }

    @Test
    void blockBlankAndNull() {
        assertThatThrownBy(() -> SsrfValidator.validate(null))
                .isInstanceOf(BadRequestException.class);
        assertThatThrownBy(() -> SsrfValidator.validate("  "))
                .isInstanceOf(BadRequestException.class);
    }

    @Test
    void blockFtpScheme() {
        assertThatThrownBy(() -> SsrfValidator.validate("ftp://tiktok.com/x"))
                .isInstanceOf(BadRequestException.class);
    }
}
