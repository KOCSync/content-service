package com.influencer.content.api.web;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.Clock;
import java.time.Duration;
import java.util.Base64;
import java.util.UUID;

/** A short-lived capability bound to a draft and its owner; never contains a storage URL. */
final class TikTokMediaTicket {
    private static final Duration LIFETIME = Duration.ofMinutes(65);
    private final byte[] key;
    private final Clock clock;

    TikTokMediaTicket(String secret, Clock clock) {
        this.key = secret == null ? new byte[0] : secret.getBytes(StandardCharsets.UTF_8);
        this.clock = clock;
    }

    String issue(UUID draftId, UUID userId) {
        requireKey();
        String payload = draftId + "." + userId + "." + clock.instant().plus(LIFETIME).getEpochSecond();
        return payload + "." + Base64.getUrlEncoder().withoutPadding().encodeToString(sign(payload));
    }

    Claims verify(String ticket) {
        requireKey();
        try {
            String[] parts = ticket.split("\\.", -1);
            if (parts.length != 4) throw new IllegalArgumentException();
            String payload = String.join(".", parts[0], parts[1], parts[2]);
            if (!MessageDigest.isEqual(sign(payload), Base64.getUrlDecoder().decode(parts[3]))) {
                throw new IllegalArgumentException();
            }
            long expiry = Long.parseLong(parts[2]);
            long now = clock.instant().getEpochSecond();
            if (expiry <= now || expiry > now + LIFETIME.toSeconds()) throw new IllegalArgumentException();
            return new Claims(UUID.fromString(parts[0]), UUID.fromString(parts[1]));
        } catch (IllegalArgumentException ex) {
            throw new IllegalArgumentException("Invalid media ticket");
        }
    }

    private void requireKey() {
        if (key.length < 32) throw new IllegalStateException("TikTok media signing key is not configured");
    }

    private byte[] sign(String payload) {
        try {
            Mac mac = Mac.getInstance("HmacSHA256");
            mac.init(new SecretKeySpec(key, "HmacSHA256"));
            return mac.doFinal(payload.getBytes(StandardCharsets.UTF_8));
        } catch (java.security.GeneralSecurityException e) {
            throw new IllegalStateException("Cannot sign media ticket", e);
        }
    }

    record Claims(UUID draftId, UUID userId) { }
}
