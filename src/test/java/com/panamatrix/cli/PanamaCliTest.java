package com.panamatrix.cli;

import org.junit.jupiter.api.Test;
import java.io.ByteArrayOutputStream;
import java.io.PrintStream;
import java.nio.file.Files;
import com.panamatrix.nativebridge.NativeMathLibrary;
import org.junit.jupiter.api.Assumptions;
import static org.junit.jupiter.api.Assertions.*;

class PanamaCliTest {
    private String invoke(String... args) {
        var output = new ByteArrayOutputStream();
        var errors = new ByteArrayOutputStream();
        assertEquals(0, PanamaCli.run(args, new PrintStream(output), new PrintStream(errors)), errors.toString());
        return output.toString();
    }
    @Test void pricingGreeksAndMonteCarlo() {
        assertTrue(invoke("price", "--type", "PUT", "--format", "json").contains("\"price\""));
        assertTrue(invoke("greeks", "--type", "PUT", "--format", "csv").contains("delta,gamma,vega,theta"));
        assertTrue(invoke("monte-carlo", "--paths", "1000", "--mode", "vector").contains("standardError"));
    }
    @Test void ingestionBenchmarkAndMonitoring() {
        assertTrue(invoke("ingest", "--ticks", "1000", "--mode", "disruptor").contains("ticksPerSecond"));
        assertTrue(invoke("ingest", "--ticks", "1000", "--mode", "offheap").contains("spotChecksum"));
        assertTrue(invoke("benchmark", "--mode", "vector", "--instruments", "100", "--warmup", "0",
                "--iterations", "1").contains("unitsPerSecond"));
        assertTrue(invoke("system-info").contains("heapUsedBytes"));
        for (String mode : new String[]{"scalar", "mc-scalar", "mc-vector", "disruptor", "e2e"})
            assertTrue(invoke("benchmark", "--mode", mode, "--instruments", "100", "--warmup", "0",
                    "--iterations", "1").contains("unitsPerSecond"));
    }
    @Test void invalidArgumentsReturnNonzero() {
        var err = new ByteArrayOutputStream();
        assertEquals(2, PanamaCli.run(new String[]{"price", "--spot", "NaN"}, System.out, new PrintStream(err)));
        assertTrue(err.toString().contains("finite"));
        assertEquals(2, PanamaCli.run(new String[]{"ingest", "--ring-size", "3"}, System.out, System.err));
        assertEquals(2, PanamaCli.run(new String[]{"price", "--typo", "1"}, System.out, System.err));
    }
    @Test void nativeCommandsWhenLibraryIsBuilt() {
        Assumptions.assumeTrue(Files.exists(NativeMathLibrary.defaultLibraryPath()), "Build the native library first");
        assertTrue(invoke("monte-carlo", "--mode", "native", "--paths", "1000").contains("standardError"));
        assertTrue(invoke("benchmark", "--mode", "native", "--instruments", "1000", "--warmup", "0",
                "--iterations", "1").contains("unitsPerSecond"));
    }
}
