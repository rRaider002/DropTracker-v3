package de.droptracker;

import de.droptracker.core.Drop;
import de.droptracker.core.Tracker;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;

public class DropScreen extends Screen {
    private static final int ROW = 18, SIDE = 124, HEAD = 54, FOOT = 26, CAT_H = 28, BTN_W = 50, SORT_W = 74;
    private static final String[] FILTERS = {"All", "Missing", "Dropped"};
    private static final int C_BACK = 0xA0000000, C_PANEL = 0xF2141419, C_SIDE = 0xFF1A1A22, C_BORDER = 0xFF34344A,
            C_ACCENT = 0xFFFFC832, C_TEXT = 0xFFEEEEEE, C_MUTED = 0xFF8C8C9C, C_GREEN = 0xFF55FF55,
            C_GROUP = 0xFFFF5555, C_HOVER = 0xFF252533, C_GRIND = 0xFF3A3018;

    // static: the menu remembers its state while the game is running
    private static String category, search = "";
    private static int filter;
    private static boolean rarestFirst;
    private static double scroll;
    private static final Set<String> collapsed = new HashSet<>();

    /** Either a group header (drop == null) or a drop. */
    private record Line(String group, Drop drop) {}

    private final Tracker tracker = DropTrackerMod.tracker;
    private final Map<String, int[]> groupCount = new HashMap<>();
    private List<Line> lines = new ArrayList<>();
    private int px, py, pw, ph, mouseX, mouseY;
    private boolean draggingBar;

    public DropScreen() { super(Component.literal("Drop Tracker")); }

    // ---- layout ----
    private int listX() { return px + SIDE + 8; }
    private int listR() { return px + pw - 14; }
    private int listTop() { return py + HEAD; }
    private int listBottom() { return py + ph - FOOT; }
    private int barX() { return px + pw - 10; }
    private int toolY() { return py + 30; }
    private int footY() { return py + ph - 21; }
    private int sortX() { return listR() - SORT_W; }
    private int filterX(int i) { return sortX() - 6 - (FILTERS.length - i) * (BTN_W + 2); }

    private static String group(Drop d) { return d.category + "|" + d.source; }

    @Override
    protected void init() {
        pw = Math.min(width - 16, 600);
        ph = height - 16;
        px = (width - pw) / 2;
        py = 8;

        EditBox box = new EditBox(font, listX(), toolY(), Math.max(50, filterX(0) - 6 - listX()), 16, Component.literal("Search"));
        box.setHint(Component.literal("Search drops..."));
        box.setValue(search);
        box.setResponder(s -> { search = s; scroll = 0; rebuild(); });
        addRenderableWidget(box);

        EditBox mf = new EditBox(font, px + 66, footY(), 40, 16, Component.literal("Magic Find"));
        double value = tracker.state.magicFind;
        mf.setValue(value == Math.floor(value) ? String.valueOf((int) value) : String.valueOf(value));
        mf.setResponder(s -> {
            try {
                double v = s.isBlank() ? 0 : Double.parseDouble(s.replace(',', '.'));
                if (v >= 0 && v <= 500) { tracker.state.magicFind = v; DropTrackerMod.changed(); }
            } catch (NumberFormatException ignored) { }
        });
        addRenderableWidget(mf);
        rebuild();
    }

    private void rebuild() {
        groupCount.clear();
        for (Drop d : tracker.all) {
            int[] c = groupCount.computeIfAbsent(group(d), k -> new int[2]);
            c[1]++;
            if (tracker.count(d) > 0) c[0]++;
        }
        List<Drop> shown = new ArrayList<>();
        String q = search.toLowerCase(Locale.ROOT);
        for (Drop d : tracker.all) {
            if (category != null && !d.category.equals(category)) continue;
            if (filter == 1 && tracker.count(d) > 0 || filter == 2 && tracker.count(d) == 0) continue;
            if (!(d.name + " " + d.source).toLowerCase(Locale.ROOT).contains(q)) continue;
            shown.add(d);
        }
        lines = new ArrayList<>();
        if (rarestFirst) {
            shown.sort(Comparator.comparingDouble(d -> tracker.rate(d) == null ? 1000 : tracker.rate(d)));
            for (Drop d : shown) lines.add(new Line(null, d));
            return;
        }
        String last = null;
        for (Drop d : shown) {
            String g = group(d);
            if (!g.equals(last)) { lines.add(new Line(g, null)); last = g; }
            if (!collapsed.contains(g)) lines.add(new Line(g, d));
        }
    }

    private double maxScroll() { return Math.max(0, lines.size() * ROW - (listBottom() - listTop())); }

    private List<String> categories() {
        List<String> cats = new ArrayList<>(tracker.categories());
        cats.add(0, null);
        return cats;
    }

