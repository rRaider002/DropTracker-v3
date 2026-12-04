package de.droptracker.core;

import java.util.Locale;
import java.util.Map;

/** Turns item names from chat, inventory and sheet into one comparable form. */
public final class Names {
    private static final Map<String, String> ROMAN = Map.of("i", "1", "ii", "2", "iii", "3", "iv", "4",
            "v", "5", "vi", "6", "vii", "7", "viii", "8", "ix", "9", "x", "10");
    private static final Map<String, String> ALIAS = Map.of(
            "reiterate 1", "duplex 1",
            "aspect of the dragons", "aspect of the dragon",
            "pet item combat skill boost epic", "epic combat exp boost",
            "pet item combat skill boost rare", "rare combat exp boost");

    public static String key(String raw) {
        String s = raw.replaceAll("§.", "").toLowerCase(Locale.ROOT)
                .replace("'", "").replace("’", "")
                .replaceAll("[^a-z0-9]+", " ").trim();
        if (s.isEmpty()) return s;
        StringBuilder b = new StringBuilder();
        for (String w : s.split(" ")) {
            if (!b.isEmpty()) b.append(' ');
            b.append(ROMAN.getOrDefault(w, w));
        }
        s = b.toString();
        if (s.startsWith("ultimate ")) s = s.substring(9);
        if (s.endsWith(" pet") && !s.equals("guardian pet")) s = s.substring(0, s.length() - 4);
        if (s.equals("guardian pet")) s = "guardian";
        if (s.matches("flawless \\w+ gemstone")) s = "flawless gemstone";
        if (s.endsWith(" rune 1")) s = s.substring(0, s.length() - 2);
        return ALIAS.getOrDefault(s, s);
    }

    private Names() {}
}
