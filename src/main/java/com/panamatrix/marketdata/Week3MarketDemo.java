package com.panamatrix.marketdata;

import com.fasterxml.jackson.databind.ObjectMapper;
import java.nio.file.*;
import java.util.*;

/** Runs seeded generation, off-heap ingestion, reading, pricing and Greeks in reusable batches. */
public final class Week3MarketDemo {
    private Week3MarketDemo() {}
    public record Config(int ticks, int batchSize, int instruments, long seed, MarketFinancialPipeline.Mode mode, boolean verify) {
        public Config(int ticks, int batchSize, long seed, MarketFinancialPipeline.Mode mode, boolean verify) {
            this(ticks, batchSize, 5, seed, mode, verify);
        }
        public Config {
            if (ticks <= 0 || batchSize <= 0 || instruments <= 0 || mode == null || (ticks - 1) / batchSize + 1 > 1_000_000)
                throw new IllegalArgumentException("Invalid tick count, batch size or mode");
        }
    }
    public record Result(int ticks, int batches, int instruments, long seed, String mode, double elapsedMs, double ticksPerSecond,
            double meanPipelineBatchMs, double p95PipelineBatchMs, double p99PipelineBatchMs,
            long offHeapBufferBytes, double callPriceChecksum, Double maxAbsoluteErrorVsScalar) {}

    public static Result run(Config config) {
        int capacity = Math.min(config.ticks(), config.batchSize()), batches = (config.ticks() - 1) / config.batchSize() + 1;
        long[] latencies = new long[batches];
        double checksum = 0, error = 0;
        var generator = new MockMarketDataGenerator(config.seed(), 1700000000000L, 1000, config.instruments());
        var ingestion = new MarketDataIngestionService();
        var pipeline = new MarketFinancialPipeline();
        var output = new FinancialResultsBuffer(capacity);
        var reference = config.verify() ? new FinancialResultsBuffer(capacity) : null;
        long start = System.nanoTime();
        try (var buffer = new MarketDataBuffer(capacity)) {
            int remaining = config.ticks();
            for (int b = 0; b < batches; b++) {
                int count = Math.min(capacity, remaining);
                buffer.clear();
                ingestion.ingestBatch(generator, buffer, count);
                pipeline.process(buffer, output, 100, 1, .05, .2, config.mode());
                latencies[b] = output.latencyNanos();
                if (output.size() != count) throw new IllegalStateException("Rejected generated ticks");
                if (reference != null) {
                    pipeline.process(buffer, reference, 100, 1, .05, .2, MarketFinancialPipeline.Mode.SCALAR);
                    double[][] actual = fields(output), expected = fields(reference);
                    for (int f = 0; f < actual.length; f++) for (int i = 0; i < count; i++)
                        error = Math.max(error, Math.abs(actual[f][i] - expected[f][i]));
                }
                for (int i = 0; i < count; i++) checksum += output.prices.callPrice[i];
                remaining -= count;
            }
        }
        double elapsed = (System.nanoTime() - start) / 1e6;
        Arrays.sort(latencies);
        double mean = 0;
        for (long latency : latencies) mean += latency / (double) batches / 1e6;
        return new Result(config.ticks(), batches, config.instruments(), config.seed(), config.mode().name(), elapsed,
                config.ticks() * 1000.0 / elapsed, mean, percentile(latencies, 95), percentile(latencies, 99),
                capacity * 48L, checksum, reference == null ? null : error);
    }
    private static double[][] fields(FinancialResultsBuffer b) {
        var p = b.prices;
        return new double[][]{p.callPrice, p.putPrice, p.callDelta, p.putDelta, p.gamma, p.vega, p.callTheta, p.putTheta};
    }
    private static double percentile(long[] sorted, int percent) {
        return sorted[(int) (((long) percent * sorted.length + 99) / 100) - 1] / 1e6;
    }
    public static void main(String[] args) throws Exception {
        int ticks = 100_000, batch = 4096, instruments = 5;
        long seed = 42;
        var mode = MarketFinancialPipeline.Mode.VECTOR;
        boolean verify = false;
        Path output = null;
        for (int i = 0; i < args.length; i++) {
            String key = args[i];
            if (key.equals("--verify")) { verify = true; continue; }
            if (++i >= args.length) throw new IllegalArgumentException("Missing value for " + key);
            switch (key) {
                case "--ticks" -> ticks = Integer.parseInt(args[i]);
                case "--batch-size" -> batch = Integer.parseInt(args[i]);
                case "--instruments" -> instruments = Integer.parseInt(args[i]);
                case "--seed" -> seed = Long.parseLong(args[i]);
                case "--mode" -> mode = switch (args[i].toLowerCase(Locale.ROOT)) {
                    case "scalar" -> MarketFinancialPipeline.Mode.SCALAR;
                    case "vector" -> MarketFinancialPipeline.Mode.VECTOR;
                    case "float" -> MarketFinancialPipeline.Mode.FLOAT_VECTOR;
                    default -> throw new IllegalArgumentException("Mode must be scalar, vector or float");
                };
                case "--output" -> output = Path.of(args[i]);
                default -> throw new IllegalArgumentException("Unknown argument " + key);
            }
        }
        String json = new ObjectMapper().writerWithDefaultPrettyPrinter().writeValueAsString(run(new Config(ticks, batch, instruments, seed, mode, verify)));
        if (output != null) {
            if (output.toAbsolutePath().getParent() != null) Files.createDirectories(output.toAbsolutePath().getParent());
            Files.writeString(output, json);
        }
        System.out.println(json);
    }
}
