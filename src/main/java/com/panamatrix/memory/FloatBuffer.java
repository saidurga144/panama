package com.panamatrix.memory;

import com.panamatrix.config.EngineConfig;
import java.lang.foreign.Arena;
import java.lang.foreign.MemorySegment;
import java.lang.foreign.ValueLayout;

/** Confined, explicitly released off-heap storage. Access and close on the creating thread. */
public final class FloatBuffer implements AutoCloseable {
    private final Arena arena;
    private final MemorySegment segment;
    private final long size;

    private FloatBuffer(Arena arena, MemorySegment segment, long size) {
        this.arena = arena;
        this.segment = segment;
        this.size = size;
    }

    public static FloatBuffer allocateConfigured(EngineConfig config) {
        return allocate(config.offHeapBytes() / Float.BYTES);
    }

    public static FloatBuffer allocate(long elements) {
        if (elements <= 0) throw new IllegalArgumentException("elements must be positive");
        long bytes = Math.multiplyExact(elements, Float.BYTES);
        Arena arena = Arena.ofConfined();
        try {
            return new FloatBuffer(arena, arena.allocate(bytes, Float.BYTES), elements);
        } catch (OutOfMemoryError e) {
            arena.close();
            throw new IllegalStateException("Unable to allocate " + bytes + " off-heap bytes", e);
        } catch (RuntimeException e) {
            arena.close();
            throw e;
        }
    }

    public long size() { return size; }
    public long byteSize() { return segment.byteSize(); }
    public boolean isAlive() { return segment.scope().isAlive(); }
    public float get(long index) { return segment.get(ValueLayout.JAVA_FLOAT, offset(index)); }
    public void set(long index, float value) { segment.set(ValueLayout.JAVA_FLOAT, offset(index), value); }

    private long offset(long index) {
        if (index < 0 || index >= size) throw new IndexOutOfBoundsException("index: " + index);
        return index * Float.BYTES;
    }

    @Override public void close() { arena.close(); }
}
