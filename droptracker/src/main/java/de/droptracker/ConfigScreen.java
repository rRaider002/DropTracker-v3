package de.droptracker;

import de.droptracker.core.Drop;
import de.droptracker.core.State;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;
import java.util.function.IntConsumer;
import java.util.function.IntSupplier;
import java.util.function.Supplier;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;

public class ConfigScreen extends Screen {
    private static final int ROW = 22, C_TEXT = 0xFFEEEEEE, C_MUTED = 0xFF8C8C9C, C_ACCENT = 0xFFFFC832,
            C_BORDER = 0xFF34344A, C_GREEN = 0xFF55FF55, C_RED = 0xFFFF5555;

    private interface Entry {}
    private record Header(String text) implements Entry {}
    private record Toggle(String label, String help, Supplier<Boolean> get, Consumer<Boolean> set) implements Entry {}
    private record Slider(String label, String help, int min, int max, String unit, IntSupplier get, IntConsumer set) implements Entry {}
    private record Action(String label, String help, String button, boolean danger, Runnable run) implements Entry {}
    private record Field(String label, String help) implements Entry {}

    private final Screen parent;
    private final List<Entry> entries = new ArrayList<>();
    private int px, py, pw, ph, mouseX, mouseY;
    private double scroll;
    private Slider dragging;
    private Action armed;
    private long armedUntil;
    private EditBox mfBox;

    public ConfigScreen(Screen parent) {
        super(Component.literal("Drop Tracker Settings"));
        this.parent = parent;
        State s = DropTrackerMod.tracker.state;

        entries.add(new Header("HUD"));
        entries.add(new Toggle("Show HUD", "Turns the widget on or off (key H)", () -> s.hud, v -> s.hud = v));
        entries.add(new Toggle("Total progress", "The 'x / 331 dropped' part at the top", () -> s.hudTotal, v -> s.hudTotal = v));
        entries.add(new Toggle("Item icons", "Item and group pictures in the widget", () -> s.hudIcons, v -> s.hudIcons = v));
        entries.add(new Toggle("Hide without grind", "Only show the widget when a drop is selected", () -> s.hudHideNoGrind, v -> s.hudHideNoGrind = v));
        entries.add(new Slider("Background", "Opacity of the widget background", 0, 100, "%", () -> s.hudOpacity, v -> s.hudOpacity = v));
        entries.add(new Slider("Size", "Scale of the widget", 50, 250, "%",
                () -> (int) Math.round(s.hudScale * 100), v -> s.hudScale = Math.round(v / 10.0) / 10.0));
        entries.add(new Action("Position", "Drag the widget where you want it", "Move HUD", false,
                () -> minecraft.gui.setScreen(new MoveHudScreen(this))));

        entries.add(new Header("Drop chances"));
        entries.add(new Field("Magic Find", "Your Magic Find, used for Slayer, Fishing and Misc odds"));

        entries.add(new Header("Detection"));
        entries.add(new Toggle("Detect drops in chat", "RARE DROP!, loot chests, corpses...", () -> s.chatDetect, v -> s.chatDetect = v));
        entries.add(new Toggle("Detect drops in inventory", "New items picked up while no menu is open", () -> s.invDetect, v -> s.invDetect = v));
        entries.add(new Toggle("Count attempts automatically", "Boss kills, runs, fishing casts, mob kills", () -> s.autoAttempts, v -> s.autoAttempts = v));
        entries.add(new Toggle("Chat message on drop", "Shows '[DropTracker] Counted drop'", () -> s.dropMessage, v -> s.dropMessage = v));

        entries.add(new Header("Data"));
        entries.add(new Action("Reset current grind", "Sets attempts of the selected drop to 0", "Reset", true, () -> {
            Drop d = DropTrackerMod.tracker.grind();
            if (d != null) s.attempts.put(d.id(), 0);
        }));
        entries.add(new Action("Reset all attempts", "Keeps your drops, clears every attempt counter", "Reset", true, () -> s.attempts.clear()));
        entries.add(new Action("Reset everything", "Removes all drops, attempts and own rates", "Reset", true, () -> {
            s.drops.clear();
            s.attempts.clear();
            s.rates.clear();
            s.grind = "";
        }));
    }

