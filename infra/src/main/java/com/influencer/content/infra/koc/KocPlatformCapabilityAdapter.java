package com.influencer.content.infra.koc;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.influencer.content.core.application.port.out.PlatformCapabilityPort;
import com.influencer.content.core.domain.exception.VerificationTemporarilyUnavailableException;
import com.influencer.content.core.domain.model.PlatformType;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import java.util.EnumMap;
import java.util.Map;
@Component
public class KocPlatformCapabilityAdapter implements PlatformCapabilityPort {
    private final RestClient client; private final ObjectMapper mapper=new ObjectMapper();
    public KocPlatformCapabilityAdapter(@Value("${app.koc.base-url}") String baseUrl,
                                        @Value("${app.koc.internal-secret}") String secret) {
        if(secret==null||secret.isEmpty()) throw new IllegalStateException("app.koc.internal-secret is required");
        client=RestClient.builder().baseUrl(baseUrl).defaultHeader("X-Internal-Secret",secret).build();
    }
    @Override public Map<PlatformType, Capability> getCapabilities(){
        try {
            JsonNode root=mapper.readTree(client.get().uri("/api/v1/internal/social-platforms")
                    .retrieve().body(String.class));
            EnumMap<PlatformType,Capability> result=new EnumMap<>(PlatformType.class);
            for(JsonNode n:root){
                PlatformType code=PlatformType.valueOf(n.path("code").asText());
                result.put(code,new Capability(code,n.path("displayName").asText(),
                        n.path("enabled").asBoolean(),n.path("verificationSupported").asBoolean()));
            }
            return Map.copyOf(result);
        } catch(Exception e){
            throw new VerificationTemporarilyUnavailableException("Platform catalog tạm thời không khả dụng",e);
        }
    }
}
