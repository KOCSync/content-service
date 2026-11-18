package com.influencer.content.scheduler;

import com.influencer.content.core.application.port.in.ManageShipmentUseCase;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.time.Clock;

/**
 * A5 — quét nghĩa vụ đăng bài OPEN quá deadline → BREACHED.
 * Cron lấy từ {@code app.sample-shipment.check-cron} (env
 * {@code SAMPLE_SHIPMENT_CHECK_CRON}), mặc định 6 giờ/lần.
 */
@Component
public class ObligationBreachScheduler {

    private static final Logger log = LoggerFactory.getLogger(ObligationBreachScheduler.class);

    private final ManageShipmentUseCase useCase;
    private final Clock clock;

    public ObligationBreachScheduler(ManageShipmentUseCase useCase, Clock clock) {
        this.useCase = useCase;
        this.clock = clock;
    }

    @Scheduled(cron = "${app.sample-shipment.check-cron:0 0 */6 * * *}")
    public void checkOverdue() {
        int breached = useCase.checkOverdue(clock.instant());
        if (breached > 0) {
            log.warn("A5 scheduler: {} obligation(s) quá hạn chót đăng bài → BREACHED", breached);
        } else {
            log.debug("A5 scheduler: không có obligation nào quá hạn");
        }
    }
}
