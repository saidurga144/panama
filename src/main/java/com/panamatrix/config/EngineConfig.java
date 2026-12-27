package com.panamatrix.config;

/** Local defaults can be overridden with -Dengine.offHeapBytes and -Dengine.seed. */
public record EngineConfig(long offHeapBytes, long seed) {
    public EngineConfig {
        if (offHeapBytes < Float.BYTES || offHeapBytes % Float.BYTES != 0)
            throw new IllegalArgumentException("offHeapBytes must be a positive multiple of four");
    }

    public static EngineConfig fromSystemProperties() {
        return new EngineConfig(Long.getLong("engine.offHeapBytes", 1_048_576L),
                Long.getLong("engine.seed", 42L));
    }
}
