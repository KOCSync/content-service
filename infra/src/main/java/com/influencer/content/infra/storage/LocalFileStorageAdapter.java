package com.influencer.content.infra.storage;

import com.influencer.content.core.application.port.out.FileStoragePort;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

import java.io.FileNotFoundException;
import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.time.Duration;
import java.time.Instant;

/**
 * Lưu draft video trên local disk — fallback khi không có MinIO.
 * Bật bằng STORAGE_TYPE=local + STORAGE_BASE_PATH (mặc định /data/content-videos).
 */
@Component
@ConditionalOnProperty(name = "app.storage.type", havingValue = "local")
public class LocalFileStorageAdapter implements FileStoragePort {

    private final Path basePath;

    public LocalFileStorageAdapter(@Value("${app.storage.base-path:/data/content-videos}") String basePath) {
        this.basePath = Path.of(basePath).toAbsolutePath().normalize();
    }

    @Override
    public String save(String relativePath, InputStream data, long contentLength) {
        try {
            Path target = resolveSafe(relativePath);
            Files.createDirectories(target.getParent());
            Files.copy(data, target, StandardCopyOption.REPLACE_EXISTING);
            return relativePath;
        } catch (IOException e) {
            throw new UncheckedIOException("Không lưu được file: " + relativePath, e);
        }
    }

    @Override
    public String getSignedUrl(String relativePath, Duration ttl) {
        return "file:///" + resolveSafe(relativePath).toString().replace('\\', '/');
    }

    @Override
    public void delete(String relativePath) {
        try {
            Files.deleteIfExists(resolveSafe(relativePath));
        } catch (IOException e) {
            throw new UncheckedIOException("Không xoá được file: " + relativePath, e);
        }
    }

    @Override
    public InputStream open(String relativePath) {
        try {
            Path path = resolveSafe(relativePath);
            if (!Files.exists(path)) {
                throw new FileNotFoundException("Không tìm thấy file: " + relativePath);
            }
            return Files.newInputStream(path);
        } catch (IOException e) {
            throw new UncheckedIOException("Không đọc được file: " + relativePath, e);
        }
    }

    /** Local disk không hỗ trợ presigned upload trực tiếp — use case sẽ từ chối rõ ràng. */
    @Override
    public String presignPutUrl(String relativePath, Duration ttl, String contentType) {
        return null;
    }

    /** HEAD tương đương: file tồn tại → size + MIME phát hiện bằng magic bytes. */
    @Override
    public StoredObjectInfo head(String relativePath) {
        Path path = resolveSafe(relativePath);
        if (!Files.exists(path)) {
            return null;
        }
        try {
            long size = Files.size(path);
            return new StoredObjectInfo(size, detectMime(path));
        } catch (IOException e) {
            throw new UncheckedIOException("Không đọc được file: " + relativePath, e);
        }
    }

    /** MIME bằng chữ ký ftyp (không tin extension) — fallback octet-stream. */
    private String detectMime(Path path) throws IOException {
        try (InputStream in = Files.newInputStream(path)) {
            byte[] header = new byte[12];
            int read = in.readNBytes(header, 0, header.length);
            if (read >= 12 && header[4] == 'f' && header[5] == 't'
                    && header[6] == 'y' && header[7] == 'p') {
                return "video/mp4";
            }
        }
        return "application/octet-stream";
    }

    private Path resolveSafe(String relativePath) {
        Path resolved = basePath.resolve(relativePath).normalize();
        if (!resolved.startsWith(basePath)) {
            throw new SecurityException("Path traversal bị chặn: " + relativePath);
        }
        return resolved;
    }
}