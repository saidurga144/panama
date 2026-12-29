package com.panamatrix.benchmark;

import com.panamatrix.risk.*;
import java.util.SplittableRandom;
import java.util.concurrent.TimeUnit;
import org.openjdk.jmh.annotations.*;

@State(Scope.Thread)
@BenchmarkMode(Mode.AverageTime)
@OutputTimeUnit(TimeUnit.MILLISECONDS)
public class Week5RiskMicrobenchmark {
    @Param({"256", "10000", "100000"}) public int count;
    double[] losses;
    LossDistribution sorted;
    @Setup public void setup() {
        var random = new SplittableRandom(42);
        losses = new double[count];
        for (int i = 0; i < count; i++) losses[i] = random.nextGaussian();
        sorted = new LossDistribution(losses);
    }
    @Benchmark public LossDistribution.Statistics sortAndMeasure() {
        return new LossDistribution(losses).measure(Confidence.P95);
    }
    @Benchmark public LossDistribution.Statistics measureSorted() { return sorted.measure(Confidence.P95); }
}
