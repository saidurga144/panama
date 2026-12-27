package com.panamatrix.benchmark;

import com.panamatrix.marketdata.*;
import org.openjdk.jmh.annotations.*;
import java.util.concurrent.TimeUnit;

@State(Scope.Thread)
@BenchmarkMode(Mode.AverageTime)
@OutputTimeUnit(TimeUnit.MILLISECONDS)
public class MarketIngestionBenchmark {
    @Param({"1024", "16384"}) public int size;
    private MarketTick[] input, objects;
    private MarketDataBuffer offHeap;

    @Setup public void setup() {
        var generator = new MockMarketDataGenerator(42, 1_700_000_000_000L, 1000);
        input = new MarketTick[size]; objects = new MarketTick[size];
        for (int i = 0; i < size; i++) input[i] = generator.nextTick();
        offHeap = new MarketDataBuffer(size);
    }

    @TearDown public void tearDown() { offHeap.close(); }

    @Benchmark public Object objectIngestion() {
        for (int i = 0; i < size; i++) {
            var t = input[i];
            objects[i] = new MarketTick(t.symbolId(), t.price(), t.volume(), t.timestamp(), t.bid(), t.ask());
        }
        return objects;
    }

    @Benchmark public Object offHeapIngestion() {
        offHeap.clear();
        for (int i = 0; i < size; i++) {
            var t = input[i];
            offHeap.append(t.symbolId(), t.price(), t.volume(), t.timestamp(), t.bid(), t.ask());
        }
        return offHeap;
    }
}
