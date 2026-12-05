package com.influencer.content.api.web;

import com.influencer.content.core.application.port.out.ShopProductRepositoryPort.Product;
import com.influencer.content.core.application.service.ShopProductService;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import java.math.BigDecimal;
import java.util.UUID;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1/campaigns/{campaignId}/shop/product")
@PreAuthorize("hasRole('BUSINESS')")
public class ShopProductController {
    private final ShopProductService products;
    public ShopProductController(ShopProductService products) { this.products = products; }

    public record SaveProduct(@NotBlank String name, String imageUrl, long priceVnd,
                              @NotNull BigDecimal commissionRate, boolean active, BigDecimal discountRate) { }

    @GetMapping
    public ResponseEntity<Product> get(@PathVariable UUID campaignId, @AuthenticationPrincipal Jwt jwt) {
        return products.get(CallerBusinessId.of(jwt), campaignId)
                .map(ResponseEntity::ok).orElseGet(() -> ResponseEntity.noContent().build());
    }

    @PutMapping
    public Product save(@PathVariable UUID campaignId, @Valid @RequestBody SaveProduct body,
                        @AuthenticationPrincipal Jwt jwt) {
        return products.save(CallerBusinessId.of(jwt), campaignId, body.name(), body.imageUrl(),
                body.priceVnd(), body.commissionRate(), body.active(), body.discountRate());
    }
}
