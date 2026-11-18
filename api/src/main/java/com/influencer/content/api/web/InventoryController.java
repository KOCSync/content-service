package com.influencer.content.api.web;

import com.influencer.content.api.web.dto.CreateInventoryRequest;
import com.influencer.content.api.web.dto.InventoryResponse;
import com.influencer.content.api.web.dto.UpdateInventoryRequest;
import com.influencer.content.core.application.port.in.ManageInventoryUseCase;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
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

import java.util.List;
import java.util.UUID;

/**
 * FR-09 — Tạo và quản lý tồn kho sản phẩm mẫu theo từng chiến dịch.
 * BUSINESS: chỉ dữ liệu của mình (claim business_profile_id); ADMIN: toàn bộ.
 */
@RestController
@RequestMapping("/api/v1/inventories")
public class InventoryController {

    private final ManageInventoryUseCase useCase;

    public InventoryController(ManageInventoryUseCase useCase) {
        this.useCase = useCase;
    }

    @PostMapping
    @PreAuthorize("hasAnyRole('BUSINESS', 'ADMIN')")
    @ResponseStatus(HttpStatus.CREATED)
    public InventoryResponse create(@Valid @RequestBody CreateInventoryRequest request,
                                    @AuthenticationPrincipal Jwt jwt) {
        return InventoryResponse.from(useCase.create(CallerBusinessId.of(jwt),
                new ManageInventoryUseCase.CreateCommand(
                        request.campaignId(), request.productName(), request.totalQuantity())));
    }

    @GetMapping
    @PreAuthorize("hasAnyRole('BUSINESS', 'ADMIN')")
    public List<InventoryResponse> list(@RequestParam(required = false) UUID campaignId,
                                        @AuthenticationPrincipal Jwt jwt) {
        return useCase.list(CallerBusinessId.of(jwt), campaignId).stream()
                .map(InventoryResponse::from)
                .toList();
    }

    @PutMapping("/{id}")
    @PreAuthorize("hasAnyRole('BUSINESS', 'ADMIN')")
    public InventoryResponse update(@PathVariable UUID id,
                                    @Valid @RequestBody UpdateInventoryRequest request,
                                    @AuthenticationPrincipal Jwt jwt) {
        return InventoryResponse.from(useCase.update(CallerBusinessId.of(jwt), id,
                new ManageInventoryUseCase.UpdateCommand(request.totalQuantity())));
    }

    @DeleteMapping("/{id}")
    @PreAuthorize("hasAnyRole('BUSINESS', 'ADMIN')")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void delete(@PathVariable UUID id, @AuthenticationPrincipal Jwt jwt) {
        useCase.delete(CallerBusinessId.of(jwt), id);
    }

}
