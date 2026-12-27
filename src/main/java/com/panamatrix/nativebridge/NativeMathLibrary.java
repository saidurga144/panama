package com.panamatrix.nativebridge;

import java.lang.foreign.*;
import java.lang.invoke.MethodHandle;
import java.nio.file.Path;
import static java.lang.foreign.ValueLayout.*;

/** Owns the loaded library. Use and close on the creating thread. */
public final class NativeMathLibrary implements AutoCloseable {
    private final Arena arena;
    private final MethodHandle discount;
    private final MethodHandle payoffs;

    public static Path defaultLibraryPath() {
        return Path.of(System.getProperty("engine.native.library",
                "native/build/" + System.mapLibraryName("financial_math"))).toAbsolutePath();
    }

    public NativeMathLibrary(Path library) {
        arena = Arena.ofConfined();
        try {
            SymbolLookup symbols = SymbolLookup.libraryLookup(library.toAbsolutePath(), arena);
            Linker linker = Linker.nativeLinker();
            discount = linker.downcallHandle(symbols.find("financial_discount_factor").orElseThrow(),
                    FunctionDescriptor.of(JAVA_DOUBLE, JAVA_DOUBLE, JAVA_DOUBLE));
            payoffs = linker.downcallHandle(symbols.find("financial_discounted_payoffs").orElseThrow(),
                    FunctionDescriptor.of(JAVA_INT, ADDRESS, JAVA_LONG, JAVA_DOUBLE, JAVA_DOUBLE,
                            JAVA_DOUBLE, JAVA_DOUBLE, JAVA_DOUBLE, JAVA_INT, ADDRESS));
        } catch (RuntimeException | Error e) {
            arena.close();
            throw e;
        }
    }

    public double discountFactor(double rate, double years) {
        if (!Double.isFinite(rate) || !Double.isFinite(years) || years < 0)
            throw new IllegalArgumentException("Invalid rate or years");
        try {
            double result = (double) discount.invokeExact(rate, years);
            if (!Double.isFinite(result)) throw new ArithmeticException("Non-finite native discount factor");
            return result;
        } catch (Throwable e) {
            if (e instanceof RuntimeException r) throw r;
            if (e instanceof Error error) throw error;
            throw new IllegalStateException("Native discount call failed", e);
        }
    }

    /** Both segments must be aligned native buffers with room for count doubles. */
    public void discountedPayoffs(MemorySegment normals, long count, double spot, double strike,
                                  double drift, double diffusion, double factor, boolean call, MemorySegment output) {
        if (normals == null || output == null || count <= 0 || !normals.isNative() || !output.isNative()
                || output.isReadOnly() || normals.byteSize() / Double.BYTES < count
                || output.byteSize() / Double.BYTES < count
                || normals.address() % Double.BYTES != 0 || output.address() % Double.BYTES != 0
                || normals.asSlice(0, count * Double.BYTES).asOverlappingSlice(
                        output.asSlice(0, count * Double.BYTES)).isPresent())
            throw new IllegalArgumentException("Invalid or overlapping native buffers");
        try {
            int status = (int) payoffs.invokeExact(normals, count, spot, strike, drift, diffusion, factor,
                    call ? 1 : 0, output);
            if (status == -1) throw new IllegalArgumentException("Invalid native payoff arguments");
            if (status != 0) throw new ArithmeticException("Native payoff failed with status " + status);
        } catch (Throwable e) {
            if (e instanceof RuntimeException r) throw r;
            if (e instanceof Error error) throw error;
            throw new IllegalStateException("Native payoff call failed", e);
        }
    }

    @Override public void close() { arena.close(); }
}
