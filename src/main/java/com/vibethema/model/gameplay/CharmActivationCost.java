package com.vibethema.model.gameplay;

import java.math.BigInteger;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

/** Adds fixed activation costs from the cost fields of Charm definitions. */
public final class CharmActivationCost {
    private static final List<String> UNITS =
            List.of(
                    "m", "wp", "i", "a", "xp", "sxp", "gxp", "wxp", "hl", "bhl", "lhl", "ahl",
                    "limit");
    private static final Pattern AMOUNT = Pattern.compile("([0-9]+)\\s*([a-z]+)");

    private CharmActivationCost() {}

    /** An empty optional means the cost requires information beyond the printed fixed amounts. */
    public static Optional<Map<String, BigInteger>> parseFixed(String cost) {
        if (cost == null || cost.isBlank()) return Optional.empty();
        String text = cost.strip().toLowerCase(Locale.ROOT);
        if (text.matches("[-–—]|0|none|free")) return Optional.of(Map.of());

        Map<String, BigInteger> amounts = new HashMap<>();
        for (String part : text.split("[,+]", -1)) {
            var term = AMOUNT.matcher(part.strip());
            if (!term.matches() || !UNITS.contains(term.group(2))) return Optional.empty();
            amounts.merge(term.group(2), new BigInteger(term.group(1)), BigInteger::add);
        }
        return Optional.of(amounts);
    }

    public static String format(Map<String, BigInteger> amounts) {
        String text =
                UNITS.stream()
                        .filter(unit -> amounts.getOrDefault(unit, BigInteger.ZERO).signum() > 0)
                        .map(unit -> amounts.get(unit) + (unit.equals("limit") ? " Limit" : unit))
                        .collect(Collectors.joining(", "));
        return text.isEmpty() ? "0" : text;
    }
}