    // ---- drawing ----
    @Override
    public void extractRenderState(GuiGraphicsExtractor g, int mouseX, int mouseY, float delta) {
        this.mouseX = mouseX;
        this.mouseY = mouseY;
        scroll = Math.max(0, Math.min(scroll, maxScroll()));

        g.fill(0, 0, width, height, C_BACK);
        g.fill(px, py, px + pw, py + ph, C_PANEL);
        g.outline(px, py, pw, ph, C_BORDER);

        // header
        int done = tracker.done(null), total = tracker.total(null);
        double share = total == 0 ? 0 : (double) done / total;
        g.text(font, "§lSKYBLOCK DROP TRACKER", px + 10, py + 8, C_ACCENT, true);
        String sum = done + " / " + total + " dropped   " + String.format(Locale.US, "%.1f%%", share * 100);
        g.text(font, sum, px + pw - 10 - font.width(sum), py + 8, C_TEXT, true);
        bar(g, px + 10, py + 20, pw - 20, 2, share, C_GREEN);

        sidebar(g);

        for (int i = 0; i < FILTERS.length; i++) button(g, filterX(i), toolY(), BTN_W, FILTERS[i], filter == i);
        button(g, sortX(), toolY(), SORT_W, rarestFirst ? "Rarest first" : "Sheet order", true);

        Drop hovered = list(g);
        scrollbar(g);
        footer(g);

        super.extractRenderState(g, mouseX, mouseY, delta);
        if (hovered != null) tooltip(g, hovered);
    }

    private void sidebar(GuiGraphicsExtractor g) {
        g.fill(px + 1, py + 26, px + SIDE + 2, listBottom(), C_SIDE);
        g.text(font, "Categories", px + 8, toolY() + 4, C_MUTED, false);
        int y = listTop();
        for (String c : categories()) {
            boolean active = c == null ? category == null : c.equals(category);
            boolean hover = in(mouseX, mouseY, px + 4, y, SIDE - 4, CAT_H - 2);
            if (active || hover) g.fill(px + 4, y, px + SIDE, y + CAT_H - 2, active ? 0xFF2C2C3C : C_HOVER);
            if (active) g.fill(px + 4, y, px + 6, y + CAT_H - 2, C_ACCENT);
            int d = tracker.done(c), t = tracker.total(c);
            g.fakeItem(Icons.group(c == null ? "All" : c, null), px + 9, y + 4);
            g.text(font, c == null ? "All drops" : c, px + 28, y + 4, active ? C_TEXT : 0xFFC8C8D0, true);
            String n = d + "/" + t;
            g.text(font, n, px + SIDE - 4 - font.width(n), y + 4, C_MUTED, false);
            bar(g, px + 28, y + 17, SIDE - 34, 2, t == 0 ? 0 : (double) d / t, d == t ? C_ACCENT : C_GREEN);
            y += CAT_H;
        }
    }

