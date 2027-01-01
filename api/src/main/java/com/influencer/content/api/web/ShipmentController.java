package com.influencer.content.api.web;

import com.influencer.content.api.security.TokenRoles;
import com.influencer.content.api.web.dto.CreateShipmentRequest;
import com.influencer.content.api.web.dto.ShipShipmentRequest;
import com.influencer.content.api.web.dto.ShipmentResponse;
import com.influencer.content.core.application.port.in.ManageShipmentUseCase;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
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
 * FR-09 — Tạo / theo dõi yêu cầu vận chuyển sản phẩm mẫu theo chiến dịch.
 * FR-10 — KOC xác nhận đã nhận hàng (gate BR-3.1/3.2: receivedAt).
 */
@RestController
@RequestMapping("/api/v1/sample-shipments")
public class ShipmentController {

    private final ManageShipmentUseCase useCase;

    public ShipmentController(ManageShipmentUseCase useCase) {
        this.useCase = useCase;
    }

    @PostMapping
    @PreAuthorize("hasAnyRole('BUSINESS', 'ADMIN')")
    @ResponseStatus(HttpStatus.CREATED)
    public ShipmentResponse create(@Valid @RequestBody CreateShipmentRequest request,
                                   @AuthenticationPrincipal Jwt jwt) {
        return ShipmentResponse.from(useCase.create(CallerBusinessId.of(jwt),
                new ManageShipmentUseCase.CreateCommand(
                        request.campaignId(), request.kocId(), request.productName(),
                        request.requiredPosts(), request.campaignDurationDays(),
                        request.productUrl())));
    }

    @GetMapping
    @PreAuthorize("hasAnyRole('BUSINESS', 'ADMIN')")
    public List<ShipmentResponse> list(@RequestParam(required = false) UUID campaignId,
                                       @AuthenticationPrincipal Jwt jwt) {
        return useCase.list(CallerBusinessId.of(jwt), campaignId).stream()
                .map(ShipmentResponse::from)
                .toList();
    }

    /** KOC xem lô hàng của mình (successor GET /sample-deliveries/mine). */
    @GetMapping("/mine")
    @PreAuthorize("hasAnyRole('KOC', 'ADMIN')")
    public List<ShipmentResponse> listMine(@AuthenticationPrincipal Jwt jwt) {
        return useCase.listMineShipments(TokenRoles.userId(jwt)).stream()
                .map(ShipmentResponse::from)
                .toList();
    }

    @GetMapping("/{id}")
    @PreAuthorize("hasAnyRole('BUSINESS', 'ADMIN')")
    public ShipmentResponse getById(@PathVariable UUID id, @AuthenticationPrincipal Jwt jwt) {
        return ShipmentResponse.from(useCase.getById(CallerBusinessId.of(jwt), id));
    }

    /** Business đánh dấu đã gửi (PENDING → SHIPPED). */
    @PutMapping("/{id}/ship")
    @PreAuthorize("hasAnyRole('BUSINESS', 'ADMIN')")
    public ShipmentResponse ship(@PathVariable UUID id,
                                 @Valid @RequestBody(required = false) ShipShipmentRequest request,
                                 @AuthenticationPrincipal Jwt jwt) {
        String trackingNo = request == null ? null : request.trackingNo();
        return ShipmentResponse.from(useCase.ship(CallerBusinessId.of(jwt), id, trackingNo));
    }

    /** Business huỷ yêu cầu còn PENDING (trả lại chỗ giữ tồn kho). */
    @PutMapping("/{id}/cancel")
    @PreAuthorize("hasAnyRole('BUSINESS', 'ADMIN')")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void cancel(@PathVariable UUID id, @AuthenticationPrincipal Jwt jwt) {
        useCase.cancel(CallerBusinessId.of(jwt), id);
    }

    /** FR-10 — KOC xác nhận đã nhận hàng (SHIPPED → DELIVERED, set receivedAt). */
    @PutMapping("/{id}/deliver")
    @PreAuthorize("hasAnyRole('KOC', 'ADMIN')")
    public ShipmentResponse deliver(@PathVariable UUID id, @AuthenticationPrincipal Jwt jwt) {
        return ShipmentResponse.from(useCase.deliver(
                TokenRoles.userId(jwt), TokenRoles.isAdmin(jwt), id));
    }

}
