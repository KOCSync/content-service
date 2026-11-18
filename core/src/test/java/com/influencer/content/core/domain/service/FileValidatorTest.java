package com.influencer.content.core.domain.service;

import com.influencer.content.core.domain.exception.BadRequestException;
import org.junit.jupiter.api.Test;

import java.nio.charset.StandardCharsets;

import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * SEC-8 — chữ ký file: không tin extension client gửi.
 * MP4 hợp lệ bắt đầu box "ftyp" + major brand (isom/mp42/...).
 */
class FileValidatorTest {

    private byte[] mp4(String brand) {
        byte[] data = new byte[24];
        data[4] = 'f';
        data[5] = 't';
        data[6] = 'y';
        data[7] = 'p';
        byte[] brandBytes = String.format("%-4s", brand).getBytes(StandardCharsets.US_ASCII);
        System.arraycopy(brandBytes, 0, data, 8, 4);
        return data;
    }

    @Test
    void validateMp4_ftypIsom_pass() {
        assertThatCode(() -> FileValidator.validateMp4(mp4("isom"), "video.mp4"))
                .doesNotThrowAnyException();
    }

    @Test
    void validateMp4_ftypIpodBrand_pass() {
        assertThatCode(() -> FileValidator.validateMp4(mp4("mp42"), "clip.mp4"))
                .doesNotThrowAnyException();
    }

    @Test
    void validateMp4_exeDoiExtension_biChan() {
        // PE executable: "MZ" magic thay vì ftyp box.
        byte[] exe = new byte[64];
        exe[0] = 'M';
        exe[1] = 'Z';

        assertThatThrownBy(() -> FileValidator.validateMp4(exe, "malware.mp4"))
                .isInstanceOf(BadRequestException.class)
                .hasMessageContaining("ftyp");
    }

    @Test
    void validateMp4_brandBua_biChan() {
        assertThatThrownBy(() -> FileValidator.validateMp4(mp4("j"), "junk.mp4"))
                .isInstanceOf(BadRequestException.class)
                .hasMessageContaining("major brand");
    }

    @Test
    void validateMp4_fileQuaNho_biChan() {
        assertThatThrownBy(() -> FileValidator.validateMp4(new byte[11], "tiny.mp4"))
                .isInstanceOf(BadRequestException.class)
                .hasMessageContaining("quá nhỏ");
    }

    @Test
    void validateMp4_null_biChan() {
        assertThatThrownBy(() -> FileValidator.validateMp4(null, "empty.mp4"))
                .isInstanceOf(BadRequestException.class);
    }
}