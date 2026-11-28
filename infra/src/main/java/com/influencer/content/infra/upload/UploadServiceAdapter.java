package com.influencer.content.infra.upload;

import com.fasterxml.jackson.databind.JsonNode;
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
            JsonNode root = objectMapper.readTree(body);
            String ownerUserId = root.path("ownerUserId").asText(null);
            String purpose = root.path("purpose").asText(null);

            String entityType = root.path("entityType").asText(null);
            String entityId = root.path("entityId").asText(null);

            String filename = root.path("filename").asText("file");
            String contentType = root.path("contentType").asText("application/octet-stream");
            long size = root.path("size").asLong(0);
            String purpose = root.path("purpose").asText(null);

            String url = fetchSignedUrl(fileId, 300);

            return new UploadedFileInfo(fileId, url, filename, contentType, size, purpose);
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

    private String fetchSignedUrl(UUID fileId, long ttlSeconds) {
        try {
            String body = restClient.get()
                    .uri("/api/v1/internal/files/{fileId}/url?ttl={ttl}", fileId, ttlSeconds)
                    .retrieve()
                    .body(String.class);
            return objectMapper.readTree(body).path("url").asText(null);
        } catch (Exception ex) {
            throw new OperationNotPermittedException("Không lấy được signed URL từ upload-service");
        }
    }
}