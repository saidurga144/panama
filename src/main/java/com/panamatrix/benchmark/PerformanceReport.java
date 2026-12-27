package com.panamatrix.benchmark;

import com.panamatrix.simulation.NativeMonteCarlo;
import com.panamatrix.simulation.VectorMonteCarlo;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Locale;

/** Measured latency, allocation and accuracy for one workload size. */
public record PerformanceReport(long paths, double scalarMs, double vectorMs, double nativeMs,
        double vectorPriceError, double vectorStandardErrorDifference,
        double nativePriceError, double nativeStandardErrorDifference,
        double scalarAllocatedBytes, double vectorAllocatedBytes, double nativeAllocatedBytes) {

    public static void writeCsv(Path destination, List<PerformanceReport> reports) throws IOException {
        Files.createDirectories(destination.toAbsolutePath().getParent());
        StringBuilder csv = new StringBuilder("paths,scalar_ms,vector_ms,native_ms,scalar_paths_per_sec,vector_paths_per_sec,native_paths_per_sec,vector_speedup,native_speedup,vector_absolute_price_error,vector_standard_error_difference,native_absolute_price_error,native_standard_error_difference,scalar_allocated_bytes_per_op,vector_allocated_bytes_per_op,native_allocated_bytes_per_op,vector_scratch_bytes,native_scratch_bytes,vector_lanes,jdk,os,arch,logical_processors,cpu_identifier\n");
        for (PerformanceReport r : reports) {
            csv.append(String.join(",",
                    Long.toString(r.paths), number(r.scalarMs), number(r.vectorMs), number(r.nativeMs),
                    number(r.paths * 1000.0 / r.scalarMs), number(r.paths * 1000.0 / r.vectorMs),
                    number(r.paths * 1000.0 / r.nativeMs), number(r.scalarMs / r.vectorMs),
                    number(r.scalarMs / r.nativeMs), number(r.vectorPriceError),
                    number(r.vectorStandardErrorDifference), number(r.nativePriceError),
                    number(r.nativeStandardErrorDifference), number(r.scalarAllocatedBytes),
                    number(r.vectorAllocatedBytes), number(r.nativeAllocatedBytes),
                    Long.toString(VectorMonteCarlo.scratchBytes()),
                    Double.isFinite(r.nativeMs) ? Long.toString(NativeMonteCarlo.scratchBytes()) : "",
                    Integer.toString(VectorMonteCarlo.laneCount()), quote(System.getProperty("java.version")),
                    quote(System.getProperty("os.name")), quote(System.getProperty("os.arch")),
                    Integer.toString(Runtime.getRuntime().availableProcessors()),
                    quote(System.getenv().getOrDefault("PROCESSOR_IDENTIFIER", System.getProperty("os.arch")))));
            csv.append(System.lineSeparator());
        }
        Files.writeString(destination, csv);
    }

    private static String number(double value) {
        return Double.isFinite(value) ? String.format(Locale.ROOT, "%.12g", value) : "";
    }

    private static String quote(String value) {
        String q = String.valueOf((char) 34);
        return q + value.replace(q, q + q) + q;
    }
}
