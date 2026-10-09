package net.solarspire.draconicnext.api.reactor;

import java.util.Locale;

/** Comparator output modes of reactor components, in menu order. Persist by name, never by ordinal. */
public enum ReactorSignal {
    HEAT, HEAT_INV, CONTAINMENT, CONTAINMENT_INV, RESERVOIR, RESERVOIR_INV, FUEL, FUEL_INV, STRESS, STRESS_INV;

    /** Reads a saved mode, mapping names written before schema 2; unknown names give {@link #HEAT}. */
    public static ReactorSignal parse(String name) {
        String upper = name == null ? "" : name.toUpperCase(Locale.ROOT);
        String mapped = switch (upper) {
            case "TEMP" -> "HEAT";
            case "TEMP_INV" -> "HEAT_INV";
            case "FIELD" -> "CONTAINMENT";
            case "FIELD_INV" -> "CONTAINMENT_INV";
            case "SAT" -> "RESERVOIR";
            case "SAT_INV" -> "RESERVOIR_INV";
            default -> upper;
        };
        for (ReactorSignal signal : values()) if (signal.name().equals(mapped)) return signal;
        return HEAT;
    }
}
