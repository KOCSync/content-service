package com.influencer.content.core.application.port.in;

/** Job hằng ngày: chốt số liệu KPI nhiệm vụ tại mốc đăng + 7 ngày và báo campaign-service. */
public interface ReportTaskKpiUseCase {

    /** @return số nhiệm vụ đã báo xong (204/409) trong lần chạy này */
    int reportDueTasks();
}
