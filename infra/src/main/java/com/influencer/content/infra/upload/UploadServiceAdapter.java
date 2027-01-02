package com.influencer.content.infra.upload;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.influencer.content.core.application.port.out.FileUploadServicePort;
import com.influencer.content.core.application.port.out.KocResolvePort;
import com.influencer.content.core.domain.exception.OperationNotPermittedException;
import com.influencer.content.core.domain.exception.VerificationTemporarilyUnavailableException;
import com.influencer.content.core.domain.model.ContentDraft;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.MediaType;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientResponseException;
import org.springframework.web.client.RestClientException;

import java.net.URI;
import java.net.URLDecoder;
import java.net.http.HttpClient;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;
import java.util.regex.Pattern;

@Component
public class UploadServiceAdapter implements FileUploadServicePort {

    private final RestClient restClient;
    private final ObjectMapper objectMapper = new ObjectMapper();
    private final KocResolvePort kocResolve;
    private static final long PREVIEW_TTL_SEC = 300;
    private static final long AI_REVIEW_TTL_SEC = 3600;   // = UPLOAD_MAX_URL_TTL mặc định của upload-service
    private static final Pattern DRAFT_PUBLIC_ID = Pattern.compile(
            "(?:[a-zA-Z0-9_-]+/)+(?:drafts|task-submissions)/([a-fA-F0-9-]{36})");

    public UploadServiceAdapter(
            @Value("${app.upload.base-url}") String uploadBaseUrl,
            @Value("${app.upload.internal-secret}") String internalSecret,
            KocResolvePort kocResolve) {
        this.kocResolve = kocResolve;
        var requestFactory = new JdkClientHttpRequestFactory(HttpClient.newBuilder()
                .connectTimeout(Duration.ofSeconds(2)).build());
        requestFactory.setReadTimeout(Duration.ofSeconds(5));
        this.restClient = RestClient.builder()
                .baseUrl(uploadBaseUrl)
                .requestFactory(requestFactory)
                .defaultHeader("X-Internal-Secret", internalSecret)
                .defaultHeader("X-Caller", "content-service")
                .build();
    }

    @Override
    public UploadedFileInfo getAttachedFile(UUID fileId, UUID kocId, UUID campaignId, UUID taskId) {
        return readFile(fileId, kocId, campaignId, taskId, null, PREVIEW_TTL_SEC);
    }

    @Override
    public void retainDraftFile(UUID fileId, ContentDraft draft) {
        readFile(fileId, draft.getKocId(), draft.getCampaignId(), draft.getTaskId(), draft.getId(), 0);
    }

    @Override
    public UploadedFileInfo previewDraftFile(UUID fileId, ContentDraft draft) {
        return readFile(fileId, draft.getKocId(), draft.getCampaignId(), draft.getTaskId(), draft.getId(),
                PREVIEW_TTL_SEC);
    }

    /** koc-scoring tải file sau khi xếp hàng (và có thể thử lại sau 1 / 5 phút) → link sống tối đa (1 giờ). */
    @Override
    public UploadedFileInfo aiReviewDraftFile(UUID fileId, ContentDraft draft) {
        return readFile(fileId, draft.getKocId(), draft.getCampaignId(), draft.getTaskId(), draft.getId(),
                AI_REVIEW_TTL_SEC);
    }

    /** signTtlSec = 0: chỉ kiểm / gắn file, không xin link. */
    private UploadedFileInfo readFile(UUID fileId, UUID kocId, UUID campaignId, UUID taskId, UUID draftId,
                                      long signTtlSec) {
        boolean sign = signTtlSec > 0;
        try {
            String body = restClient.get()
                    .uri("/api/v1/internal/files/{fileId}", fileId)
                    .retrieve()
                    .body(String.class);
            UploadFileResponse file = parseFile(body);
            if (!fileId.equals(file.fileId()) || file.ownerUserId() == null
                    || !campaignId.equals(file.campaignId()) || !Objects.equals(taskId, file.taskId())
                    || !("CONTENT_DRAFT".equals(file.purpose()) || "TASK_SUBMISSION".equals(file.purpose()))
                    || !("READY".equals(file.status()) || "ATTACHED".equals(file.status()))
                    || !kocId.equals(kocResolve.resolveKocId(file.ownerUserId()))) {
                throw new OperationNotPermittedException("Không tìm thấy tệp phù hợp với bản nháp");
            }
            if (draftId != null && "READY".equals(file.status())) {
                restClient.post()
                        .uri("/api/v1/internal/files/{fileId}/attach", fileId)
                        .contentType(MediaType.APPLICATION_JSON)
                        .body(new AttachDraft(file.ownerUserId(), file.purpose(), "CONTENT_DRAFT",
                                draftId, campaignId, taskId))
                        .retrieve()
                        .toBodilessEntity();
            }
            String url = sign ? fetchSignedUrl(fileId, signTtlSec) : null;
            if (sign && (url == null || !url.startsWith("https://"))) {
                throw new VerificationTemporarilyUnavailableException("Không nhận được link tệp hợp lệ", null);
            }
            return toInfo(fileId, file, url);
        } catch (RestClientResponseException ex) {
            int status = ex.getStatusCode().value();
            if (status == 404 || status == 409 || status == 410 || status == 422) {
                throw new OperationNotPermittedException("File không tìm thấy trên upload-service");
            }
            throw new VerificationTemporarilyUnavailableException("Chưa tải được tệp bản nháp", ex);
        } catch (RestClientException | java.io.IOException ex) {
            throw new VerificationTemporarilyUnavailableException("Chưa tải được tệp bản nháp", ex);
        }
    }

