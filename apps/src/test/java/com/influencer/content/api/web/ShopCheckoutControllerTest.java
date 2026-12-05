package com.influencer.content.api.web;

import com.influencer.content.api.security.SecurityConfig;
import com.influencer.content.api.security.WebSecurityProperties;
import com.influencer.content.core.application.service.ShopCheckoutService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import java.util.UUID;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(ShopCheckoutController.class)
@Import(SecurityConfig.class)
@EnableConfigurationProperties(WebSecurityProperties.class)
class ShopCheckoutControllerTest {
    private final UUID campaign = UUID.randomUUID();
    @Autowired MockMvc mvc;
    @MockitoBean ShopCheckoutService shop;

    @Test
    void publicProductCanBeReadWithoutAuthentication() throws Exception {
        when(shop.storefront(campaign)).thenReturn(new ShopCheckoutService.PublicProduct("Demo", null, 120_000));
        mvc.perform(get("/api/v1/public/shop/" + campaign))
                .andExpect(status().isOk()).andExpect(jsonPath("$.priceVnd").value(120000))
                .andExpect(jsonPath("$.businessId").doesNotHaveJsonPath());
    }

    @Test
    void guestAndCreatorCannotReadBuyerDeliveryData() throws Exception {
        String path = "/api/v1/campaigns/" + campaign + "/shop/orders";
        mvc.perform(get(path)).andExpect(status().isUnauthorized());
        mvc.perform(get(path).with(TestTokens.koc())).andExpect(status().isForbidden());
        verifyNoInteractions(shop);
    }

    @Test
    void guestCheckoutValidatesBodyBeforeCallingService() throws Exception {
        mvc.perform(post("/api/v1/public/shop/" + campaign + "/orders")
                        .contentType("application/json").content("{}"))
                .andExpect(status().isBadRequest());
        verifyNoInteractions(shop);
    }
}