    @Override
    protected void init() {
        pw = Math.min(width - 16, 380);
        ph = height - 16;
        px = (width - pw) / 2;
        py = 8;
        State s = DropTrackerMod.tracker.state;
        mfBox = new EditBox(font, 0, -100, 50, 16, Component.literal("Magic Find"));
        double v = s.magicFind;
        mfBox.setValue(v == Math.floor(v) ? String.valueOf((int) v) : String.valueOf(v));
        mfBox.setResponder(t -> {
            try {
                double d = t.isBlank() ? 0 : Double.parseDouble(t.replace(',', '.'));
                if (d >= 0 && d <= 500) { s.magicFind = d; DropTrackerMod.changed(); }
            } catch (NumberFormatException ignored) { }
        });
        addRenderableWidget(mfBox);
    }

    private int top() { return py + 30; }
    private int bottom() { return py + ph - 28; }
    private int left() { return px + 12; }
    private int right() { return px + pw - 12; }
    private double maxScroll() { return Math.max(0, entries.size() * ROW - (bottom() - top())); }
    private int rowY(int i) { return top() + i * ROW - (int) scroll; }

    private static boolean in(double mx, double my, int x, int y, int w, int h) {
        return mx >= x && mx < x + w && my >= y && my < y + h;
    }

    // control rectangles (x, width) on the right side of each row
    private int toggleX() { return right() - 30; }
    private int sliderX() { return right() - 130; }
    private int buttonX() { return right() - 70; }

    @Override
    public void extractRenderState(GuiGraphicsExtractor g, int mouseX, int mouseY, float delta) {
        this.mouseX = mouseX;
        this.mouseY = mouseY;
        scroll = Math.max(0, Math.min(scroll, maxScroll()));
        if (armed != null && System.currentTimeMillis() > armedUntil) armed = null;

        g.fill(0, 0, width, height, 0xA0000000);
        g.fillGradient(px, py, px + pw, py + ph, 0xF61B1B26, 0xF60C0C12);
        g.outline(px, py, pw, ph, C_BORDER);
        for (int x = px + 1; x < px + pw - 1; x += 2) {
            float t = (float) (x - px) / pw;
            int gg = (int) (0xC8 + (0x8A - 0xC8) * t), b = (int) (0x32 + (0x2A - 0x32) * t);
            g.fill(x, py, Math.min(x + 2, px + pw - 1), py + 1, 0xFFFF0000 | gg << 8 | b);
        }
        g.text(font, "§l⚙ DROP TRACKER SETTINGS", px + 12, py + 10, C_ACCENT, true);
        g.fill(px + 12, py + 22, px + pw - 12, py + 23, C_BORDER);

        String hoverHelp = null;
        mfBox.setY(-100);
        g.enableScissor(px + 1, top(), px + pw - 1, bottom());
        for (int i = 0; i < entries.size(); i++) {
            int y = rowY(i);
            if (y + ROW < top() || y > bottom()) continue;
            Entry e = entries.get(i);
            boolean over = in(mouseX, mouseY, left(), y, right() - left(), ROW) && mouseY >= top() && mouseY < bottom();

            if (e instanceof Header h) {
                g.text(font, "§l" + h.text().toUpperCase(), left(), y + 10, C_ACCENT, true);
                g.fill(left() + font.width("§l" + h.text().toUpperCase()) + 6, y + 14, right(), y + 15, C_BORDER);
                continue;
            }
            if (over) g.fill(left() - 4, y, right() + 4, y + ROW, 0xFF1E1E28);

            String label = switch (e) {
                case Toggle t -> t.label();
                case Slider s -> s.label();
                case Action a -> a.label();
                case Field f -> f.label();
                default -> "";
            };
            String help = switch (e) {
                case Toggle t -> t.help();
                case Slider s -> s.help();
                case Action a -> a.help();
                case Field f -> f.help();
                default -> "";
            };
            if (over) hoverHelp = help;
            g.text(font, label, left(), y + 7, C_TEXT, true);

            if (e instanceof Toggle t) {
                boolean on = t.get().get();
                int x = toggleX(), ty = y + 5;
                g.fill(x, ty, x + 26, ty + 12, on ? 0xFF1F7A35 : 0xFF3A2A2E);
                g.outline(x, ty, 26, 12, on ? C_GREEN : 0xFF6A4A50);
                int kx = on ? x + 15 : x + 1;
                g.fill(kx, ty + 1, kx + 10, ty + 11, on ? C_GREEN : 0xFFAA8890);
            } else if (e instanceof Slider s) {
                int x = sliderX(), sy = y + 10, w = 90, v = s.get().getAsInt();
                double share = (double) (v - s.min()) / (s.max() - s.min());
                g.fill(x, sy, x + w, sy + 2, 0xFF2A2A36);
                g.fill(x, sy, x + (int) (w * share), sy + 2, C_ACCENT);
                int kx = x + (int) (w * share) - 3;
                g.fill(kx, sy - 4, kx + 6, sy + 6, dragging == s ? 0xFFFFFFFF : 0xFFDDDDDD);
                String val = v + s.unit();
                g.text(font, val, right() - font.width(val), y + 7, C_TEXT, true);
            } else if (e instanceof Action a) {
                boolean isArmed = armed == a;
                String text = isArmed ? "Sure?" : a.button();
                int x = buttonX();
                boolean hover = in(mouseX, mouseY, x, y + 3, 70, 16);
                int fill = isArmed ? 0xFF7A1F1F : hover ? 0xFF34344A : 0xFF24242F;
                g.fill(x, y + 3, x + 70, y + 19, fill);
                g.outline(x, y + 3, 70, 16, a.danger() ? (hover || isArmed ? C_RED : 0xFF6A3A3A) : hover ? 0xFF8888A0 : C_BORDER);
                g.text(font, text, x + (70 - font.width(text)) / 2, y + 7, a.danger() ? 0xFFFF9090 : C_TEXT, true);
            } else if (e instanceof Field) {
                mfBox.setX(right() - 50);
                mfBox.setY(y + 3);
            }
        }
        g.disableScissor();

        g.fill(px + 1, bottom(), px + pw - 1, bottom() + 1, C_BORDER);
        String foot = hoverHelp != null ? hoverHelp : "Settings are saved automatically";
        g.text(font, font.plainSubstrByWidth(foot, pw - 100), px + 12, py + ph - 18, C_MUTED, false);
        boolean hb = in(mouseX, mouseY, px + pw - 72, py + ph - 22, 60, 16);
        g.fill(px + pw - 72, py + ph - 22, px + pw - 12, py + ph - 6, hb ? 0xFF2A7A3A : 0xFF1F5E2A);
        g.outline(px + pw - 72, py + ph - 22, 60, 16, 0xFF4FD35F);
        g.text(font, "Done", px + pw - 42 - font.width("Done") / 2, py + ph - 18, C_TEXT, true);

        super.extractRenderState(g, mouseX, mouseY, delta);
    }

