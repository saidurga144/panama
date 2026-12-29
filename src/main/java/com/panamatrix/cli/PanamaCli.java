package com.panamatrix.cli;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.panamatrix.benchmark.EngineBenchmarks;
import com.panamatrix.marketdata.*;
import com.panamatrix.memory.OffHeapMarketBuffer;
import com.panamatrix.nativebridge.NativeMathLibrary;
import com.panamatrix.pricing.*;
import com.panamatrix.simulation.*;
import java.io.PrintStream;
import java.lang.management.ManagementFactory;
import java.time.Duration;
import java.util.*;

/** Command parsing and presentation for the existing pricing and market engines. */
public final class PanamaCli {
    private PanamaCli() {}
    private static final ObjectMapper JSON = new ObjectMapper();
    private static final Map<String, Double> SPOTS = Map.of("AAPL", 190., "MSFT", 420., "GOOG", 165.,
            "TSLA", 240., "NVDA", 125.);
    private static final String HELP = """
            PanamaMatrix commands
              price       [--symbol AAPL] [--type CALL|PUT] [--spot N] [--strike N] [--rate N] [--volatility N] [--expiry N]
              greeks      [same pricing options]
              monte-carlo [same pricing options] [--paths N] [--seed N] [--mode scalar|vector|native]
              ingest      [--ticks N] [--mode offheap|disruptor] [--ring-size N] [--batch-size N] [--seed N]
              benchmark   [--mode scalar|vector|mc-scalar|mc-vector|native|disruptor|e2e] [--instruments N] [--warmup N] [--iterations N]
              system-info
            All commands accept --format text|csv|json. Native mode requires the compiled C library.
            Use --server to start the existing HTTP server.
            """;

    public static int run(String[] args, PrintStream out, PrintStream err) {
        if (args.length == 0 || args[0].equals("help") || args[0].equals("--help")) {
            out.print(HELP); return 0;
        }
        try {
            String command = args[0];
            Set<String> allowed = switch (command) {
                case "price", "greeks" -> Set.of("symbol", "type", "spot", "strike", "rate", "volatility", "expiry");
                case "monte-carlo" -> Set.of("symbol", "type", "spot", "strike", "rate", "volatility", "expiry", "paths", "seed", "mode");
                case "ingest" -> Set.of("ticks", "mode", "ring-size", "batch-size", "seed");
                case "benchmark" -> Set.of("mode", "instruments", "warmup", "iterations");
                case "system-info" -> Set.of();
                default -> throw new IllegalArgumentException("Unknown command: " + command);
            };
            if (args.length == 2 && args[1].equals("--help")) { out.print(HELP); return 0; }
            var options = parse(args, allowed);
            String format = options.getOrDefault("format", "text").toLowerCase(Locale.ROOT);
            if (!Set.of("text", "csv", "json").contains(format)) throw new IllegalArgumentException("Invalid format: " + format);
            Map<String, Object> result = switch (command) {
                case "price", "greeks", "monte-carlo" -> pricing(command, options);
                case "ingest" -> ingest(options);
                case "benchmark" -> EngineBenchmarks.run(options.getOrDefault("mode", "vector"),
                        integer(options, "instruments", 100000), integer(options, "warmup", 2),
                        integer(options, "iterations", 3));
                case "system-info" -> systemInfo();
                default -> throw new IllegalArgumentException("Unknown command");
            };
            print(result, format, out);
            return 0;
        } catch (IllegalArgumentException | IllegalStateException | ArithmeticException e) {
            err.println("Error: " + e.getMessage()); return 2;
        } catch (Exception e) {
            err.println("Error: " + e.getMessage()); return 1;
        }
    }

    private static Map<String, String> parse(String[] args, Set<String> allowed) {
        var options = new LinkedHashMap<String, String>();
        for (int i = 1; i < args.length; i += 2) {
            if (!args[i].startsWith("--") || i + 1 >= args.length || args[i + 1].startsWith("--"))
                throw new IllegalArgumentException("Expected --option value near " + args[i]);
            String key = args[i].substring(2);
            if ((!key.equals("format") && !allowed.contains(key)) || options.putIfAbsent(key, args[i + 1]) != null)
                throw new IllegalArgumentException("Unknown or duplicate option: --" + key);
        }
        return options;
    }

