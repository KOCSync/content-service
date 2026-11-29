package com.influencer.content.api.web;

import com.influencer.content.api.security.TokenRoles;
import com.influencer.content.api.web.dto.ContentDraftResponse;
import com.influencer.content.core.application.port.in.ReplaceDraftFileUseCase;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.UUID;

/**
 * KOC thay tệp bản nháp đang chờ duyệt (ghi đè, giữ nguyên phiên bản). fileId = tệp mới đã upload + complete trên
 * upload-service (POST /upload/api/v1/uploads → Cloudinary → complete), cùng loại tệp cũ. Tệp cũ bị xoá sau đó
 * qua event upload.file-replaced. Bản nháp đã duyệt / yêu cầu sửa → 409, nộp phiên bản mới.
 */
@RestController
@RequestMapping("/api/v1/content-drafts/{id}/file")
public class DraftFileController {

    record ReplaceDraftFileRequest(@NotNull UUID fileId) {
    }

    private final ReplaceDraftFileUseCase useCase;

    public DraftFileController(ReplaceDraftFileUseCase useCase) {
        this.useCase = useCase;
    }

    @PutMapping
    @PreAuthorize("hasRole('KOC')")
    public ContentDraftResponse replace(@PathVariable UUID id, @Valid @RequestBody ReplaceDraftFileRequest request,
                                        @AuthenticationPrincipal Jwt jwt) {
        return ContentDraftResponse.from(useCase.replaceFile(TokenRoles.userId(jwt), id, request.fileId()));
    }
}
