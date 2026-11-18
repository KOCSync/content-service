package com.influencer.content.api.web;

import com.influencer.content.api.security.TokenRoles;
import com.influencer.content.api.web.dto.ObligationResponse;
import com.influencer.content.core.application.port.in.ManageShipmentUseCase;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.UUID;

/** A5 — theo dõi nghĩa vụ đăng bài (deadline, số bài đạt, fulfilled/breached). */
@RestController
@RequestMapping("/api/v1/obligations")
public class ObligationController {

    private final ManageShipmentUseCase useCase;

    public ObligationController(ManageShipmentUseCase useCase) {
        this.useCase = useCase;
    }

    /** KOC xem nghĩa vụ của chính mình. */
    @GetMapping("/mine")
    @PreAuthorize("hasAnyRole('KOC', 'ADMIN')")
    public List<ObligationResponse> mine(@AuthenticationPrincipal Jwt jwt) {
        return useCase.listMine(TokenRoles.userId(jwt)).stream()
                .map(ObligationResponse::from)
                .toList();
    }

    /** KOC / BUSINESS / ADMIN xem chi tiết 1 nghĩa vụ. */
    @GetMapping("/{id}")
    @PreAuthorize("hasAnyRole('KOC', 'BUSINESS', 'ADMIN')")
    public ObligationResponse getById(@PathVariable UUID id, @AuthenticationPrincipal Jwt jwt) {
        return ObligationResponse.from(useCase.getObligation(
                TokenRoles.userId(jwt), TokenRoles.isRole(jwt, "koc"),
                CallerBusinessId.of(jwt), id));
    }

}
