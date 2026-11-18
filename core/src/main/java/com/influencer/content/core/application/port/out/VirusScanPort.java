package com.influencer.content.core.application.port.out;

import java.io.InputStream;

/**
 * SEC-8 — quét mã độc file upload trước khi lưu storage.
 * Adapter: ClamAV (mặc định tắt nếu chưa cấu hình).
 */
public interface VirusScanPort {

    ScanResult scan(byte[] data);

    /** Quét stream (dùng cho file lớn — không load toàn bộ vào RAM). */
    ScanResult scan(InputStream data);

    enum Status { CLEAN, INFECTED, ERROR }

    record ScanResult(Status status, String signature) {

        public static final ScanResult SKIPPED = new ScanResult(Status.ERROR, "scanner-disabled");
    }
}