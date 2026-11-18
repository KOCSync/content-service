package com.influencer.content.core.application.port.out;

import java.util.UUID;

/**
 * Outbound port: đổi userId (JWT sub) sang kocProfileId qua
 * koc-service internal endpoint (X-Internal-Secret).
 *
 * <p>Shipment lưu {@code kocId} = koc_profiles.id nhưng JWT chỉ có
 * identity.users.id — cần map để KOC xác nhận đúng lô hàng của mình.</p>
 */
public interface KocResolvePort {

    UUID resolveKocId(UUID userId);
}
