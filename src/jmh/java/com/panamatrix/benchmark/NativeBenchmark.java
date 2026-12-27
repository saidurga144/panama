package com.panamatrix.benchmark;

import com.panamatrix.nativebridge.NativeMathLibrary;
import com.panamatrix.pricing.OptionInputs;
import com.panamatrix.simulation.NativeMonteCarlo;
import com.panamatrix.simulation.ScalarMonteCarlo;
import org.openjdk.jmh.annotations.*;
import java.util.concurrent.TimeUnit;

@State(Scope.Thread)
@BenchmarkMode(Mode.AverageTime)
@OutputTimeUnit(TimeUnit.MILLISECONDS)
@Warmup(iterations = 3, time = 1)
@Measurement(iterations = 5, time = 1)
@Fork(2)
public class NativeBenchmark {
    @Param({"10000", "100000"}) public int paths;
    private final OptionInputs inputs = new OptionInputs(100, 100, 1, 0.05, 0.20);
    private NativeMathLibrary library;
    private NativeMonteCarlo engine;

    @Setup public void setup() {
        library = new NativeMathLibrary(NativeMathLibrary.defaultLibraryPath());
        engine = new NativeMonteCarlo(library);
    }

    @TearDown public void tearDown() {
        if (library != null) library.close();
    }

    @Benchmark public Object monteCarlo() {
        return engine.simulate(inputs, ScalarMonteCarlo.Type.CALL, paths, 42);
    }
}