    private Drop list(GuiGraphicsExtractor g) {
        int lx = listX(), lr = listR(), top = listTop(), bot = listBottom();
        Drop grind = tracker.grind(), hovered = null;
        if (lines.isEmpty()) {
            String s = "No drops found";
            g.text(font, s, lx + (lr - lx - font.width(s)) / 2, top + 20, C_MUTED, false);
            return null;
        }
        g.enableScissor(lx, top, lr, bot);
        for (int i = 0; i < lines.size(); i++) {
            int ly = top + i * ROW - (int) scroll;
            if (ly + ROW < top || ly > bot) continue;
            Line line = lines.get(i);
            boolean over = mouseX >= lx && mouseX < lr && mouseY >= Math.max(ly, top) && mouseY < Math.min(ly + ROW, bot);

            if (line.drop() == null) {
                int[] c = groupCount.get(line.group());
                String[] parts = line.group().split("\\|", 2);
                String title = parts[1] + (category == null && !parts[0].equals(parts[1]) ? " §8· " + parts[0] : "");
                g.fill(lx, ly + 1, lr, ly + ROW, over ? 0xFF2C2030 : 0xFF201A24);
                g.fill(lx, ly + 1, lx + 2, ly + ROW, C_GROUP);
                g.text(font, collapsed.contains(line.group()) ? "▶" : "▼", lx + 6, ly + 6, C_GROUP, true);
                g.fakeItem(Icons.group(parts[0], parts[1]), lx + 16, ly + 1);
                g.text(font, "§l" + title, lx + 35, ly + 6, C_GROUP, true);
                String n = c[0] + "/" + c[1];
                g.text(font, n, lr - 6 - font.width(n), ly + 6, c[0] == c[1] ? C_ACCENT : C_MUTED, false);
                continue;
            }

            Drop d = line.drop();
            if (over) hovered = d;
            boolean isGrind = d == grind;
            if (isGrind) g.fill(lx, ly, lr, ly + ROW, C_GRIND);
            else if (over) g.fill(lx, ly, lr, ly + ROW, C_HOVER);
            if (isGrind) g.fill(lx, ly, lx + 2, ly + ROW, C_ACCENT);

            int count = tracker.count(d);
            boolean boxOver = over && mouseX < lx + 20;
            g.outline(lx + 8, ly + 5, 9, 9, boxOver ? C_TEXT : 0xFF6A6A7A);
            if (count > 0) g.fill(lx + 10, ly + 7, lx + 15, ly + 12, C_GREEN);
            g.fakeItem(Icons.icon(d), lx + 22, ly + 1);

            Double rate = tracker.rate(d);
            String r = rate == null ? "varies" : HudWidget.percent(rate);
            int rx = lr - 6 - font.width(r);
            g.text(font, r, rx, ly + 5, HudWidget.rateColor(rate), true);

            String meta = "";
            int metaColor = C_MUTED;
            Double progress = tracker.progress(d);
            if (isGrind && progress != null) {
                meta = tracker.attempts(d) + "/" + Math.max(1, Math.round(100 / tracker.chance(d)))
                        + String.format(Locale.US, " (%.0f%%)", progress);
                metaColor = HudWidget.oddsColor(progress);
            } else if (tracker.attempts(d) > 0) {
                meta = tracker.attempts(d) + " att";
            }
            int mx = rx - (meta.isEmpty() ? 0 : 10 + font.width(meta));
            if (!meta.isEmpty()) g.text(font, meta, mx, ly + 5, metaColor, false);

            String name = d.name + (count > 1 ? " x" + count : "");
            name = font.plainSubstrByWidth(name, mx - 8 - (lx + 42));
            int nameColor = count > 0 ? C_GREEN : isGrind ? C_ACCENT : C_TEXT;
            g.text(font, name, lx + 42, ly + 5, nameColor, true);
        }
        g.disableScissor();
        return hovered;
    }

    private void scrollbar(GuiGraphicsExtractor g) {
        double max = maxScroll();
        if (max <= 0) return;
        int top = listTop(), bot = listBottom(), track = bot - top;
        int thumb = Math.max(16, (int) ((double) track * track / (lines.size() * ROW)));
        int ty = top + (int) ((track - thumb) * scroll / max);
        boolean hover = draggingBar || in(mouseX, mouseY, barX() - 2, top, 7, track);
        g.fill(barX(), top, barX() + 3, bot, 0xFF22222C);
        g.fill(barX(), ty, barX() + 3, ty + thumb, hover ? 0xFFA0A0B8 : 0xFF5A5A70);
    }

    private void footer(GuiGraphicsExtractor g) {
        g.fill(px + 1, py + ph - FOOT, px + pw - 1, py + ph - FOOT + 1, C_BORDER);
        g.text(font, "Magic Find", px + 10, footY() + 4, C_MUTED, false);
        button(g, px + 112, footY(), 62, "Move HUD", false);
        button(g, px + 178, footY(), 56, "Settings", false);
        String help = "Box: tick · Name: grind · Right-click: +1 drop";
        int hx = px + 242, room = px + pw - 10 - hx;
        if (room > 30) {
            String s = font.plainSubstrByWidth(help, room);
            g.text(font, s, px + pw - 10 - font.width(s), footY() + 4, 0xFF6A6A7A, false);
        }
    }

    private void tooltip(GuiGraphicsExtractor g, Drop d) {
        List<String> text = new ArrayList<>();
        Double rate = tracker.rate(d), chance = tracker.chance(d), progress = tracker.progress(d);
        int count = tracker.count(d);
        text.add(HudWidget.rateCode(rate) + "§l" + d.name);
        text.add("§7" + d.category + " › " + d.source);
        text.add("");
        text.add("§7Drop rate: " + HudWidget.rateCode(rate) + (rate == null ? "varies" : HudWidget.percent(rate)));
        if (chance != null && !chance.equals(rate)) text.add("§7With Magic Find: §f" + HudWidget.percent(chance));
        if (chance != null) text.add("§7About §f1 in " + Math.max(1, Math.round(100 / chance)) + " §7attempts");
        if (d.oldRate != null) text.add("§8Before the rework: " + HudWidget.percent(d.oldRate));
        text.add("§7Attempts since last drop: §f" + tracker.attempts(d));
        if (progress != null) {
            String code = progress < 100 ? "§a" : progress < 200 ? "§e" : "§c";
            text.add("§7Odds: " + code + tracker.attempts(d) + "/" + Math.max(1, Math.round(100 / chance))
                    + String.format(Locale.US, " (%.0f%%)", progress));
        }
        text.add(count > 0 ? "§a✔ Dropped " + count + "x" : "§c✘ Not dropped yet");
        text.add("");
        text.add(d.trigger.equals("manual") ? "§eAttempts: count with J / K" : "§8Attempts are counted automatically");
        text.add("§eClick to grind this drop");

        int w = 0;
        for (String s : text) w = Math.max(w, font.width(s));
        int h = text.size() * 10;
        int x = Math.min(mouseX + 12, width - w - 8);
        int y = Math.max(4, Math.min(mouseY + 12, height - h - 8));
        g.fill(x - 4, y - 4, x + w + 4, y + h + 2, 0xF0100010);
        g.outline(x - 4, y - 4, w + 8, h + 6, 0xFF5000A0);
        for (int i = 0; i < text.size(); i++) g.text(font, text.get(i), x, y + i * 10, C_TEXT, true);
    }

