package com.panamatrix.benchmark;

import com.panamatrix.pricing.BlackScholesPricer;
import com.panamatrix.pricing.OptionInputs;
import com.panamatrix.simulation.ScalarMonteCarlo;
import org.openjdk.jmh.annotations.*;
import java.util.concurrent.TimeUnit;

@State(Scope.Thread)
@BenchmarkMode(Mode.AverageTime)
@OutputTimeUnit(TimeUnit.MILLISECONDS)
@Warmup(iterations = 3, time = 1)
@Measurement(iterations = 5, time = 1)
@Fork(2)
public class ScalarBenchmark {
    @Param({"10000", "100000"}) public int paths;
    private final OptionInputs inputs = new OptionInputs(100, 100, 1, 0.05, 0.20);
    private final ScalarMonteCarlo engine = new ScalarMonteCarlo();

    @Benchmark public Object monteCarlo() {
        return engine.simulate(inputs, ScalarMonteCarlo.Type.CALL, paths, 42);
    }

    @Benchmark public Object blackScholes() {
        return BlackScholesPricer.price(inputs);
    }
}
