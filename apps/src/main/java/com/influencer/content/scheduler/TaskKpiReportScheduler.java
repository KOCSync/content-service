package com.influencer.content.scheduler;

import com.influencer.content.core.application.port.in.ReportTaskKpiUseCase;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * Đo KPI nhiệm vụ tại mốc đăng + 7 ngày, chạy sau snapshot hằng ngày (02:00) và KPI campaign (02:30).
 * Không có ShedLock: nhiều pod cùng chạy thì campaign ghi đè idempotent, đánh dấu "đã báo" có điều kiện.
 */
@Component
@ConditionalOnProperty(name = "app.task-kpi.enabled", havingValue = "true", matchIfMissing = true)
public class TaskKpiReportScheduler {

    private static final Logger log = LoggerFactory.getLogger(TaskKpiReportScheduler.class);

    private final ReportTaskKpiUseCase useCase;

    public TaskKpiReportScheduler(ReportTaskKpiUseCase useCase) {
        this.useCase = useCase;
    }

    @Scheduled(cron = "${app.task-kpi.cron:0 45 2 * * *}")
    public void report() {
        int reported = useCase.reportDueTasks();
        log.info("Daily task KPI report completed for {} task(s)", reported);
    }
}