    private void button(GuiGraphicsExtractor g, int x, int y, int w, String label, boolean active) {
        boolean hover = in(mouseX, mouseY, x, y, w, 16);
        g.fill(x, y, x + w, y + 16, active ? 0xFF1F5E2A : hover ? 0xFF34344A : 0xFF24242F);
        g.outline(x, y, w, 16, active ? 0xFF4FD35F : hover ? 0xFF8888A0 : C_BORDER);
        g.text(font, label, x + (w - font.width(label)) / 2, y + 4, C_TEXT, true);
    }

    private static void bar(GuiGraphicsExtractor g, int x, int y, int w, int h, double share, int color) {
        g.fill(x, y, x + w, y + h, 0xFF2A2A36);
        g.fill(x, y, x + (int) Math.round(w * Math.max(0, Math.min(1, share))), y + h, color);
    }

    private static boolean in(double mx, double my, int x, int y, int w, int h) {
        return mx >= x && mx < x + w && my >= y && my < y + h;
    }

    // ---- input ----
    private void scrollTo(double my) {
        int top = listTop(), track = listBottom() - top;
        scroll = Math.max(0, Math.min(1, (my - top) / track)) * maxScroll();
    }

    @Override
    public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
        double mx = event.x(), my = event.y();
        draggingBar = false;

        int y = listTop();
        for (String c : categories()) {
            if (in(mx, my, px + 4, y, SIDE - 4, CAT_H - 2)) { category = c; scroll = 0; rebuild(); return true; }
            y += CAT_H;
        }
        for (int i = 0; i < FILTERS.length; i++) {
            if (in(mx, my, filterX(i), toolY(), BTN_W, 16)) { filter = i; scroll = 0; rebuild(); return true; }
        }
        if (in(mx, my, sortX(), toolY(), SORT_W, 16)) { rarestFirst = !rarestFirst; scroll = 0; rebuild(); return true; }
        if (in(mx, my, px + 112, footY(), 62, 16)) { minecraft.gui.setScreen(new MoveHudScreen(this)); return true; }
        if (in(mx, my, px + 178, footY(), 56, 16)) { minecraft.gui.setScreen(new ConfigScreen(this)); return true; }
        if (maxScroll() > 0 && in(mx, my, barX() - 2, listTop(), 7, listBottom() - listTop())) {
            draggingBar = true;
            scrollTo(my);
            return true;
        }

        if (in(mx, my, listX(), listTop(), listR() - listX(), listBottom() - listTop())) {
            int i = (int) ((my - listTop() + scroll) / ROW);
            if (i >= 0 && i < lines.size()) {
                Line line = lines.get(i);
                Drop d = line.drop();
                if (d == null) {
                    if (!collapsed.remove(line.group())) collapsed.add(line.group());
                } else if (event.button() == 1) {
                    tracker.dropped(d, System.currentTimeMillis());
                } else if (mx < listX() + 20) {
                    tracker.tick(d, tracker.count(d) == 0);
                } else {
                    tracker.state.grind = d.id().equals(tracker.state.grind) ? "" : d.id();
                }
                DropTrackerMod.changed();
                rebuild();
                return true;
            }
        }
        return super.mouseClicked(event, doubleClick);
    }

    @Override
    public boolean mouseDragged(MouseButtonEvent event, double dragX, double dragY) {
        if (draggingBar) { scrollTo(event.y()); return true; }
        return super.mouseDragged(event, dragX, dragY);
    }

    @Override
    public boolean mouseScrolled(double x, double y, double scrollX, double scrollY) {
        scroll = Math.max(0, Math.min(maxScroll(), scroll - scrollY * ROW * 3));
        return true;
    }

    @Override
    public void removed() { DropTrackerMod.save(); }

    @Override
    public boolean isPauseScreen() { return false; }
}
