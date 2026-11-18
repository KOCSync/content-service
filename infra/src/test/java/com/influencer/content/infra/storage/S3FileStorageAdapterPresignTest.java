package com.influencer.content.infra.storage;

import org.junit.jupiter.api.Test;

import java.net.URI;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.time.Duration;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * SEC-8 / presigned PUT — kiểm chữ ký offline (S3Presigner ký offline, không cần
 * server thật): URL phải chứa Content-Type trong SignedHeaders (client PUT sai
 * MIME bị MinIO từ chối 403 SignatureDoesNotMatch) + TTL đúng 900 giây.
 */
class S3FileStorageAdapterPresignTest {

    private S3FileStorageAdapter adapter() {
        return new S3FileStorageAdapter(
                "http://localhost:9000", "us-east-1",
                "minioadmin", "minioadmin", "draft-videos");
    }

    @Test
    void presignPutUrl_contentTypeNamTrongChuKy() {
        S3FileStorageAdapter adapter = adapter();

        String url = adapter.presignPutUrl(
                "df1/tok12345-review.mp4", Duration.ofMinutes(15), "video/mp4");

        assertThat(url).startsWith("http://localhost:9000/draft-videos/df1/tok12345-review.mp4");
        assertThat(url).contains("X-Amz-Algorithm=AWS4-HMAC-SHA256");
        // Content-Type bị ký — header buộc chặt khi client PUT
        assertThat(URLDecoder.decode(url, StandardCharsets.UTF_8))
                .contains("X-Amz-SignedHeaders=content-type;host");
        // TTL 15 phút
        assertThat(url).contains("X-Amz-Expires=900");
        assertThat(url).contains("X-Amz-Signature=");
    }

    @Test
    void presignPutUrl_moiKey_moiChuKy() {
        S3FileStorageAdapter adapter = adapter();

        String a = adapter.presignPutUrl("df1/a.mp4", Duration.ofMinutes(15), "video/mp4");
        String b = adapter.presignPutUrl("df1/b.mp4", Duration.ofMinutes(15), "video/mp4");

        assertThat(a).isNotBlank().isNotEqualTo(b);
        assertThat(URI.create(a).getPath()).contains("/df1/a.mp4");
        assertThat(URI.create(b).getPath()).contains("/df1/b.mp4");
    }
}
