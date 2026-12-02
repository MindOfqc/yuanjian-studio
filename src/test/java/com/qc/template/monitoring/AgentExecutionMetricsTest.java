package com.qc.template.monitoring;

import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import org.junit.jupiter.api.Test;

import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.assertEquals;

class AgentExecutionMetricsTest {
    @Test
    void countsOnlyCompletedOutcomesAndRecordsDuration() {
        SimpleMeterRegistry registry = new SimpleMeterRegistry();
        AgentExecutionMetrics metrics = new AgentExecutionMetrics(registry);
        metrics.record("SUCCESS", 1000);
        metrics.record("FAILED", 2000);
        metrics.record("RUNNING", 3000);
        assertEquals(1, registry.get("yuanjian.agent.executions").tag("status", "success").counter().count());
        assertEquals(1, registry.get("yuanjian.agent.executions").tag("status", "failed").counter().count());
        assertEquals(2, registry.get("yuanjian.agent.execution.duration").timer().count());
        assertEquals(3, registry.get("yuanjian.agent.execution.duration").timer().totalTime(TimeUnit.SECONDS));
    }
}
