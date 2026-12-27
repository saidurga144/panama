package com.panamatrix.nativebridge;

import com.panamatrix.pricing.OptionInputs;
import com.panamatrix.simulation.*;
import java.lang.foreign.Arena;
import java.lang.foreign.ValueLayout;
import java.nio.file.Files;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIf;
import static org.junit.jupiter.api.Assertions.*;

@EnabledIf("libraryAvailable")
class NativeMathLibraryTest {
    static boolean libraryAvailable() { return Files.isRegularFile(NativeMathLibrary.defaultLibraryPath()); }

    @Test void matchesScalarAndHandlesBatchTail() {
        var inputs = new OptionInputs(100, 100, 1, 0.05, 0.20);
        try (var library = new NativeMathLibrary(NativeMathLibrary.defaultLibraryPath())) {
            assertEquals(Math.exp(-0.05), library.discountFactor(0.05, 1), 1e-15);
            for (var type : ScalarMonteCarlo.Type.values()) {
                var a = new ScalarMonteCarlo().simulate(inputs, type, 4097, 42);
                var b = new NativeMonteCarlo(library).simulate(inputs, type, 4097, 42);
                assertEquals(a.price(), b.price(), 1e-10);
                assertEquals(a.standardError(), b.standardError(), 1e-10);
            }
        }
    }

    @Test void validatesBuffersAndNativeErrors() {
        try (var library = new NativeMathLibrary(NativeMathLibrary.defaultLibraryPath());
             var arena = Arena.ofConfined()) {
            var input = arena.allocate(ValueLayout.JAVA_DOUBLE, 2);
            var output = arena.allocate(ValueLayout.JAVA_DOUBLE, 2);
            assertThrows(IllegalArgumentException.class, () ->
                    library.discountedPayoffs(input, 3, 100, 100, 0, 1, 1, true, output));
            assertThrows(IllegalArgumentException.class, () ->
                    library.discountedPayoffs(input, 2, 100, 100, 0, 1, 1, true, input));
            input.setAtIndex(ValueLayout.JAVA_DOUBLE, 0, Double.NaN);
            assertThrows(ArithmeticException.class, () ->
                    library.discountedPayoffs(input, 2, 100, 100, 0, 1, 1, true, output));
            assertThrows(IllegalArgumentException.class, () -> library.discountFactor(0.05, -1));
        }
    }
}
