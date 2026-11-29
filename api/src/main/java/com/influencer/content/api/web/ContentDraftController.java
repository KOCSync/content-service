package com.influencer.content.api.web;

import com.influencer.content.api.security.TokenRoles;
import com.influencer.content.api.web.dto.ContentDraftDetailResponse;
import com.influencer.content.api.web.dto.ContentDraftResponse;
import com.influencer.content.api.web.dto.DraftVideoCompleteRequest;
import com.influencer.content.api.web.dto.DraftVideoUploadUrlRequest;
import com.influencer.content.api.web.dto.DraftVideoUploadUrlResponse;
import com.influencer.content.api.web.dto.ReviewDraftRequest;
import com.influencer.content.api.web.dto.ResubmitDraftRequest;
import com.influencer.content.core.application.port.in.ManageDraftUseCase;
import com.influencer.content.core.application.port.out.FileStoragePort;
import com.influencer.content.core.domain.exception.BadRequestException;
import com.influencer.content.core.domain.model.ContentDraft;
import com.influencer.content.core.domain.model.DraftStatus;
import com.influencer.content.core.domain.model.FeedbackDecision;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import org.springframework.http.HttpStatus;
import org.springframework.http.CacheControl;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.time.Duration;
import java.util.List;
import java.util.UUID;

/**
 * Bản nháp nội dung: KOC nộp (gate BR-3.2 — đã xác nhận nhận hàng mẫu),
 * Business review (BR-3.3 — từ chối bắt buộc có comment).
 * Không có DELETE bản ghi draft (BR-3.4 — append version). Video draft có riêng
 * DELETE /{id}/video (KOC, chưa APPROVED) theo chính sách lưu trữ + GDPR.
 */
/** Request body cho submit draft qua upload-service (fileId thay vì multipart file). */
record DraftSubmitFromUploadRequest(@NotNull UUID campaignId, UUID taskId, @NotNull UUID fileId) {
}

@RestController
@RequestMapping("/api/v1/content-drafts")
public class ContentDraftController {

    private static final Duration SIGNED_URL_TTL = Duration.ofMinutes(15);

    private final ManageDraftUseCase useCase;
    private final FileStoragePort fileStorage;

    public ContentDraftController(ManageDraftUseCase useCase, FileStoragePort fileStorage) {
        this.useCase = useCase;
        this.fileStorage = fileStorage;
    }

    /** KOC nộp draft qua upload-service (Cloudinary) — fileId từ POST /upload/api/v1/uploads + complete. */
    @PostMapping("/from-upload")
    @PreAuthorize("hasRole('KOC')")
    @ResponseStatus(HttpStatus.CREATED)
    public ContentDraftResponse submitFromUpload(@Valid @RequestBody DraftSubmitFromUploadRequest request,
                                                  @AuthenticationPrincipal Jwt jwt) {
        return ContentDraftResponse.from(useCase.submitFromUpload(TokenRoles.userId(jwt),
                new ManageDraftUseCase.SubmitFromUploadCommand(
                        request.campaignId(), request.taskId(), request.fileId())));
    }

    /** KOC nộp draft — hệ thống tự resolve kocProfileId từ JWT. */
    @PostMapping
    @PreAuthorize("hasRole('KOC')")
    @ResponseStatus(HttpStatus.CREATED)
    public ContentDraftResponse submit(@RequestParam("campaignId") UUID campaignId,
                                       @RequestParam(value = "taskId", required = false) UUID taskId,
                                       @RequestParam("file") MultipartFile file,
                                       @AuthenticationPrincipal Jwt jwt) throws IOException {
        return ContentDraftResponse.from(useCase.submit(TokenRoles.userId(jwt),
                new ManageDraftUseCase.SubmitCommand(
                        campaignId, taskId,
                        file.getBytes(),
                        file.getOriginalFilename(),
                        file.getContentType())));
    }