    private void setSlider(Slider s, double mx) {
        double share = Math.max(0, Math.min(1, (mx - sliderX()) / 90.0));
        s.set().accept((int) Math.round(s.min() + share * (s.max() - s.min())));
        DropTrackerMod.changed();
    }

    @Override
    public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
        double mx = event.x(), my = event.y();
        if (in(mx, my, px + pw - 72, py + ph - 22, 60, 16)) { onClose(); return true; }
        if (my >= top() && my < bottom()) {
            for (int i = 0; i < entries.size(); i++) {
                int y = rowY(i);
                if (my < y || my >= y + ROW) continue;
                Entry e = entries.get(i);
                if (e instanceof Toggle t && in(mx, my, left(), y, right() - left(), ROW)) {
                    t.set().accept(!t.get().get());
                    DropTrackerMod.changed();
                    return true;
                }
                if (e instanceof Slider s && in(mx, my, sliderX() - 4, y, 98, ROW)) {
                    dragging = s;
                    setSlider(s, mx);
                    return true;
                }
                if (e instanceof Action a && in(mx, my, buttonX(), y + 3, 70, 16)) {
                    if (a.danger() && armed != a) {
                        armed = a;
                        armedUntil = System.currentTimeMillis() + 3000;
                    } else {
                        armed = null;
                        a.run().run();
                        DropTrackerMod.changed();
                    }
                    return true;
                }
            }
        }
        return super.mouseClicked(event, doubleClick);
    }

    @Override
    public boolean mouseDragged(MouseButtonEvent event, double dragX, double dragY) {
        if (dragging != null) { setSlider(dragging, event.x()); return true; }
        return super.mouseDragged(event, dragX, dragY);
    }

    @Override
    public boolean mouseReleased(MouseButtonEvent event) {
        dragging = null;
        return super.mouseReleased(event);
    }

    @Override
    public boolean mouseScrolled(double x, double y, double scrollX, double scrollY) {
        scroll = Math.max(0, Math.min(maxScroll(), scroll - scrollY * ROW));
        return true;
    }

    @Override
    public void onClose() { minecraft.gui.setScreen(parent); }

    @Override
    public void removed() { DropTrackerMod.save(); }

    @Override
    public boolean isPauseScreen() { return false; }
}
