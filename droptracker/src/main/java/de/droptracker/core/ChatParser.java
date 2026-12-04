package de.droptracker.core;

import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * All Hypixel chat texts the mod reacts to. If something is not detected in game,
 * this is the file to change (use /dt debug to see the exact chat lines).
 */
public final class ChatParser {
    private static final Pattern DROP = Pattern.compile(
            "^\\s*(?:(?:VERY |CRAZY |INSANE )?RARE DROP!|(?:PRAY TO RNGESUS|PRAY RNGESUS|INSANE|PET) DROP!|RARE REWARD!|GREAT CATCH!)\\s*(.+)$");
    private static final Pattern REWARDS = Pattern.compile(
            "^\\s*(?:(?:WOOD|GOLD|DIAMOND|EMERALD|OBSIDIAN|BEDROCK|PAID|FREE) CHEST REWARDS|\\w+ CORPSE LOOT!|CRYSTAL NUCLEUS LOOT BUNDLE).*");
    private static final Pattern SLAYER_TYPE = Pattern.compile(
            "^\\s*» (?:Slay|Spawn).*?(Zombies|Spiders|Wolves|Endermen|Blazes)");
    private static final Pattern FLOOR = Pattern.compile(
            "^(?!.*: ).*entered (?:MM )?(?:Master Mode )?The Catacombs, Floor ([IVX]+)!");

    public static String clean(String s) { return s.replaceAll("§.", ""); }

    /** Item name of a drop announcement, or null. */
    public static String drop(String line) {
        Matcher m = DROP.matcher(clean(line));
        if (!m.matches()) return null;
        String s = m.group(1)
                .replaceAll("\\s*\\([^()]*(?:Magic Find|Pet Luck)[^()]*\\)", "")
                .replaceAll("^You dug out an? ", "")
                .replaceAll("!+$", "").trim();
        if (s.startsWith("(") && s.endsWith(")")) s = s.substring(1, s.length() - 1);
        s = s.replaceAll("^\\d+x ", "");
        if (s.startsWith("Enchanted Book (")) s = s.substring(16, s.length() - 1);
        return s.trim();
    }

    public static boolean rewardHeader(String line) { return REWARDS.matcher(clean(line)).matches(); }

    /** Item name of an indented line inside a reward block, or null. */
    public static String rewardLine(String line) {
        String c = clean(line);
        if (!c.startsWith("  ")) return null;
        String s = c.trim().replaceAll("\\s+x[\\d,]+$", "").replaceAll("^[\\d,]+x ", "");
        if (s.startsWith("Enchanted Book (")) s = s.substring(16, s.length() - 1);
        return s;
    }

    public static String slayerType(String line) {
        Matcher m = SLAYER_TYPE.matcher(clean(line));
        if (!m.find()) return null;
        return switch (m.group(1)) {
            case "Zombies" -> "revenant";
            case "Spiders" -> "tarantula";
            case "Wolves" -> "sven";
            case "Endermen" -> "voidgloom";
            default -> "inferno";
        };
    }

    public static String floor(String line) {
        Matcher m = FLOOR.matcher(clean(line));
        return m.find() ? Names.key(m.group(1)) : null;
    }

    /** "slayer", "dungeon", "kuudra", "dragon", "golem", "arachne", "pest", "diana", "nucleus", "corpse" or null. */
    public static String completion(String line) {
        String c = clean(line);
        String t = c.trim();
        // Player chat always contains ": " - ignore it so nobody can fake an event.
        if (t.contains(": ") && !t.startsWith("Team Score")) return null;
        if (t.startsWith("SLAYER QUEST COMPLETE!") || t.startsWith("NICE! SLAYER BOSS SLAIN!")) return "slayer";
        if (t.startsWith("Team Score:")) return "dungeon";
        if (t.startsWith("KUUDRA DOWN!")) return "kuudra";
        if (t.endsWith(" DRAGON DOWN!")) return "dragon";
        if (t.equals("END STONE PROTECTOR DOWN!")) return "golem";
        if (t.equals("ARACHNE DOWN!")) return "arachne";
        if (t.matches(".*for killing an? [A-Za-z ]+!$") && t.startsWith("You received")) return "pest";
        if (t.startsWith("You dug out a Griffin Burrow") || t.startsWith("You finished the Griffin burrow chain")) return "diana";
        if (t.startsWith("CRYSTAL NUCLEUS LOOT BUNDLE")) return "nucleus";
        if (t.matches("\\w+ CORPSE LOOT!.*")) return "corpse";
        return null;
    }

    private ChatParser() {}
}
