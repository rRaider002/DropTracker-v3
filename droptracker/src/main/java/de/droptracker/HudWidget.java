package de.droptracker;

import de.droptracker.core.Drop;
import de.droptracker.core.Tracker;
import java.util.Locale;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;

public final class HudWidget {
    public static final int WIDTH = 172;
    private static final int ACCENT = 0xFFFFC832, TEXT = 0xFFEEEEEE, MUTED = 0xFF8C8C9C, LINE = 0xFF2E2E40;

    /** Shown in the HUD editor when no drop is selected, so the full size can be placed. */
    public static Drop preview;

    public static String percent(double v) {
        String s = String.format(Locale.US, v >= 10 ? "%.1f" : v >= 0.01 ? "%.3f" : "%.6f", v);
        if (s.contains(".")) s = s.replaceAll("0+$", "").replaceAll("\\.$", "");
        return s + "%";
    }

    public static int rateColor(Double r) {
        if (r == null) return MUTED;
        if (r < 0.05) return 0xFFFF5555;
        if (r < 0.5) return 0xFFFFAA00;
        if (r < 5) return 0xFFD27DFF;
        return 0xFF6FC3FF;
    }

    public static String rateCode(Double r) {
        if (r == null) return "§7";
        if (r < 0.05) return "§c";
        if (r < 0.5) return "§6";
        if (r < 5) return "§d";
        return "§b";
    }

    public static int oddsColor(double p) {
        return p < 100 ? 0xFF55FF55 : p < 200 ? 0xFFFFFF55 : 0xFFFF5555;
    }

    private static Drop shown() {
        Drop d = DropTrackerMod.tracker.grind();
        return d != null ? d : preview;
    }

    public static boolean visible() {
        var s = DropTrackerMod.tracker.state;
        return shown() != null || (s.hudTotal && !s.hudHideNoGrind);
    }

    private static int topHeight() { return DropTrackerMod.tracker.state.hudTotal ? 36 : 0; }

    /** Unscaled height. */
    public static int height() {
        int h = topHeight();
        if (shown() != null) h += 68;
        return Math.max(h, 12);
    }

    public static void draw(GuiGraphicsExtractor g, Font font) {
        Tracker t = DropTrackerMod.tracker;
        var s = t.state;
        Drop d = shown();
        int h = height();
        int bg = (Math.round(s.hudOpacity * 2.55f) << 24) | 0x101016;
        var pose = g.pose();
        pose.pushMatrix();
        pose.translate(s.hudX, s.hudY);
        pose.scale((float) s.hudScale, (float) s.hudScale);

        g.fill(0, 0, WIDTH, h, bg);
        if (s.hudOpacity > 0) g.outline(0, 0, WIDTH, h, LINE);
        g.fill(0, 0, 2, h, ACCENT);

        int y = 0;
        if (s.hudTotal) {
            int done = t.done(null), total = t.total(null);
            double share = total == 0 ? 0 : (double) done / total;
            String pct = String.format(Locale.US, "%.1f%%", share * 100);
            g.text(font, "§lDrop Tracker", 7, 6, ACCENT, true);
            g.text(font, pct, WIDTH - 6 - font.width(pct), 6, TEXT, true);
            bar(g, 7, 18, WIDTH - 13, 2, share, 0xFF55FF55);
            g.text(font, done + " / " + total + " dropped", 7, 24, MUTED, true);
            y = 36;
        }

        if (d != null) {
            if (y > 0) g.fill(7, y, WIDTH - 6, y + 1, LINE);
            Double rate = t.rate(d), chance = t.chance(d), progress = t.progress(d);
            int nx = 7;
            if (s.hudIcons) {
                g.fakeItem(Icons.icon(d), 7, y + 5);
                g.fakeItem(Icons.group(d.category, d.source), WIDTH - 23, y + 4);
                nx = 27;
            }
            int room = WIDTH - nx - (s.hudIcons ? 26 : 6);
            g.text(font, "§l" + font.plainSubstrByWidth(d.name, room), nx, y + 5, rateColor(rate), true);
            g.text(font, font.plainSubstrByWidth(d.source, room), nx, y + 15, MUTED, true);

            row(g, font, y + 27, "Chance", chance == null ? "varies" : percent(chance), rateColor(rate));
            int count = t.count(d);
            if (progress != null) {
                int oc = oddsColor(progress);
                long expected = Math.max(1, Math.round(100 / chance));
                row(g, font, y + 38, "Odds", t.attempts(d) + "/" + expected + String.format(Locale.US, "  (%.0f%%)", progress), oc);
                bar(g, 7, y + 61, WIDTH - 13, 3, Math.min(1, progress / 100), oc);
            } else {
                row(g, font, y + 38, "Odds", t.attempts(d) + "/?", MUTED);
                bar(g, 7, y + 61, WIDTH - 13, 3, 0, MUTED);
            }
            row(g, font, y + 49, "Dropped", count + "x", count > 0 ? 0xFF55FF55 : TEXT);
        } else if (!s.hudTotal) {
            g.text(font, "No drop selected", 7, 2, MUTED, true);
        }
        pose.popMatrix();
    }

    private static void row(GuiGraphicsExtractor g, Font font, int y, String label, String value, int color) {
        g.text(font, label, 7, y, MUTED, true);
        g.text(font, value, WIDTH - 6 - font.width(value), y, color, true);
    }

    private static void bar(GuiGraphicsExtractor g, int x, int y, int w, int h, double share, int color) {
        g.fill(x, y, x + w, y + h, 0xFF2A2A36);
        g.fill(x, y, x + (int) Math.round(w * Math.max(0, Math.min(1, share))), y + h, color);
    }

    private HudWidget() {}
}
