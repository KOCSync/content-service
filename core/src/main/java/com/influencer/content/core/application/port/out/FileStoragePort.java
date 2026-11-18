package com.influencer.content.core.application.port.out;

import java.io.InputStream;
import java.time.Duration;

/**
 * Outbound port cho file storage (draft video trên MinIO).
 * Giống pattern FileStoragePort ở business-service nhưng tách riêng.
 */
public interface FileStoragePort {

    String save(String relativePath, InputStream data, long contentLength);

    String getSignedUrl(String relativePath, Duration ttl);

    void delete(String relativePath);

    InputStream open(String relativePath);

    /**
     * Presigned PUT URL cho client upload TRỰC TIẾP lên storage (không đi qua
     * service). URL buộc Content-Type chỉ định — client PUT sai MIME sẽ bị S3
     * từ chối 403 (SignatureDoesNotMatch). Null nếu provider không hỗ trợ
     * (ví dụ local disk).
     */
    String presignPutUrl(String relativePath, Duration ttl, String contentType);

    /** HEAD object — null nếu không tồn tại. Dùng kiểm tra size + MIME khi complete. */
    StoredObjectInfo head(String relativePath);

    /** Kết quả HEAD object. */
    record StoredObjectInfo(long contentLength, String contentType) {
    }
}