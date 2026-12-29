package com.panamatrix.memory;

import com.sun.management.OperatingSystemMXBean;
import java.lang.management.ManagementFactory;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import static org.junit.jupiter.api.Assumptions.assumeTrue;
import static org.junit.jupiter.api.Assertions.*;

class LargeAllocationTest {
    private void checkAllocation(long bytes) {
        var os = ManagementFactory.getPlatformMXBean(OperatingSystemMXBean.class);
        assumeTrue(os != null && os.getFreeMemorySize() >= bytes + 512L * 1024 * 1024,
                "Insufficient available physical memory for this allocation");
        var buffer = FloatBuffer.allocate(bytes / Float.BYTES);
        try (buffer) {
            buffer.set(0, 1);
            buffer.set(buffer.size() - 1, 2);
            assertEquals(2, buffer.get(buffer.size() - 1));
        }
        assertFalse(buffer.isAlive());
        assertThrows(IllegalStateException.class, () -> buffer.get(0));
    }

    @Test void allocatesAndReleases64MiBWhenMemoryIsAvailable() { checkAllocation(64L << 20); }

    @Test @EnabledIfSystemProperty(named = "engine.test.2gib", matches = "true")
    void optionalTwoGiBAllocation() { checkAllocation(2L << 30); }
}
