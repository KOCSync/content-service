package com.influencer.content.api.web;

import com.influencer.content.api.security.TokenRoles;
import com.influencer.content.core.application.port.in.ManageDraftUseCase;
import com.influencer.content.core.application.port.out.CampaignAgreementPort;
import com.influencer.content.core.application.port.out.KocResolvePort;
import com.influencer.content.core.application.port.out.TikTokMediaUrlPort;
import com.influencer.content.core.application.service.CampaignOpenGuard;
import com.influencer.content.core.domain.model.ContentDraft;
import com.influencer.content.core.domain.model.DraftStatus;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

import java.io.IOException;
import java.io.InputStream;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Clock;
import java.time.Duration;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/** Serves an approved draft without disclosing its private storage URL to TikTok. */
@RestController
public class TikTokMediaController implements TikTokMediaUrlPort {
    private static final Set<String> TYPES = Set.of("video/mp4", "image/jpeg", "image/png");
    private final ManageDraftUseCase drafts;
    private final CampaignAgreementPort agreements;
    private final KocResolvePort kocs;
    private final TikTokMediaTicket tickets;
    private final String publicPrefix;
    private final CampaignOpenGuard campaignGuard;
    private final HttpClient http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(5))
            .followRedirects(HttpClient.Redirect.NEVER).build();

    public TikTokMediaController(ManageDraftUseCase drafts,
            CampaignAgreementPort agreements, KocResolvePort kocs,
            @Value("${app.tiktok-media.signing-key:}") String key,
            @Value("${app.tiktok-media.public-prefix:}") String publicPrefix,
            CampaignOpenGuard campaignGuard) {
        this.campaignGuard = java.util.Objects.requireNonNull(campaignGuard, "campaignGuard");
        this.drafts = drafts;
        this.agreements = agreements;
        this.kocs = kocs;
        this.tickets = new TikTokMediaTicket(key, Clock.systemUTC());
        this.publicPrefix = publicPrefix;
    }

    @PostMapping("/api/v1/content-drafts/{id}/tiktok-media-ticket")
    @PreAuthorize("hasRole('KOC')")
    public ResponseEntity<Map<String, String>> create(@PathVariable UUID id, @AuthenticationPrincipal Jwt jwt) {
        UUID userId = TokenRoles.userId(jwt);
        ContentDraft draft = approved(id, userId);
        // Campaign dừng/kết thúc → 422 CNT_005; campaign-service lỗi → 503. Chỉ chặn lúc KOC xin vé; GET tải tệp
        // (TikTok kéo, không JWT) và issue() cho luồng đăng trực tiếp (đã kiểm ở TikTokDirectPostService) giữ nguyên.
        campaignGuard.assertOpen(draft.getCampaignId());
        return ResponseEntity.ok().cacheControl(CacheControl.noStore())
                .body(Map.of("url", issue(userId, draft).url()));
    }

    @Override
    public Media issue(UUID userId, ContentDraft draft) {
        draft = approved(draft.getId(), userId);
        if (!agreements.existsJoined(draft.getCampaignId(), kocs.resolveKocId(userId))) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Campaign agreement is required");
        }
        var preview = drafts.preview(draft);
        validatePreview(preview);
        URI prefix;
        try {
            prefix = URI.create(publicPrefix);
            if (!"https".equalsIgnoreCase(prefix.getScheme()) || prefix.getHost() == null
                    || prefix.getUserInfo() != null || prefix.getQuery() != null || prefix.getFragment() != null
                    || !prefix.getPath().endsWith("/")) throw new IllegalArgumentException();
        } catch (RuntimeException e) {
            throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE, "Media publishing is not configured");
        }
        return new Media(prefix + tickets.issue(draft.getId(), userId), preview.contentType().startsWith("image/"));
    }

    @GetMapping("/api/v1/tiktok-media/{ticket}")
    public void download(@PathVariable String ticket, HttpServletResponse response) throws IOException {
        TikTokMediaTicket.Claims claims;
        try {
            claims = tickets.verify(ticket);
        } catch (IllegalArgumentException e) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND);
        }
        ContentDraft draft = approved(claims.draftId(), claims.userId());
        ManageDraftUseCase.DraftPreview preview = drafts.preview(draft);
        validatePreview(preview);
        response.setHeader("Cache-Control", "private, no-store");
        response.setHeader("X-Content-Type-Options", "nosniff");
        response.setContentType(preview.contentType());
        response.setContentLengthLong(preview.size());
        URI source;
        try {
            source = URI.create(preview.url());
            if (!"https".equalsIgnoreCase(source.getScheme()) || !"api.cloudinary.com".equalsIgnoreCase(source.getHost())
                    || source.getPort() != -1 || source.getUserInfo() != null) throw new IllegalArgumentException();
        } catch (RuntimeException e) {
            throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE, "Media source unavailable");
        }
        try {
            HttpResponse<InputStream> upstream = http.send(HttpRequest.newBuilder(source)
                    .timeout(Duration.ofMinutes(5)).GET().build(), HttpResponse.BodyHandlers.ofInputStream());
            try (InputStream input = upstream.body()) {
                if (upstream.statusCode() != 200) throw new ResponseStatusException(HttpStatus.BAD_GATEWAY, "Media source unavailable");
                input.transferTo(response.getOutputStream());
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE, "Media source unavailable");
        }
    }

    private ContentDraft approved(UUID id, UUID userId) {
        ContentDraft draft = drafts.getById(null, userId, true, id);
        if (draft.getStatus() != DraftStatus.APPROVED) throw new ResponseStatusException(HttpStatus.CONFLICT, "Draft is not approved");
        return draft;
    }

    private void validatePreview(ManageDraftUseCase.DraftPreview preview) {
        if (preview == null || !TYPES.contains(preview.contentType()) || preview.size() <= 0) {
            throw new ResponseStatusException(HttpStatus.UNPROCESSABLE_ENTITY, "Approved media is unavailable or unsupported");
        }
    }
}
