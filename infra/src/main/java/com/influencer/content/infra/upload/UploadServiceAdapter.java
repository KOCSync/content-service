package com.influencer.content.infra.upload;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.influencer.content.core.application.port.out.FileUploadServicePort;
import com.influencer.content.core.domain.exception.OperationNotPermittedException;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatusCode;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientResponseException;

import java.util.UUID;

@Component
public class UploadServiceAdapter implements FileUploadServicePort {

    private final RestClient restClient;
    private final ObjectMapper objectMapper = new ObjectMapper();

    public UploadServiceAdapter(
            @Value("${app.upload.base-url}") String uploadBaseUrl,
            @Value("${app.upload.internal-secret}") String internalSecret) {
        this.restClient = RestClient.builder()
                .baseUrl(uploadBaseUrl)
                .defaultHeader("X-Internal-Secret", internalSecret)
                .defaultHeader("X-Caller", "content-service")
                .build();
    }

    @Override
    public UploadedFileInfo getAttachedFile(UUID fileId, UUID kocId, UUID campaignId) {
        try {
            String body = restClient.get()
                    .uri("/api/v1/internal/files/{fileId}", fileId)
                    .retrieve()
                    .body(String.class);
            UploadFileResponse file = parseFile(body);
            String url = fetchSignedUrl(fileId, 300);
            return toInfo(fileId, file, url);
        } catch (RestClientResponseException ex) {
            HttpStatusCode status = ex.getStatusCode();
            if (status.value() == 404) {
                throw new OperationNotPermittedException("File không tìm thấy trên upload-service");
            }
            throw new OperationNotPermittedException(
                    "Không tra được file từ upload-service (HTTP " + status.value() + ")");
        } catch (RuntimeException ex) {
            throw ex;
        } catch (Exception ex) {
            throw new OperationNotPermittedException("Không đọc được phản hồi từ upload-service");
        }
    }

    UploadFileResponse parseFile(String body) throws java.io.IOException {
        return objectMapper.readValue(body, UploadFileResponse.class);
    }

    /** bytes null (upload-service chưa đọc được dung lượng) → 0, DraftService báo lỗi riêng. */
    static UploadedFileInfo toInfo(UUID fileId, UploadFileResponse file, String url) {
        String filename = file.originalFilename() == null ? "file" : file.originalFilename();
        String contentType = file.contentType() == null ? "application/octet-stream" : file.contentType();
        long bytes = file.bytes() == null ? 0 : file.bytes();
        return new UploadedFileInfo(fileId, url, filename, contentType, bytes, file.purpose());
    }

    private String fetchSignedUrl(UUID fileId, long ttlSeconds) {
        try {
            String body = restClient.get()
                    .uri("/api/v1/internal/files/{fileId}/url?ttl={ttl}", fileId, ttlSeconds)
                    .retrieve()
                    .body(String.class);
            return objectMapper.readValue(body, UploadSignedUrlResponse.class).url();
        } catch (Exception ex) {
            throw new OperationNotPermittedException("Không lấy được signed URL từ upload-service");
        }
    }
}