    private static int integer(Map<String, String> o, String key, int fallback) {
        try { return Integer.parseInt(o.getOrDefault(key, Integer.toString(fallback))); }
        catch (NumberFormatException e) { throw new IllegalArgumentException("--" + key + " must be an integer"); }
    }
    private static long number(Map<String, String> o, String key, long fallback) {
        try { return Long.parseLong(o.getOrDefault(key, Long.toString(fallback))); }
        catch (NumberFormatException e) { throw new IllegalArgumentException("--" + key + " must be an integer"); }
    }
    private static double decimal(Map<String, String> o, String key, double fallback) {
        try {
            double value = Double.parseDouble(o.getOrDefault(key, Double.toString(fallback)));
            if (!Double.isFinite(value)) throw new NumberFormatException();
            return value;
        } catch (NumberFormatException e) { throw new IllegalArgumentException("--" + key + " must be finite"); }
    }

    private static Map<String, Object> pricing(String command, Map<String, String> o) {
        String symbol = o.getOrDefault("symbol", "AAPL").toUpperCase(Locale.ROOT);
        if (!SPOTS.containsKey(symbol)) throw new IllegalArgumentException("Unsupported symbol: " + symbol);
        var type = ScalarMonteCarlo.Type.valueOf(o.getOrDefault("type", "CALL").toUpperCase(Locale.ROOT));
        double spot = decimal(o, "spot", SPOTS.get(symbol)), strike = decimal(o, "strike", spot);
        double rate = decimal(o, "rate", .05), vol = decimal(o, "volatility", .2), t = decimal(o, "expiry", 1);
        var inputs = new OptionInputs(spot, strike, t, rate, vol);
        var result = new LinkedHashMap<String, Object>();
        result.put("symbol", symbol); result.put("type", type.name());
        if (command.equals("monte-carlo")) {
            long paths = number(o, "paths", 100000), seed = number(o, "seed", 42);
            String mode = o.getOrDefault("mode", "scalar");
            MonteCarloResult mc = switch (mode) {
                case "scalar" -> new ScalarMonteCarlo().simulate(inputs, type, paths, seed);
                case "vector" -> new VectorMonteCarlo().simulate(inputs, type, paths, seed);
                case "native" -> {
                    try (var library = new NativeMathLibrary(NativeMathLibrary.defaultLibraryPath())) {
                        yield new NativeMonteCarlo(library).simulate(inputs, type, paths, seed);
                    }
                }
                default -> throw new IllegalArgumentException("Mode must be scalar, vector or native");
            };
            result.put("mode", mode); result.put("paths", paths); result.put("seed", seed);
            result.put("price", mc.price()); result.put("standardError", mc.standardError());
            return result;
        }
        var p = BlackScholesEngine.price(spot, strike, t, rate, vol);
        var g = com.panamatrix.greeks.GreeksEngine.calculate(spot, strike, t, rate, vol, p);
        if (command.equals("price")) result.put("price", type == ScalarMonteCarlo.Type.CALL ? p.callPrice() : p.putPrice());
        else {
            result.put("delta", type == ScalarMonteCarlo.Type.CALL ? g.callDelta() : g.putDelta());
            result.put("gamma", g.gamma());
            result.put("vega", type == ScalarMonteCarlo.Type.CALL ? g.callVega() : g.putVega());
            result.put("theta", type == ScalarMonteCarlo.Type.CALL ? g.callTheta() : g.putTheta());
        }
        return result;
    }