    /** DELETE /api/v1/internal/files/{fileId}: upload-service chuyển DELETED + Cloudinary destroy (idempotent). */
    @Override
    public void deleteDraftFile(UUID fileId) {
        try {
            restClient.delete()
                    .uri("/api/v1/internal/files/{fileId}", fileId)
                    .retrieve()
                    .toBodilessEntity();
        } catch (RestClientResponseException ex) {
            if (ex.getStatusCode().value() == 404 && "UPL_001".equals(errorCode(ex))) {
                return;   // upload-service xác nhận không có tệp này: coi như đã xoá
            }
            // 404 khác (thiếu secret nội bộ, sai base-url / ingress) không chứng minh tệp đã mất → thử lại sau
            throw new VerificationTemporarilyUnavailableException(
                    "upload-service lỗi khi xoá tệp (HTTP " + ex.getStatusCode().value() + ")", ex);
        } catch (RestClientException ex) {
            throw new VerificationTemporarilyUnavailableException("Không kết nối được upload-service để xoá tệp", ex);
        }
    }

    private String errorCode(RestClientResponseException ex) {
        try {
            var node = objectMapper.readTree(ex.getResponseBodyAsString());
            return node == null ? null : node.path("code").asText(null);
        } catch (java.io.IOException | RuntimeException unreadable) {
            return null;
        }
    }

    private record AttachDraft(UUID ownerUserId, String purpose, String entityType, UUID entityId,
                               UUID campaignId, UUID taskId) {
    }

    @Override
    public Optional<UUID> legacyFileId(String mediaUrl) {
        if (mediaUrl == null) {
            return Optional.empty();
        }
        try {
            URI uri = URI.create(mediaUrl);
            if (!"https".equals(uri.getScheme()) || !"api.cloudinary.com".equalsIgnoreCase(uri.getHost())
                    || uri.getUserInfo() != null || (uri.getPort() != -1 && uri.getPort() != 443)
                    || !uri.getPath().matches("/v1_1/[a-zA-Z0-9_-]+/(?:image|video)/download")
                    || uri.getRawQuery() == null) {
                return Optional.empty();
            }
            UUID fileId = null;
            for (String pair : uri.getRawQuery().split("&")) {
                if (pair.startsWith("public_id=")) {
                    var matcher = DRAFT_PUBLIC_ID.matcher(URLDecoder.decode(
                            pair.substring("public_id=".length()), StandardCharsets.UTF_8));
                    if (fileId != null || !matcher.matches()) {
                        return Optional.empty();
                    }
                    fileId = UUID.fromString(matcher.group(1));
                }
            }
            return Optional.ofNullable(fileId);
        } catch (IllegalArgumentException malformed) {
            return Optional.empty();
        }
    }

    UploadFileResponse parseFile(String body) throws java.io.IOException {
        return objectMapper.readValue(body, UploadFileResponse.class);
    }

    /** bytes null (upload-service chưa đọc được dung lượng) → 0, DraftService báo lỗi riêng. */
    static UploadedFileInfo toInfo(UUID fileId, UploadFileResponse file, String url) {
        String filename = file.originalFilename() == null ? "file" : file.originalFilename();
        String contentType = file.contentType() == null ? "application/octet-stream" : file.contentType();
        if (file.format() != null) {
            contentType = switch (file.format()) {
                case "jpg", "jpeg" -> "image/jpeg";
                case "png" -> "image/png";
                case "mp4" -> "video/mp4";
                default -> contentType;
            };
        }
        long bytes = file.bytes() == null ? 0 : file.bytes();
        return new UploadedFileInfo(fileId, url, filename, contentType, bytes, file.purpose());
    }

    private String fetchSignedUrl(UUID fileId, long ttlSeconds) throws java.io.IOException {
        String body = restClient.get()
                .uri("/api/v1/internal/files/{fileId}/url?ttl={ttl}", fileId, ttlSeconds)
                .retrieve()
                .body(String.class);
        return objectMapper.readValue(body, UploadSignedUrlResponse.class).url();
    }
}