    /** KOC gửi lại một draft bị yêu cầu sửa thành version mới có lineage. */
    @PostMapping("/{id}/resubmit")
    @PreAuthorize("hasRole('KOC')")
    @ResponseStatus(HttpStatus.CREATED)
    public ContentDraftResponse resubmit(@PathVariable UUID id,
                                         @Valid @RequestBody ResubmitDraftRequest request,
                                         @AuthenticationPrincipal Jwt jwt) {
        return ContentDraftResponse.from(useCase.resubmit(TokenRoles.userId(jwt), id,
                new ManageDraftUseCase.ResubmitCommand(request.mediaUrl())));
    }

    /** KOC upload video vào draft (multipart, ≤200MB, .mp4) — legacy, khuyến nghị presigned. */
    @PostMapping("/{draftId}/video")
    @PreAuthorize("hasRole('KOC')")
    @ResponseStatus(HttpStatus.OK)
    public ContentDraftResponse uploadVideo(@PathVariable UUID draftId,
                                            @RequestParam("file") MultipartFile file,
                                            @AuthenticationPrincipal Jwt jwt) throws IOException {
        String contentType = file.getContentType() != null ? file.getContentType() : "video/mp4";
        String originalFilename = file.getOriginalFilename() != null ? file.getOriginalFilename() : "video.mp4";
        ContentDraft draft = useCase.uploadVideo(TokenRoles.userId(jwt), draftId,
                originalFilename, contentType, file.getBytes());
        return ContentDraftResponse.from(draft, videoFileUrl(draft));
    }

    /**
     * KOC xin presigned PUT URL (TTL 15 phút, Content-Type video/mp4) — client
     * upload TRỰC TIẾP lên MinIO, không đi qua service (không giới hạn ngưỡng
     * multipart 5MB, không tốn RAM service).
     */
    @PostMapping("/{draftId}/video/upload-url")
    @PreAuthorize("hasRole('KOC')")
    @ResponseStatus(HttpStatus.OK)
    public DraftVideoUploadUrlResponse uploadVideoUrl(@PathVariable UUID draftId,
                                                      @RequestBody(required = false)
                                                      DraftVideoUploadUrlRequest request,
                                                      @AuthenticationPrincipal Jwt jwt) {
        String filename = request == null || request.filename() == null
                || request.filename().isBlank() ? "video.mp4" : request.filename();
        var token = useCase.presignVideoUploadUrl(TokenRoles.userId(jwt), draftId, filename);
        return DraftVideoUploadUrlResponse.from(token);
    }

    /**
     * KOC xác nhận đã PUT xong — service HEAD object (size ≤200MB + MIME),
     * magic bytes + ClamAV rồi mới ghi video_file_path; object sai → xoá.
     */
    @PostMapping("/{draftId}/video/complete")
    @PreAuthorize("hasRole('KOC')")
    @ResponseStatus(HttpStatus.OK)
    public ContentDraftResponse completeVideo(@PathVariable UUID draftId,
                                              @RequestBody(required = false)
                                              DraftVideoCompleteRequest request,
                                              @AuthenticationPrincipal Jwt jwt) {
        if (request == null || request.objectPath() == null || request.objectPath().isBlank()) {
            throw new BadRequestException("objectPath bắt buộc");
        }
        ContentDraft draft = useCase.completeVideoUpload(TokenRoles.userId(jwt), draftId,
                request.objectPath());
        return ContentDraftResponse.from(draft, videoFileUrl(draft));
    }

    /** KOC xoá video chủ động (chưa APPROVED) — GDPR right to erasure + upload lại. */
    @DeleteMapping("/{id}/video")
    @PreAuthorize("hasRole('KOC')")
    @ResponseStatus(HttpStatus.OK)
    public ContentDraftResponse deleteVideo(@PathVariable UUID id,
                                            @AuthenticationPrincipal Jwt jwt) {
        ContentDraft draft = useCase.deleteVideo(TokenRoles.userId(jwt), id);
        return ContentDraftResponse.from(draft, null);
    }

