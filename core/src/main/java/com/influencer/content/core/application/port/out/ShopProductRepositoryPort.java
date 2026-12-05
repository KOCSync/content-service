package com.influencer.content.core.application.port.out;

import java.math.BigDecimal;
import java.util.Optional;
import java.util.UUID;

public interface ShopProductRepositoryPort {
    record Product(UUID id, UUID campaignId, UUID businessId, String name, String imageUrl,
                   long priceVnd, BigDecimal commissionRate, boolean active, BigDecimal discountRate) { }
    Product save(Product product);
    Optional<Product> findByCampaign(UUID campaignId);
    Optional<Product> findByCampaignForUpdate(UUID campaignId);
}
