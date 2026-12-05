package com.influencer.content.core.application.service;

import com.influencer.content.core.application.port.out.CampaignOwnerPort;
import com.influencer.content.core.application.port.out.ShopProductRepositoryPort;
import com.influencer.content.core.domain.exception.BadRequestException;
import com.influencer.content.core.domain.exception.OperationNotPermittedException;
import org.junit.jupiter.api.Test;
import java.math.BigDecimal;
import java.util.Optional;
import java.util.UUID;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.*;

class ShopProductServiceTest {
    private final CampaignOwnerPort owners = mock(CampaignOwnerPort.class);
    private final ShopProductRepositoryPort products = mock(ShopProductRepositoryPort.class);
    private final ShopProductService service = new ShopProductService(owners, products);
    private final UUID campaign = UUID.randomUUID();
    private final UUID business = UUID.randomUUID();

    @Test void otherBusinessCannotManageProduct() {
        when(owners.requireBusinessId(campaign)).thenReturn(UUID.randomUUID());
        assertThatThrownBy(() -> service.get(business, campaign)).isInstanceOf(OperationNotPermittedException.class);
        verifyNoInteractions(products);
    }

    @Test void invalidPriceAndRateCannotBeSaved() {
        when(owners.requireBusinessId(campaign)).thenReturn(business);
        assertThatThrownBy(() -> service.save(business, campaign, "Product", null, 100, new BigDecimal("101"), true))
                .isInstanceOf(BadRequestException.class);
        verifyNoInteractions(products);
    }

    @Test void ownerCanCreateProduct() {
        when(owners.requireBusinessId(campaign)).thenReturn(business);
        when(products.findByCampaign(campaign)).thenReturn(Optional.empty());
        service.save(business, campaign, "Product", null, 100, new BigDecimal("10"), true);
        verify(products).save(argThat(p -> p.businessId().equals(business) && p.campaignId().equals(campaign)));
    }
}