    private static Map<String, Object> ingest(Map<String, String> o) {
        int count = integer(o, "ticks", 10000), batch = integer(o, "batch-size", 256);
        int ring = integer(o, "ring-size", 1024);
        long seed = number(o, "seed", 42);
        String mode = o.getOrDefault("mode", "disruptor");
        if (count <= 0 || batch <= 0) throw new IllegalArgumentException("Ticks and batch size must be positive");
        var generator = new MockMarketDataGenerator(seed, 1700000000000L, 1000);
        var result = new LinkedHashMap<String, Object>();
        long start = System.nanoTime();
        double[] checksum = {0};
        if (mode.equals("disruptor")) {
            var processor = new DisruptorMarketProcessor(ring, batch, DisruptorMarketProcessor.Stage.VECTOR,
                    (ticks, prices) -> {
                        for (int i = 0; i < prices.size(); i++) checksum[0] += prices.prices.callPrice[i];
                    });
            try (processor) {
                for (int i = 0; i < count; i++)
                    if (!processor.publish(generator.nextTick(), Duration.ofSeconds(10)))
                        throw new IllegalStateException("Publication timed out at tick " + i);
            }
            var m = processor.metrics();
            if (m.errors() != 0 || m.processed() != count) throw new IllegalStateException("Processing failed: " + m);
            result.put("errors", m.errors()); result.put("offHeapBytes", m.offHeapBytes());
            result.put("peakRingUsed", m.peakRingUsed()); result.put("meanLatencyNanos", m.latencyMeanNanos());
            result.put("p95UpperNanos", m.p95UpperNanos()); result.put("p99UpperNanos", m.p99UpperNanos());
        } else if (mode.equals("offheap")) {
            try (var ticks = new MarketDataBuffer(Math.min(count, batch))) {
                for (int i = 0; i < count; i++) {
                    generator.writeNext(ticks);
                    if (ticks.remaining() == 0 || i == count - 1) {
                        var reader = ticks.reader();
                        while (reader.next()) checksum[0] += reader.price();
                        ticks.clear();
                    }
                }
                result.put("offHeapBytes", ticks.byteSize());
            }
            result.put("errors", 0);
        } else throw new IllegalArgumentException("Mode must be offheap or disruptor");
        double ms = (System.nanoTime() - start) / 1e6;
        result.put("mode", mode); result.put("ticks", count); result.put("elapsedMs", ms);
        result.put("ticksPerSecond", count * 1000.0 / ms);
        result.put(mode.equals("offheap") ? "spotChecksum" : "callPriceChecksum", checksum[0]);
        return result;
    }

    private static Map<String, Object> systemInfo() {
        var r = new LinkedHashMap<String, Object>();
        var heap = ManagementFactory.getMemoryMXBean().getHeapMemoryUsage();
        r.put("javaVersion", System.getProperty("java.version")); r.put("vm", System.getProperty("java.vm.name"));
        r.put("processors", Runtime.getRuntime().availableProcessors());
        r.put("collectors", String.join("|", ManagementFactory.getGarbageCollectorMXBeans().stream().map(b -> b.getName()).toList()));
        r.put("heapUsedBytes", heap.getUsed()); r.put("heapCommittedBytes", heap.getCommitted());
        r.put("heapMaxBytes", heap.getMax()); r.put("trackedMarketOffHeapBytes", OffHeapMarketBuffer.liveBytes());
        r.put("processedDisruptorEvents", DisruptorMarketProcessor.totalProcessed());
        r.put("disruptorEventsPerSecondSinceFirstEvent", DisruptorMarketProcessor.throughputSinceFirstEvent());
        r.put("uptimeMs", ManagementFactory.getRuntimeMXBean().getUptime());
        return r;
    }

    private static void print(Map<String, Object> result, String format, PrintStream out) throws Exception {
        if (format.equals("json")) { out.println(JSON.writeValueAsString(result)); return; }
        if (format.equals("csv")) {
            out.println(String.join(",", result.keySet()));
            out.println(String.join(",", result.values().stream().map(v -> "\"" + String.valueOf(v).replace("\"", "\"\"") + "\"").toList()));
            return;
        }
        result.forEach((key, value) -> out.println(key + " = " + value));
    }
}
