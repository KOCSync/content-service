package com.influencer.content.api.web;

import com.influencer.content.api.security.TokenRoles;
import com.influencer.content.core.application.port.out.ShopCheckoutPort.*;
import com.influencer.content.core.application.service.ShopCheckoutService;
import com.influencer.content.core.domain.model.ShopOrder.Status;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.*;

@Validated
@RestController
@RequestMapping("/api/v1")
public class ShopCheckoutController {
    private final ShopCheckoutService shop;

    public ShopCheckoutController(ShopCheckoutService shop) {
        this.shop = shop;
    }

    public record QuoteRequest(@Min(1) @Max(100) int quantity, @Size(max = 80) String coupon,
                               @Size(max = 36) String ref) {}
    public record CheckoutRequest(@NotNull UUID requestId, @NotNull @Valid QuoteRequest quote,
                                  @NotNull @Positive @Digits(integer = 12, fraction = 0) BigDecimal expectedTotal,
                                  @NotBlank @Size(max = 200) String name,
                                  @NotBlank @Pattern(regexp = "\\+?[0-9]{8,15}") String phone,
                                  @NotBlank @Size(max = 500) String address) {}
    public record ChangeStatus(@NotNull Status status) {}

    @GetMapping("/public/shop/{campaignId}")
    public ShopCheckoutService.PublicProduct product(@PathVariable UUID campaignId) {
        return shop.storefront(campaignId);
    }

    @PostMapping("/public/shop/{campaignId}/quote")
    public Price quote(@PathVariable UUID campaignId, @Valid @RequestBody QuoteRequest body) {
        return shop.quote(campaignId, body.quantity(), body.coupon(), body.ref());
    }

    @PostMapping("/public/shop/{campaignId}/orders")
    @ResponseStatus(HttpStatus.CREATED)
    public Receipt place(@PathVariable UUID campaignId, @Valid @RequestBody CheckoutRequest body) {
        var quote = body.quote();
        return shop.place(campaignId, body.requestId(), quote.quantity(), quote.coupon(), quote.ref(),
                body.expectedTotal(), new Delivery(body.name().strip(), body.phone().strip(), body.address().strip()));
    }

    @PostMapping("/campaigns/{campaignId}/shop/my-link")
    @PreAuthorize("hasRole('KOC')")
    public ShopCheckoutService.Promotion promotion(@PathVariable UUID campaignId, @RequestParam UUID workspaceId,
                                                    @AuthenticationPrincipal Jwt jwt) {
        return shop.promotion(TokenRoles.userId(jwt), campaignId, workspaceId);
    }

    @GetMapping("/campaigns/{campaignId}/shop/my-sales")
    @PreAuthorize("hasRole('KOC')")
    public Sales sales(@PathVariable UUID campaignId, @AuthenticationPrincipal Jwt jwt) {
        return shop.sales(TokenRoles.userId(jwt), campaignId);
    }

    @GetMapping("/campaigns/{campaignId}/shop/orders")
    @PreAuthorize("hasRole('BUSINESS')")
    public List<Order> orders(@PathVariable UUID campaignId, @RequestParam(defaultValue = "0") @Min(0) int page,
                              @AuthenticationPrincipal Jwt jwt) {
        return shop.list(CallerBusinessId.of(jwt), campaignId, page);
    }

    @GetMapping("/campaigns/{campaignId}/shop/sales")
    @PreAuthorize("hasRole('BUSINESS')")
    public Sales campaignSales(@PathVariable UUID campaignId, @AuthenticationPrincipal Jwt jwt) {
        return shop.campaignSales(CallerBusinessId.of(jwt), campaignId);
    }

    @PutMapping("/campaigns/{campaignId}/shop/orders/{orderId}/status")
    @PreAuthorize("hasRole('BUSINESS')")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void change(@PathVariable UUID campaignId, @PathVariable UUID orderId,
                       @Valid @RequestBody ChangeStatus body, @AuthenticationPrincipal Jwt jwt) {
        shop.changeStatus(CallerBusinessId.of(jwt), campaignId, orderId, body.status());
    }
}
