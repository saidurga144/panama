package com.panamatrix.memory;

import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class FloatBufferTest {
    @Test void readsWritesAndCloses() {
        FloatBuffer buffer = FloatBuffer.allocate(256);
        try (buffer) {
            assertEquals(1024, buffer.byteSize());
            buffer.set(0, 12.5f);
            buffer.set(255, -3.0f);
            assertEquals(12.5f, buffer.get(0));
            assertEquals(-3.0f, buffer.get(255));
            assertThrows(IndexOutOfBoundsException.class, () -> buffer.get(256));
            assertThrows(IndexOutOfBoundsException.class, () -> buffer.set(-1, 0));
        }
        assertFalse(buffer.isAlive());
        assertThrows(IllegalStateException.class, () -> buffer.get(0));
    }

    @Test void repeatedSmallAllocationsAndInvalidSizes() {
        assertThrows(IllegalArgumentException.class, () -> FloatBuffer.allocate(0));
        assertThrows(ArithmeticException.class, () -> FloatBuffer.allocate(Long.MAX_VALUE));
        for (int i = 0; i < 100; i++) {
            try (FloatBuffer buffer = FloatBuffer.allocate(64)) {
                buffer.set(0, i);
                assertEquals((float) i, buffer.get(0));
            }
        }
    }
}
