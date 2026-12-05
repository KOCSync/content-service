package com.influencer.content.core.application.service;

import com.influencer.content.core.application.port.out.CampaignOwnerPort;
import com.influencer.content.core.application.port.out.ShopProductRepositoryPort;
import com.influencer.content.core.application.port.out.ShopProductRepositoryPort.Product;
import com.influencer.content.core.domain.exception.BadRequestException;
import com.influencer.content.core.domain.exception.OperationNotPermittedException;

import java.math.BigDecimal;
import java.util.Optional;
import java.util.UUID;

public final class ShopProductService {
    private final CampaignOwnerPort owners;
    private final ShopProductRepositoryPort products;

    public ShopProductService(CampaignOwnerPort owners, ShopProductRepositoryPort products) {
        this.owners = owners;
        this.products = products;
    }

    public Optional<Product> get(UUID businessId, UUID campaignId) {
        requireOwner(businessId, campaignId);
        return products.findByCampaign(campaignId);
    }

    public Product save(UUID businessId, UUID campaignId, String name, String imageUrl, long price,
                        BigDecimal rate, boolean active) {
        return save(businessId, campaignId, name, imageUrl, price, rate, active, null);
    }

    public Product save(UUID businessId, UUID campaignId, String name, String imageUrl, long price,
                        BigDecimal rate, boolean active, BigDecimal discountRate) {
        requireOwner(businessId, campaignId);
        if (name == null || name.isBlank() || name.strip().length() > 200 || price <= 0 || rate == null
                || rate.scale() > 4 || rate.signum() < 0 || rate.compareTo(BigDecimal.valueOf(100)) > 0
                || price > 1_000_000_000L || (imageUrl != null && imageUrl.length() > 2048)
                || (discountRate != null && (discountRate.scale() > 4 || discountRate.signum() < 0
                    || discountRate.compareTo(BigDecimal.valueOf(100)) >= 0))) {
            throw new BadRequestException("Thông tin sản phẩm không hợp lệ");
        }
        var existing = products.findByCampaign(campaignId);
        UUID id = existing.map(Product::id).orElseGet(UUID::randomUUID);
        BigDecimal discount = discountRate == null ? existing.map(Product::discountRate).orElse(BigDecimal.ZERO) : discountRate;
        return products.save(new Product(id, campaignId, businessId, name.strip(), imageUrl, price, rate, active, discount));
    }

    private void requireOwner(UUID businessId, UUID campaignId) {
        if (businessId == null || campaignId == null || !businessId.equals(owners.requireBusinessId(campaignId))) {
            throw new OperationNotPermittedException("Chỉ chủ chiến dịch được quản lý sản phẩm");
        }
    }
}
