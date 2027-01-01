package com.growfin.scheduledreport.messaging;

public interface ReportJobPublisher {
    void publish(ReportRunMessage message);

    void publishRetry(ReportRunMessage message, long delayMs);

    void publishDeadLetter(ReportRunMessage message, String reason);
}
