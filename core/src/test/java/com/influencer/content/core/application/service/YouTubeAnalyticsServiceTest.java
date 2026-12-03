package com.influencer.content.core.application.service;

import com.influencer.content.core.application.port.in.ManagePostUseCase;
import com.influencer.content.core.application.port.out.*;
import com.influencer.content.core.domain.exception.OperationNotPermittedException;
import org.junit.jupiter.api.Test;
import java.time.Clock;
import java.util.UUID;
import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;

class YouTubeAnalyticsServiceTest {
    private final ManagePostUseCase posts = mock(ManagePostUseCase.class);
    private final YouTubeQueuePort jobs = mock(YouTubeQueuePort.class);
    private final YouTubeAnalyticsCachePort cache = mock(YouTubeAnalyticsCachePort.class);
    private final YouTubeGatewayPort google = mock(YouTubeGatewayPort.class);
    private final YouTubeAnalyticsService service = new YouTubeAnalyticsService(posts, jobs, cache, google, Clock.systemUTC());

    @Test void foreignTenantCannotReadCachedMetricsOrTriggerProviderRequests() {
        UUID business = UUID.randomUUID(), user = UUID.randomUUID(), post = UUID.randomUUID();
        when(posts.getById(business, user, false, post)).thenThrow(new OperationNotPermittedException("Forbidden"));
        for (boolean refresh : new boolean[]{false, true}) {
            assertThatThrownBy(() -> service.get(business, user, false, post, refresh)).isInstanceOf(OperationNotPermittedException.class);
        }
        verifyNoInteractions(jobs, cache, google);
    }
}
