package com.panamatrix.benchmark;

import com.panamatrix.nativebridge.NativeMathLibrary;
import java.lang.foreign.*;
import java.util.concurrent.TimeUnit;
import org.openjdk.jmh.annotations.*;
import static java.lang.foreign.ValueLayout.JAVA_DOUBLE;

/** Separates native binding and payoff costs from random-number generation. */
@BenchmarkMode(Mode.AverageTime)
@OutputTimeUnit(TimeUnit.NANOSECONDS)
public class Week4NativeCallBenchmark {
    @State(Scope.Thread)
    public static class Discount {
        NativeMathLibrary library;
        double rate = .05, years = 1;
        @Setup public void setup() { library = new NativeMathLibrary(NativeMathLibrary.defaultLibraryPath()); }
        @TearDown public void close() { library.close(); }
    }

    @State(Scope.Thread)
    public static class Payoffs {
        @Param({"1", "256", "4096"}) public int count;
        NativeMathLibrary library;
        Arena arena;
        MemorySegment normals, output;
        double discount = Math.exp(-.05);
        @Setup public void setup() {
            library = new NativeMathLibrary(NativeMathLibrary.defaultLibraryPath());
            arena = Arena.ofConfined();
            normals = arena.allocate(JAVA_DOUBLE, count);
            output = arena.allocate(JAVA_DOUBLE, count);
            for (int i = 0; i < count; i++) normals.setAtIndex(JAVA_DOUBLE, i, Math.sin(i * .1));
            double expected = discount * Math.max(100 * Math.exp(.03 + .2 * normals.getAtIndex(JAVA_DOUBLE, count - 1)) - 100, 0);
            library.discountedPayoffs(normals, count, 100, 100, .03, .2, discount, true, output);
            if (Math.abs(expected - output.getAtIndex(JAVA_DOUBLE, count - 1)) > 1e-12)
                throw new IllegalStateException("Native payoff validation failed");
        }
        @TearDown public void close() { arena.close(); library.close(); }
    }

    @Benchmark public double nativeDiscount(Discount d) { return d.library.discountFactor(d.rate, d.years); }
    @Benchmark public double javaDiscount(Discount d) { return Math.exp(-d.rate * d.years); }
    @Benchmark public MemorySegment nativePayoffs(Payoffs p) {
        p.library.discountedPayoffs(p.normals, p.count, 100, 100, .03, .2, p.discount, true, p.output);
        return p.output;
    }
    @Benchmark public MemorySegment javaPayoffs(Payoffs p) {
        for (int i = 0; i < p.count; i++) {
            double terminal = 100 * Math.exp(.03 + .2 * p.normals.getAtIndex(JAVA_DOUBLE, i));
            p.output.setAtIndex(JAVA_DOUBLE, i, p.discount * Math.max(terminal - 100, 0));
        }
        return p.output;
    }
}
