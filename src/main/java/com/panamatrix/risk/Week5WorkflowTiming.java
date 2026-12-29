package com.panamatrix.risk;

import com.sun.management.OperatingSystemMXBean;
import java.lang.management.ManagementFactory;
import java.nio.file.*;
import java.time.Instant;
import java.util.Locale;

/** Measures the complete synthetic workflow, including worker startup and report I/O. */
public final class Week5WorkflowTiming {
    private Week5WorkflowTiming() {}
    public static void main(String[] args) throws Exception {
        Path target = Path.of("target");
        Files.createDirectories(target);
        Path output = Files.createTempDirectory(target, "week5-workflow-");
        var os = (OperatingSystemMXBean) ManagementFactory.getOperatingSystemMXBean();
        var memory = ManagementFactory.getMemoryMXBean();
        for (int i = 0; i < 2; i++) Week5RiskDemo.run(output, Instant.now());
        var csv = new StringBuilder("iteration,elapsed_ms,process_cpu_ms,heap_before_bytes,heap_after_bytes,market_value,historical_var95,monte_carlo_var95,monte_carlo_es95\n");
        for (int i = 1; i <= 5; i++) {
            long heapBefore = memory.getHeapMemoryUsage().getUsed(), cpu = os.getProcessCpuTime(), start = System.nanoTime();
            var result = Week5RiskDemo.run(output, Instant.now());
            long elapsed = System.nanoTime() - start, usedCpu = os.getProcessCpuTime() - cpu;
            long heapAfter = memory.getHeapMemoryUsage().getUsed();
            csv.append(String.format(Locale.ROOT, "%d,%.6f,%.6f,%d,%d,%.10f,%.10f,%.10f,%.10f%n",
                    i, elapsed / 1e6, usedCpu / 1e6, heapBefore, heapAfter, result.marketValue(),
                    result.historicalVar95(), result.monteCarloVar95(), result.monteCarloEs95()));
        }
        Files.createDirectories(Path.of("reports"));
        Files.writeString(Path.of("reports", "week5-workflow-timing.csv"), csv);
        System.out.println("Workflow timing written to reports/week5-workflow-timing.csv");
    }
}