    @GetMapping
    @PreAuthorize("hasAnyRole('KOC', 'BUSINESS', 'ADMIN')")
    public List<ContentDraftResponse> list(@RequestParam(required = false) UUID campaignId,
                                           @RequestParam(required = false) DraftStatus status,
                                           @AuthenticationPrincipal Jwt jwt) {
        return useCase.list(CallerBusinessId.of(jwt), TokenRoles.userId(jwt), isKoc(jwt), campaignId)
                .stream()
                .filter(d -> status == null || d.getStatus() == status)
                .map(ContentDraftResponse::from)
                .toList();
    }

    /** KOC xem danh sách draft của họ, có thể lọc theo trạng thái. */
    @GetMapping("/mine")
    @PreAuthorize("hasRole('KOC')")
    public List<ContentDraftResponse> mine(@AuthenticationPrincipal Jwt jwt,
                                           @RequestParam(required = false) DraftStatus status) {
        List<ContentDraft> drafts = useCase.list(null, TokenRoles.userId(jwt), true, null);
        if (status != null) {
            drafts = drafts.stream().filter(d -> d.getStatus() == status).toList();
        }
        return drafts.stream().map(ContentDraftResponse::from).toList();
    }

    @GetMapping("/{id}")
    @PreAuthorize("hasAnyRole('KOC', 'BUSINESS', 'ADMIN')")
    public ResponseEntity<ContentDraftDetailResponse> getById(@PathVariable UUID id,
                                              @AuthenticationPrincipal Jwt jwt) {
        ContentDraft draft = useCase.getById(CallerBusinessId.of(jwt), TokenRoles.userId(jwt), isKoc(jwt), id);
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(toDetail(draft, useCase.preview(draft)));
    }

    /** Business review: APPROVED / REVISION_REQUESTED (BR-3.3). */
    @PutMapping("/{id}/review")
    @PreAuthorize("hasAnyRole('BUSINESS', 'ADMIN')")
    public ContentDraftDetailResponse review(@PathVariable UUID id,
                                             @Valid @RequestBody ReviewDraftRequest request,
                                             @AuthenticationPrincipal Jwt jwt) {
        useCase.review(CallerBusinessId.of(jwt), TokenRoles.userId(jwt), id,
                new ManageDraftUseCase.ReviewCommand(
                        FeedbackDecision.valueOf(request.decision()), request.comment()));
        return toDetail(useCase.getById(CallerBusinessId.of(jwt), TokenRoles.userId(jwt), isKoc(jwt), id), null);
    }

    private ContentDraftDetailResponse toDetail(ContentDraft draft, ManageDraftUseCase.DraftPreview preview) {
        List<ContentDraftDetailResponse.FeedbackResponse> feedbacks =
                useCase.feedbacksOf(null, null, false, draft.getId()).stream()
                        .map(ContentDraftDetailResponse.FeedbackResponse::from)
                        .toList();
        return new ContentDraftDetailResponse(
                draft.getId(), draft.getCampaignId(), draft.getTaskId(), draft.getPreviousDraftId(),
                draft.getKocId(),
                draft.getVersion(), draft.getMediaUrl(), draft.getStatus().name(),
                draft.getSubmittedAt(), feedbacks, draft.getVideoFilePath() == null ? null
                        : preview == null ? videoFileUrl(draft) : preview.url(), draft.getVideoFileSize(),
                preview == null ? null : new ContentDraftDetailResponse.PreviewResponse(
                        preview.url(), preview.contentType(), preview.fileName(), preview.size()));
    }

    /** Presigned URL cho video — null nếu chưa upload. */
    private String videoFileUrl(ContentDraft draft) {
        String path = draft.getVideoFilePath();
        return path == null || path.isBlank() ? null : fileStorage.getSignedUrl(path, SIGNED_URL_TTL);
    }

    private boolean isKoc(Jwt jwt) {
        return TokenRoles.isRole(jwt, "koc");
    }

}
