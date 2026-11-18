package com.influencer.content.core.domain.service;

import com.influencer.content.core.domain.exception.BadRequestException;

import java.nio.charset.StandardCharsets;
import java.util.Locale;
import java.util.Set;

/**
 * SEC-8 — validate file theo chữ ký (magic bytes), không tin tưởng
 * extension/contentType client gửi. MP4 bắt đầu bằng box "ftyp"
 * (bytes 4..7 = 0x66 0x74 0x79 0x70) + major brand hợp lệ (bytes 8..11).
 */
public final class FileValidator {

    /** Major brand hợp lệ của các MP4 phổ biến (isom/mp41/mp42/avc1/mjpg/dash/msdh…). */
    private static final Set<String> MP4_BRANDS = Set.of(
            "isom", "iso2", "iso5", "iso6", "mp41", "mp42", "avc1", "hvc1",
            "m4a ", "m4v ", "mj2s", "mjp2", "dash", "msdh", "msix", "mp71");

    private static final int MP4_HEADER_LENGTH = 12;

    private FileValidator() {
    }

    /** Validate video MP4 bằng chữ ký file — gọi trước khi lưu lên storage. */
    public static void validateMp4(byte[] data, String filename) {
        if (data == null || data.length < MP4_HEADER_LENGTH) {
            throw new BadRequestException("File quá nhỏ hoặc rỗng — không phải video MP4");
        }
        // Box size (bytes 0..3, bỏ qua) + type (bytes 4..7) phải là "ftyp".
        byte[] boxType = new byte[]{data[4], data[5], data[6], data[7]};
        if (boxType[0] != 'f' || boxType[1] != 't' || boxType[2] != 'y' || boxType[3] != 'p') {
            throw new BadRequestException(
                    "File không đúng chữ ký MP4 (thiếu ftyp box) — từ chối lưu");
        }
        String brand = new String(data, 8, 4, StandardCharsets.US_ASCII).toLowerCase(Locale.ROOT);
        if (!MP4_BRANDS.contains(brand)) {
            throw new BadRequestException(
                    "MP4 major brand không hợp lệ: " + brand);
        }
    }
}