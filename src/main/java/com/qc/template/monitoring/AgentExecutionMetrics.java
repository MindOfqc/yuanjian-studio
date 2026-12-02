package com.qc.template.monitoring;

import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.Timer;
import org.springframework.stereotype.Component;

import java.util.concurrent.TimeUnit;

/** Metrics for completed annotated agent method calls, independent of log persistence. */
@Component
public class AgentExecutionMetrics {
    private final Counter success;
    private final Counter failed;
    private final Timer duration;

    public AgentExecutionMetrics(MeterRegistry registry) {
        success = registry.counter("yuanjian.agent.executions", "status", "success");
        failed = registry.counter("yuanjian.agent.executions", "status", "failed");
        duration = registry.timer("yuanjian.agent.execution.duration");
    }

    public void record(String status, Integer durationMs) {
        if ("SUCCESS".equals(status)) {
            success.increment();
        } else if ("FAILED".equals(status)) {
            failed.increment();
        } else {
            return;
        }
        if (durationMs != null && durationMs >= 0) {
            duration.record(durationMs, TimeUnit.MILLISECONDS);
        }
    }
}
