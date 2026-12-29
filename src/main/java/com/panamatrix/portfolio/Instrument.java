package com.panamatrix.portfolio;

/** An equity or a uniquely identified option contract. */
public record Instrument(String id, String symbol, Type type, OptionContract option) {
    public enum Type { EQUITY, OPTION }
    public Instrument {
        id = requireText(id, "instrument id");
        symbol = requireText(symbol, "symbol");
        if (type == null || (type == Type.OPTION) != (option != null))
            throw new IllegalArgumentException("Instrument type and contract must agree");
    }
    public static Instrument equity(String symbol) { return new Instrument(symbol, symbol, Type.EQUITY, null); }
    public static Instrument option(String id, String symbol, OptionContract contract) {
        return new Instrument(id, symbol, Type.OPTION, contract);
    }
    public String underlying() { return type == Type.EQUITY ? symbol : option.underlying(); }
    public double multiplier() { return type == Type.EQUITY ? 1 : option.multiplier(); }
    static String requireText(String value, String name) {
        if (value == null || value.isBlank()) throw new IllegalArgumentException("Missing " + name);
        return value;
    }
}
