package com.influencer.content.core.application.port.out;
import com.influencer.content.core.domain.model.PlatformType;
import java.util.Map;
public interface PlatformCapabilityPort {
    Map<PlatformType, Capability> getCapabilities();
    record Capability(PlatformType code, String displayName, boolean enabled, boolean verificationSupported) {}
}
