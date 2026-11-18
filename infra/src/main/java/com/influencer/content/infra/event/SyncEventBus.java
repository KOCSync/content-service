package com.influencer.content.infra.event;

import com.influencer.content.core.application.port.out.EventBusPort;
import com.influencer.content.core.application.port.out.PostPublishedEvent;
import com.influencer.content.core.application.port.in.RunComplianceUseCase;

public class SyncEventBus implements EventBusPort {

    private final RunComplianceUseCase complianceService;

    public SyncEventBus(RunComplianceUseCase complianceService) {
        this.complianceService = complianceService;
    }

    @Override
    public void publish(PostPublishedEvent event) {
        complianceService.runChecks(event.postId());
    }
}