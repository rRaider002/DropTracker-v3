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
    private static final int ROW = 18, HEAD_ROW = 20, MOB_ROW = 30, SIDE = 128, HEAD = 62, FOOT = 28, CAT_H = 30,
            DROP_W = 150;
    private static final String[] FILTERS = {"All", "Missing", "Dropped"};
    private static final String[] SORTS = {"Sheet order", "Rarest first", "Most common first", "Item rarity",
            "Closest to drop", "Name A-Z"};
    private static final int C_TEXT = 0xFFEEEEF4, C_MUTED = 0xFF8C8CA0, C_DIM = 0xFF5A5A6E, C_BORDER = 0xFF33334A,
            C_ACCENT = 0xFFFFC832, C_ACCENT2 = 0xFFFF8A2A, C_GREEN = 0xFF5CFF7A, C_GROUP = 0xFFFF5A5A;

    // static: the menu remembers its state while the game is running
    private static String category, search = "";
    private static int filter;
    private static int sort;
    private boolean dropdown;
    private static double scroll;
    private static final Set<String> collapsed = new HashSet<>();

    /** Either a group header (drop == null) or a drop. */
    private record Line(String group, Drop drop, int top, int height) {}

    private final Tracker tracker = DropTrackerMod.tracker;
    private final Map<String, int[]> groupCount = new HashMap<>();
    private final Map<Object, Float> anim = new HashMap<>();
    private List<Line> lines = new ArrayList<>();
    private int contentHeight;
    private int px, py, pw, ph, mouseX, mouseY;
    private boolean draggingBar;
    private long opened, lastFrame;
    private float frame;

    public DropScreen() { super(Component.literal("Drop Tracker")); }

    // ---- layout ----
    private int listX() { return px + SIDE + 10; }
    private int listR() { return px + pw - 14; }
    private int listTop() { return py + HEAD; }
    private int listBottom() { return py + ph - FOOT; }
    private int barX() { return px + pw - 10; }
    private int toolY() { return py + 38; }
    private int footY() { return py + ph - 22; }
    private int dropX() { return listR() - DROP_W; }
    private int menuY() { return toolY() + 16; }
    private int menuRows() { return FILTERS.length + SORTS.length; }
    private int menuH() { return 4 + 12 + FILTERS.length * 13 + 6 + 12 + SORTS.length * 13 + 4; }
    private int optionY(int i) {
        return i < FILTERS.length ? menuY() + 16 + i * 13 : menuY() + 16 + FILTERS.length * 13 + 18 + (i - FILTERS.length) * 13;
    }

    private static String group(Drop d) { return d.category + "|" + d.source; }

    @Override
    protected void init() {
        pw = Math.min(width - 12, 640);
        ph = height - 12;
        px = (width - pw) / 2;
        py = 6;
        if (opened == 0) opened = System.currentTimeMillis();

        EditBox box = new EditBox(font, listX() + 2, toolY() + 1, Math.max(50, dropX() - 10 - listX()), 14, Component.literal("Search"));
        box.setHint(Component.literal("Search drops..."));
        box.setBordered(false);
        box.setValue(search);
        box.setResponder(s -> { search = s; scroll = 0; rebuild(); });
        addRenderableWidget(box);

        EditBox mf = new EditBox(font, px + 78, footY() + 4, 30, 10, Component.literal("Magic Find"));
        mf.setBordered(false);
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
        int y = 0;
        if (sort != 0) {
            Comparator<Drop> c = switch (sort) {
                case 1 -> Comparator.comparingDouble(d -> tracker.rate(d) == null ? 1000 : tracker.rate(d));
                case 2 -> Comparator.comparingDouble(d -> tracker.rate(d) == null ? -1 : -tracker.rate(d));
                case 3 -> Comparator.<Drop>comparingInt(d -> -Icons.tier(d))
                        .thenComparingDouble(d -> tracker.rate(d) == null ? 1000 : tracker.rate(d));
                case 4 -> Comparator.comparingDouble(d -> tracker.progress(d) == null ? 1 : -tracker.progress(d));
                default -> Comparator.comparing(d -> d.name.toLowerCase(Locale.ROOT));
            };
            // sort inside each group, groups keep their sheet order
            Map<String, Integer> order = new HashMap<>();
            for (Drop d : shown) order.putIfAbsent(group(d), order.size());
            shown.sort(Comparator.<Drop>comparingInt(d -> order.get(group(d))).thenComparing(c));
        }
        {
            String last = null;
            for (Drop d : shown) {
                String g = group(d);
                if (!g.equals(last)) {
                    int h = Mobs.has(d.source) ? MOB_ROW : HEAD_ROW;
                    if (last != null) y += 4;
                    lines.add(new Line(g, null, y, h));
                    y += h;
                    last = g;
                }
                if (!collapsed.contains(g)) { lines.add(new Line(g, d, y, ROW)); y += ROW; }
            }
        }
        contentHeight = y;
    }

    private double maxScroll() { return Math.max(0, contentHeight - (listBottom() - listTop())); }

    private List<String> categories() {
        List<String> cats = new ArrayList<>(tracker.categories());
        cats.add(0, null);
        return cats;
    }

    /** Smoothly moves a value towards target (used for hover animations). */
    private float ease(Object key, boolean on, float speed) {
        float v = anim.getOrDefault(key, 0f);
        v += ((on ? 1 : 0) - v) * Math.min(1, frame * speed);
        anim.put(key, v);
        return v;
    }

    private static int alpha(int color, float a) {
        int al = (int) (((color >>> 24) & 0xFF) * Math.max(0, Math.min(1, a)));
        return (al << 24) | (color & 0xFFFFFF);
    }

    private static int lerp(int a, int b, float t) {
        int r = 0;
        for (int s = 0; s <= 24; s += 8) {
            int ca = (a >>> s) & 0xFF, cb = (b >>> s) & 0xFF;
            r |= ((int) (ca + (cb - ca) * t) & 0xFF) << s;
        }
        return r;
    }

    /** Horizontal gradient (the vanilla one is vertical only). */
    private static void hgrad(GuiGraphicsExtractor g, int x1, int y1, int x2, int y2, int c1, int c2) {
        int w = Math.max(1, x2 - x1);
        for (int x = x1; x < x2; x += 2) g.fill(x, y1, Math.min(x + 2, x2), y2, lerp(c1, c2, (float) (x - x1) / w));
    }

    // ---- drawing ----
    @Override
    public void extractRenderState(GuiGraphicsExtractor g, int mouseX, int mouseY, float delta) {
        long now = System.currentTimeMillis();
        frame = lastFrame == 0 ? 0.016f : Math.min(0.1f, (now - lastFrame) / 1000f);
        lastFrame = now;
        this.mouseX = mouseX;
        this.mouseY = mouseY;
        scroll = Math.max(0, Math.min(scroll, maxScroll()));
        float open = Math.min(1, (now - opened) / 200f);

        // backdrop + panel
        g.fill(0, 0, width, height, alpha(0xB0000000, open));
        g.fillGradient(px, py, px + pw, py + ph, 0xF61B1B26, 0xF60C0C12);
        g.outline(px, py, pw, ph, C_BORDER);
        hgrad(g, px + 1, py, px + pw - 1, py + 1, C_ACCENT, C_ACCENT2);

        header(g, now);
        sidebar(g);
        toolbar(g);
        Drop hovered = list(g, now);
        scrollbar(g);
        footer(g);

        super.extractRenderState(g, mouseX, mouseY, delta);
        if (dropdown) dropdownMenu(g);
        else if (hovered != null) tooltip(g, hovered);
    }

    private void header(GuiGraphicsExtractor g, long now) {
        int done = tracker.done(null), total = tracker.total(null);
        double share = total == 0 ? 0 : (double) done / total;
        g.fakeItem(Icons.group("All", null), px + 10, py + 8);
        g.text(font, "§l✦ SKYBLOCK DROP TRACKER", px + 30, py + 9, C_ACCENT, true);
        g.text(font, "Hunt every rare drop", px + 30, py + 19, C_DIM, false);
        String pct = String.format(Locale.US, "%.1f%%", share * 100);
        String cnt = done + " / " + total + " dropped";
        g.text(font, "§l" + pct, px + pw - 12 - font.width("§l" + pct), py + 9, C_TEXT, true);
        g.text(font, cnt, px + pw - 12 - font.width(cnt), py + 19, C_MUTED, false);

        int bx = px + 10, by = py + 30, bw = pw - 20;
        g.fill(bx, by, bx + bw, by + 4, 0xFF24242F);
        int fill = (int) Math.round(bw * share);
        if (fill > 0) {
            hgrad(g, bx, by, bx + fill, by + 4, 0xFF2FBF55, C_GREEN);
            // shine sweeping over the bar
            int sx = bx + (int) ((now % 2400) / 2400.0 * (bw + 60)) - 30;
            int s1 = Math.max(bx, sx), s2 = Math.min(bx + fill, sx + 30);
            if (s2 > s1) g.fill(s1, by, s2, by + 4, 0x50FFFFFF);
        }
    }

    private void sidebar(GuiGraphicsExtractor g) {
        g.fill(px + 1, listTop() - 4, px + SIDE + 4, listBottom(), 0x40000000);
        g.fill(px + SIDE + 4, listTop() - 4, px + SIDE + 5, listBottom(), C_BORDER);
        int y = listTop();
        for (String c : categories()) {
            boolean active = c == null ? category == null : c.equals(category);
            boolean hover = in(mouseX, mouseY, px + 4, y, SIDE - 2, CAT_H - 2);
            float h = ease("cat" + c, hover || active, 14);
            int x = px + 6 + (int) (3 * h);
            if (active) hgrad(g, px + 4, y, px + SIDE + 2, y + CAT_H - 2, 0x60FFC832, 0x00FFC832);
            else if (h > 0.01) g.fill(px + 4, y, px + SIDE + 2, y + CAT_H - 2, alpha(0x30FFFFFF, h));
            if (active) g.fill(px + 4, y, px + 6, y + CAT_H - 2, C_ACCENT);

            int d = tracker.done(c), t = tracker.total(c);
            g.fakeItem(Icons.group(c == null ? "All" : c, null), x, y + 6);
            g.text(font, c == null ? "All drops" : c, x + 20, y + 6, active ? C_ACCENT : lerp(0xFFB8B8C8, C_TEXT, h), true);
            String n = d + "/" + t;
            g.text(font, n, px + SIDE - font.width(n), y + 6, d == t ? C_ACCENT : C_MUTED, false);
            int bw = px + SIDE - (x + 20);
            g.fill(x + 20, y + 18, x + 20 + bw, y + 20, 0xFF24242F);
            if (t > 0 && d > 0) hgrad(g, x + 20, y + 18, x + 20 + bw * d / t, y + 20, 0xFF2FBF55, d == t ? C_ACCENT : C_GREEN);
            y += CAT_H;
        }
    }

    private void toolbar(GuiGraphicsExtractor g) {
        int sx = listX(), sw = dropX() - 6 - listX();
        boolean focus = in(mouseX, mouseY, sx, toolY() - 2, sw, 16) || !search.isEmpty();
        g.fill(sx, toolY() - 2, sx + sw, toolY() + 14, 0xFF101018);
        g.outline(sx, toolY() - 2, sw, 16, focus ? 0xFF7070A0 : C_BORDER);
        String label = "☰ " + FILTERS[filter] + " · " + SORTS[sort];
        label = font.plainSubstrByWidth(label, DROP_W - 18);
        button(g, dropX(), toolY() - 2, DROP_W, "", dropdown || filter != 0 || sort != 0, "drop");
        g.text(font, label, dropX() + 6, toolY() + 2, C_TEXT, true);
        g.text(font, dropdown ? "▲" : "▼", dropX() + DROP_W - 11, toolY() + 2, C_TEXT, false);
    }

    private void dropdownMenu(GuiGraphicsExtractor g) {
        int x = dropX(), y = menuY(), w = DROP_W, h = menuH();
        g.fill(x + 3, y + 3, x + w + 3, y + h + 3, 0x80000000);
        g.fillGradient(x, y, x + w, y + h, 0xFA20202C, 0xFA14141C);
        g.outline(x, y, w, h, C_ACCENT);
        g.text(font, "§lSHOW", x + 8, y + 5, C_DIM, false);
        g.text(font, "§lSORT BY", x + 8, menuY() + 16 + FILTERS.length * 13 + 6, C_DIM, false);
        for (int i = 0; i < menuRows(); i++) {
            int oy = optionY(i);
            boolean sel = i < FILTERS.length ? filter == i : sort == i - FILTERS.length;
            boolean over = in(mouseX, mouseY, x + 2, oy, w - 4, 13);
            float h2 = ease("opt" + i, over, 18);
            if (h2 > 0.01) g.fill(x + 2, oy, x + w - 2, oy + 13, alpha(0x40FFFFFF, h2));
            if (sel) g.fill(x + 2, oy + 2, x + 4, oy + 11, C_ACCENT);
            String text = i < FILTERS.length ? FILTERS[i] : SORTS[i - FILTERS.length];
            g.text(font, (sel ? "● " : "○ ") + text, x + 8, oy + 3, sel ? C_ACCENT : C_TEXT, false);
        }
    }

    private Drop list(GuiGraphicsExtractor g, long now) {
        int lx = listX(), lr = listR(), top = listTop(), bot = listBottom();
        Drop grind = tracker.grind(), hovered = null;
        if (lines.isEmpty()) {
            String s = "No drops found";
            g.text(font, "§l" + s, lx + (lr - lx - font.width("§l" + s)) / 2, top + 30, C_MUTED, true);
            String t = "Try another search or filter";
            g.text(font, t, lx + (lr - lx - font.width(t)) / 2, top + 42, C_DIM, false);
            return null;
        }
        g.enableScissor(lx, top, lr, bot);
        for (Line line : lines) {
            int ly = top + line.top() - (int) scroll, lh = line.height();
            if (ly + lh < top || ly > bot) continue;
            boolean over = !dropdown && mouseX >= lx && mouseX < lr && mouseY >= Math.max(ly, top) && mouseY < Math.min(ly + lh, bot);
            float h = ease(line.drop() == null ? line.group() : line.drop(), over, 16);

            if (line.drop() == null) {
                groupHeader(g, line, lx, lr, ly, lh, h, over);
                continue;
            }

            Drop d = line.drop();
            if (over) hovered = d;
            boolean isGrind = d == grind;
            Double rate = tracker.rate(d);
            int rc = HudWidget.rateColor(rate);
            int count = tracker.count(d);

            if (isGrind) {
                float pulse = 0.55f + 0.45f * (float) Math.sin(now / 300.0);
                hgrad(g, lx, ly, lr, ly + lh, 0x50FFC832, 0x10FFC832);
                g.outline(lx, ly, lr - lx, lh, alpha(C_ACCENT, pulse));
            } else if (h > 0.01) {
                hgrad(g, lx, ly, lr, ly + lh, alpha(0x38FFFFFF, h), alpha(0x08FFFFFF, h));
            }
            g.fill(lx, ly + 2, lx + 2, ly + lh - 2, count > 0 ? C_GREEN : rc);

            // checkbox
            boolean boxOver = over && mouseX < lx + 20;
            int bx = lx + 7, by = ly + 4;
            g.fill(bx, by, bx + 10, by + 10, count > 0 ? 0xFF1E5A2C : 0xFF16161E);
            g.outline(bx, by, 10, 10, count > 0 ? C_GREEN : boxOver ? C_TEXT : 0xFF55556A);
            if (count > 0) g.text(font, "✔", bx + 2, by + 1, C_GREEN, false);

            g.fakeItem(Icons.icon(d), lx + 22, ly + 1);

            // rate pill
            String r = rate == null ? "varies" : HudWidget.percent(rate);
            int rw = font.width(r) + 8, rx = lr - 6 - rw;
            g.fill(rx, ly + 3, rx + rw, ly + lh - 3, alpha(rc, 0.16f));
            g.outline(rx, ly + 3, rw, lh - 6, alpha(rc, 0.45f));
            g.text(font, r, rx + 4, ly + 5, rc, true);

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
            int mx = rx - (meta.isEmpty() ? 0 : 8 + font.width(meta));
            if (!meta.isEmpty()) g.text(font, meta, mx, ly + 5, metaColor, false);

            String name = d.name + (count > 1 ? " §8x" + count : "");
            name = font.plainSubstrByWidth(name, mx - 8 - (lx + 42));
            int nameColor = count > 0 ? C_GREEN : isGrind ? C_ACCENT : lerp(0xFFD8D8E4, 0xFFFFFFFF, h);
            g.text(font, name, lx + 42 + (int) (2 * h), ly + 5, nameColor, true);
        }
        g.disableScissor();

        // fade at top and bottom of the list
        g.fillGradient(lx, top, lr, top + 6, 0xA0101016, 0x00101016);
        g.fillGradient(lx, bot - 6, lr, bot, 0x00101016, 0xA0101016);
        return hovered;
    }

    private void groupHeader(GuiGraphicsExtractor g, Line line, int lx, int lr, int ly, int lh, float h, boolean over) {
        int[] c = groupCount.get(line.group());
        String[] parts = line.group().split("\\|", 2);
        boolean complete = c[0] == c[1];
        int col = complete ? C_ACCENT : C_GROUP;
        hgrad(g, lx, ly, lr, ly + lh, alpha(col, 0.22f + 0.12f * h), alpha(col, 0.02f));
        g.fill(lx, ly, lx + 2, ly + lh, col);
        g.fill(lx, ly + lh - 1, lr, ly + lh, alpha(col, 0.35f));

        int ix = lx + 8;
        if (Mobs.has(parts[1])) {
            g.fill(ix, ly + 2, ix + 26, ly + lh - 2, 0x40000000);
            g.outline(ix, ly + 2, 26, lh - 4, alpha(col, 0.5f));
            if (!Mobs.draw(g, parts[1], ix + 1, ly + 3, ix + 25, ly + lh - 3, mouseX, mouseY, over))
                g.fakeItem(Icons.group(parts[0], parts[1]), ix + 5, ly + (lh - 16) / 2);
            ix += 32;
        } else {
            g.fakeItem(Icons.group(parts[0], parts[1]), ix, ly + (lh - 16) / 2);
            ix += 20;
        }
        int ty = ly + (lh - 8) / 2;
        boolean showCat = category == null && !parts[0].equals(parts[1]);
        g.text(font, "§l" + parts[1].toUpperCase(Locale.ROOT), ix, ty, col, true);
        if (showCat) g.text(font, parts[0], ix + font.width("§l" + parts[1].toUpperCase(Locale.ROOT)) + 6, ty, C_DIM, false);

        String n = c[0] + " / " + c[1];
        int nw = font.width(n) + 10, nx = lr - 22 - nw;
        g.fill(nx, ty - 3, nx + nw, ty + 10, complete ? 0x60FFC832 : 0x50000000);
        g.outline(nx, ty - 3, nw, 13, alpha(col, 0.6f));
        g.text(font, n, nx + 5, ty, complete ? C_ACCENT : C_TEXT, false);
        g.text(font, collapsed.contains(line.group()) ? "▶" : "▼", lr - 14, ty, lerp(C_MUTED, C_TEXT, h), false);
    }

    private void scrollbar(GuiGraphicsExtractor g) {
        double max = maxScroll();
        if (max <= 0) return;
        int top = listTop(), bot = listBottom(), track = bot - top;
        int thumb = Math.max(20, (int) ((double) track * track / Math.max(1, contentHeight)));
        int ty = top + (int) ((track - thumb) * scroll / max);
        float h = ease("bar", draggingBar || in(mouseX, mouseY, barX() - 3, top, 9, track), 14);
        g.fill(barX(), top, barX() + 3, bot, 0xFF1C1C26);
        g.fill(barX(), ty, barX() + 3, ty + thumb, lerp(0xFF55556E, C_ACCENT, h));
    }

    private void footer(GuiGraphicsExtractor g) {
        g.fill(px + 1, py + ph - FOOT, px + pw - 1, py + ph - FOOT + 1, C_BORDER);
        g.fill(px + 1, py + ph - FOOT + 1, px + pw - 1, py + ph - 1, 0x30000000);
        g.text(font, "✯ Magic Find", px + 10, footY() + 4, 0xFF55FFFF, true);
        boolean mfOver = in(mouseX, mouseY, px + 74, footY(), 38, 16);
        g.fill(px + 74, footY(), px + 112, footY() + 16, 0xFF101018);
        g.outline(px + 74, footY(), 38, 16, mfOver ? 0xFF7070A0 : C_BORDER);
        button(g, px + 118, footY(), 66, "⇱ Move HUD", false, "move");
        button(g, px + 188, footY(), 62, "⚙ Settings", false, "cfg");
        String help = "Box: tick · Name: grind · Right-click: +1 drop";
        int room = px + pw - 10 - (px + 258);
        if (room > 30) {
            String s = font.plainSubstrByWidth(help, room);
            g.text(font, s, px + pw - 10 - font.width(s), footY() + 4, C_DIM, false);
        }
    }

    private void tooltip(GuiGraphicsExtractor g, Drop d) {
        List<String> text = new ArrayList<>();
        Double rate = tracker.rate(d), chance = tracker.chance(d), progress = tracker.progress(d);
        int count = tracker.count(d);
        text.add(HudWidget.rateCode(rate) + "§l" + d.name);
        text.add("§8" + d.category + " › " + d.source);
        text.add("");
        text.add("§7Drop rate: " + HudWidget.rateCode(rate) + (rate == null ? "varies" : HudWidget.percent(rate)));
        if (chance != null && !chance.equals(rate)) text.add("§7With Magic Find: §b" + HudWidget.percent(chance));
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
        text.add("§e▶ Click to grind this drop");

        int w = 0;
        for (String s : text) w = Math.max(w, font.width(s));
        int h = text.size() * 10;
        int x = Math.min(mouseX + 14, width - w - 10);
        int y = Math.max(6, Math.min(mouseY + 12, height - h - 10));
        int rc = HudWidget.rateColor(rate);
        g.fillGradient(x - 6, y - 6, x + w + 6, y + h + 4, 0xF4140C1E, 0xF40A0810);
        g.outline(x - 6, y - 6, w + 12, h + 10, alpha(rc, 0.8f));
        g.fill(x - 6, y - 6, x + w + 6, y - 5, rc);
        g.fakeItem(Icons.icon(d), x + w - 16, y - 2);
        for (int i = 0; i < text.size(); i++) {
            String s = text.get(i);
            if (i == 0) s = font.plainSubstrByWidth(s, w - 20);
            g.text(font, s, x, y + i * 10, C_TEXT, true);
        }
    }

    private void button(GuiGraphicsExtractor g, int x, int y, int w, String label, boolean active, String key) {
        boolean hover = in(mouseX, mouseY, x, y, w, 16);
        float h = ease("btn" + key, hover, 16);
        if (active) g.fillGradient(x, y, x + w, y + 16, 0xFF2E8A40, 0xFF1C5A2A);
        else g.fillGradient(x, y, x + w, y + 16, lerp(0xFF262632, 0xFF3A3A50, h), lerp(0xFF1A1A24, 0xFF2A2A3A, h));
        g.outline(x, y, w, 16, active ? lerp(0xFF4FD35F, 0xFF9CFFAC, h) : lerp(C_BORDER, 0xFF9090B0, h));
        g.text(font, label, x + (w - font.width(label)) / 2, y + 4, C_TEXT, true);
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

        if (in(mx, my, dropX(), toolY() - 2, DROP_W, 16)) { dropdown = !dropdown; return true; }
        if (dropdown) {
            for (int i = 0; i < menuRows(); i++) {
                if (!in(mx, my, dropX() + 2, optionY(i), DROP_W - 4, 13)) continue;
                if (i < FILTERS.length) filter = i;
                else sort = i - FILTERS.length;
                scroll = 0;
                rebuild();
                return true;
            }
            dropdown = false;
            if (in(mx, my, dropX(), menuY(), DROP_W, menuH())) return true;
            return true;
        }

        int y = listTop();
        for (String c : categories()) {
            if (in(mx, my, px + 4, y, SIDE - 2, CAT_H - 2)) { category = c; scroll = 0; rebuild(); return true; }
            y += CAT_H;
        }

        if (in(mx, my, px + 118, footY(), 66, 16)) { minecraft.gui.setScreen(new MoveHudScreen(this)); return true; }
        if (in(mx, my, px + 188, footY(), 62, 16)) { minecraft.gui.setScreen(new ConfigScreen(this)); return true; }
        if (maxScroll() > 0 && in(mx, my, barX() - 3, listTop(), 9, listBottom() - listTop())) {
            draggingBar = true;
            scrollTo(my);
            return true;
        }

        if (in(mx, my, listX(), listTop(), listR() - listX(), listBottom() - listTop())) {
            double cy = my - listTop() + scroll;
            for (Line line : lines) {
                if (cy < line.top() || cy >= line.top() + line.height()) continue;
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
