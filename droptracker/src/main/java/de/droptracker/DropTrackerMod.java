package de.droptracker;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.reflect.TypeToken;
import com.mojang.blaze3d.platform.InputConstants;
import com.mojang.brigadier.arguments.DoubleArgumentType;
import com.mojang.brigadier.arguments.IntegerArgumentType;
import de.droptracker.core.Drop;
import de.droptracker.core.State;
import de.droptracker.core.Tracker;
import java.io.InputStreamReader;
import java.io.Reader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.List;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.command.v2.ClientCommandRegistrationCallback;
import net.fabricmc.fabric.api.client.command.v2.ClientCommands;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keymapping.v1.KeyMappingHelper;
import net.fabricmc.fabric.api.client.message.v1.ClientReceiveMessageEvents;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry;
import net.fabricmc.fabric.api.event.player.AttackEntityCallback;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.world.InteractionResult;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

public class DropTrackerMod implements ClientModInitializer {
    public static final Logger LOG = LoggerFactory.getLogger("droptracker");
    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
    public static Tracker tracker;
    public static boolean debug;
    private static boolean dirty;
    private static int saveTimer;
    private boolean openMenu, openConfig;
    private int iconTimer;
    private Detector detector;

    @Override
    public void onInitializeClient() {
        tracker = new Tracker(loadDrops(), loadState());
        detector = new Detector(tracker);
        Icons.load();

        KeyMapping.Category category = KeyMapping.Category.register(id("main"));
        KeyMapping menu = key("key.droptracker.menu", InputConstants.KEY_O, category);
        KeyMapping hud = key("key.droptracker.hud", InputConstants.KEY_H, category);
        KeyMapping plus = key("key.droptracker.plus", InputConstants.KEY_J, category);
        KeyMapping minus = key("key.droptracker.minus", InputConstants.KEY_K, category);

        ClientTickEvents.END_CLIENT_TICK.register(mc -> {
            while (menu.consumeClick()) openMenu = true;
            while (hud.consumeClick()) { tracker.state.hud = !tracker.state.hud; changed(); }
            while (plus.consumeClick()) manualAttempt(1);
            while (minus.consumeClick()) manualAttempt(-1);
            // Opening in the next tick, otherwise the closing chat would close the menu again.
            if (openConfig && mc.gui.screen() == null) {
                openConfig = false;
                mc.gui.setScreen(new ConfigScreen(null));
            }
            if (openMenu && mc.gui.screen() == null) {
                openMenu = false;
                mc.gui.setScreen(new DropScreen());
            }
            detector.tick(mc);
            if (++iconTimer >= 200) { iconTimer = 0; Icons.clear(); }
            if (dirty && ++saveTimer >= 40) save();
        });

        ClientReceiveMessageEvents.GAME.register((message, overlay) -> {
            if (overlay) return;
            for (String line : message.getString().split("\n")) detector.chat(line);
        });

        AttackEntityCallback.EVENT.register((player, level, hand, entity, hit) -> {
            if (level.isClientSide()) detector.attacked(level, entity);
            return InteractionResult.PASS;
        });

        HudElementRegistry.addLast(id("widget"), (graphics, delta) -> {
            Minecraft mc = Minecraft.getInstance();
            if (tracker.state.hud && mc.player != null && mc.gui.screen() == null && HudWidget.visible())
                HudWidget.draw(graphics, mc.font);
        });

        ClientCommandRegistrationCallback.EVENT.register((dispatcher, context) -> {
            for (String name : new String[] {"dt", "droptracker"}) {
                dispatcher.register(ClientCommands.literal(name)
                        .executes(c -> { openMenu = true; return 1; })
                        .then(ClientCommands.literal("mf")
                                .then(ClientCommands.argument("value", DoubleArgumentType.doubleArg(0, 500)).executes(c -> {
                                    tracker.state.magicFind = DoubleArgumentType.getDouble(c, "value");
                                    changed();
                                    c.getSource().sendFeedback(Component.literal("Magic Find set to " + tracker.state.magicFind));
                                    return 1;
                                })))
                        .then(ClientCommands.literal("rate")
                                .then(ClientCommands.argument("percent", DoubleArgumentType.doubleArg(0, 100)).executes(c -> {
                                    Drop d = tracker.grind();
                                    if (d == null) { c.getSource().sendFeedback(Component.literal("Select a drop first.")); return 0; }
                                    tracker.state.rates.put(d.id(), DoubleArgumentType.getDouble(c, "percent"));
                                    changed();
                                    c.getSource().sendFeedback(Component.literal("New rate saved for " + d.name));
                                    return 1;
                                })))
                        .then(ClientCommands.literal("attempts")
                                .then(ClientCommands.argument("value", IntegerArgumentType.integer(0)).executes(c -> {
                                    Drop d = tracker.grind();
                                    if (d == null) { c.getSource().sendFeedback(Component.literal("Select a drop first.")); return 0; }
                                    tracker.state.attempts.put(d.id(), IntegerArgumentType.getInteger(c, "value"));
                                    changed();
                                    return 1;
                                })))
                        .then(ClientCommands.literal("config").executes(c -> { openConfig = true; return 1; }))
                        .then(ClientCommands.literal("debug").executes(c -> {
                            debug = !debug;
                            c.getSource().sendFeedback(Component.literal("Debug log " + (debug ? "on" : "off")));
                            return 1;
                        })));
            }
        });
    }

    private void manualAttempt(int amount) {
        Drop d = tracker.grind();
        if (d == null) return;
        tracker.add(d, amount);
        changed();
    }

    private static KeyMapping key(String name, int code, KeyMapping.Category category) {
        return KeyMappingHelper.registerKeyMapping(new KeyMapping(name, InputConstants.Type.KEYSYM, code, category));
    }

    public static Identifier id(String path) { return Identifier.fromNamespaceAndPath("droptracker", path); }

    private static List<Drop> loadDrops() {
        try (Reader r = new InputStreamReader(DropTrackerMod.class.getResourceAsStream("/drops.json"), StandardCharsets.UTF_8)) {
            return GSON.fromJson(r, new TypeToken<List<Drop>>() {}.getType());
        } catch (Exception e) {
            throw new IllegalStateException("drops.json could not be read", e);
        }
    }

    private static Path file() { return FabricLoader.getInstance().getConfigDir().resolve("droptracker.json"); }

    private static State loadState() {
        if (!Files.exists(file())) return new State();
        try (Reader r = Files.newBufferedReader(file())) {
            State s = GSON.fromJson(r, State.class);
            return s != null ? s : new State();
        } catch (Exception e) {
            LOG.error("Save file is broken, keeping a backup", e);
            try { Files.copy(file(), file().resolveSibling("droptracker.broken.json"), StandardCopyOption.REPLACE_EXISTING); }
            catch (Exception ignored) { }
            return new State();
        }
    }

    public static void changed() { dirty = true; }

    public static void save() {
        saveTimer = 0;
        dirty = false;
        try { Files.writeString(file(), GSON.toJson(tracker.state)); }
        catch (Exception e) { LOG.error("Could not save", e); }
    }
}
