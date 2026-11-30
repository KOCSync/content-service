package com.influencer.content.api.web;

import org.junit.jupiter.api.Test;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.UUID;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class TikTokMediaTicketTest {
    private static final String KEY = "test-key-with-at-least-32-characters";
    private static final Instant NOW = Instant.parse("2026-11-30T00:00:00Z");
    private static Clock clock(Instant instant) { return Clock.fixed(instant, ZoneOffset.UTC); }

    @Test
    void ticketBindsDraftAndOwnerAndRejectsTamperingAndExpiry() {
        UUID draft = UUID.randomUUID();
        UUID user = UUID.randomUUID();
        TikTokMediaTicket signer = new TikTokMediaTicket(KEY, clock(NOW));
        String ticket = signer.issue(draft, user);
        assertThat(signer.verify(ticket)).isEqualTo(new TikTokMediaTicket.Claims(draft, user));
        assertThatThrownBy(() -> signer.verify(ticket.replace(draft.toString(), UUID.randomUUID().toString())))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new TikTokMediaTicket(KEY, clock(NOW.plusSeconds(65 * 60))).verify(ticket))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new TikTokMediaTicket("another-key-with-at-least-32-characters", clock(NOW))
                .verify(ticket)).isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void missingKeyFailsClosed() {
        assertThatThrownBy(() -> new TikTokMediaTicket("", clock(NOW)).issue(UUID.randomUUID(), UUID.randomUUID()))
                .isInstanceOf(IllegalStateException.class);
    }
}
