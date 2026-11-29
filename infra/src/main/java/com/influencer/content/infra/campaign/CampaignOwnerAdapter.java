package com.influencer.content.infra.campaign;

import com.influencer.content.core.application.port.out.CampaignOwnerPort;
import com.influencer.content.core.domain.exception.OperationNotPermittedException;
import com.influencer.content.core.domain.exception.VerificationTemporarilyUnavailableException;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import org.springframework.web.client.RestClientResponseException;

import java.net.http.HttpClient;
import java.time.Duration;
import java.util.UUID;

@Component
public class CampaignOwnerAdapter implements CampaignOwnerPort {

    private final RestClient client;

    public CampaignOwnerAdapter(@Value("${app.campaign.base-url}") String baseUrl) {
        var requestFactory = new JdkClientHttpRequestFactory(HttpClient.newBuilder()
                .connectTimeout(Duration.ofSeconds(2)).build());
        requestFactory.setReadTimeout(Duration.ofSeconds(3));
        client = RestClient.builder().baseUrl(baseUrl).requestFactory(requestFactory).build();
    }

    @Override
    public UUID requireBusinessId(UUID campaignId) {
        if (!(SecurityContextHolder.getContext().getAuthentication() instanceof JwtAuthenticationToken jwt)) {
            throw new OperationNotPermittedException("Cần đăng nhập để xác minh chiến dịch");
        }
        CampaignOwner owner;
        try {
            owner = client.get().uri("/api/v1/campaigns/{id}", campaignId)
                    .headers(headers -> headers.setBearerAuth(jwt.getToken().getTokenValue()))
                    .retrieve().body(CampaignOwner.class);
        } catch (RestClientResponseException ex) {
            if (ex.getStatusCode().is4xxClientError() && ex.getStatusCode().value() != 429) {
                throw new OperationNotPermittedException("Không có quyền truy cập chiến dịch");
            }
            throw unavailable(ex);
        } catch (RestClientException ex) {
            throw unavailable(ex);
        }
        if (owner == null || !campaignId.equals(owner.id()) || owner.businessId() == null) {
            throw unavailable(null);
        }
        return owner.businessId();
    }

    private static VerificationTemporarilyUnavailableException unavailable(Throwable cause) {
        return new VerificationTemporarilyUnavailableException("Chưa xác minh được chủ chiến dịch", cause);
    }

    private record CampaignOwner(UUID id, UUID businessId) {}
}
