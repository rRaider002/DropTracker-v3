package de.droptracker;

import java.util.HashMap;
import java.util.Map;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.inventory.InventoryScreen;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;

/** Small 3D mobs for group headers. */
public final class Mobs {
    private static final Map<String, String> TYPES = Map.ofEntries(
            Map.entry("Revenant Horror", "zombie"),
            Map.entry("Tarantula Broodfather", "spider"),
            Map.entry("Sven Packmaster", "wolf"),
            Map.entry("Voidgloom Seraph", "enderman"),
            Map.entry("Inferno Demonlord", "blaze"),
            Map.entry("Arachne", "cave_spider"),
            Map.entry("Endstone Protector", "iron_golem"),
            Map.entry("Shiny Pigs", "pig"),
            Map.entry("Water", "guardian"),
            Map.entry("Lava", "magma_cube"),
            Map.entry("Kuudra", "magma_cube"),
            Map.entry("Corpses", "skeleton"),
            Map.entry("Garden", "silverfish"),
            Map.entry("Floor 7", "wither_skeleton"),
            Map.entry("Combat", "zombie"));

    private static final Map<String, LivingEntity> cache = new HashMap<>();
    private static Object level;

    public static boolean has(String source) { return TYPES.containsKey(source); }

    private static LivingEntity get(String source) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null) return null;
        if (mc.level != level) { cache.clear(); level = mc.level; }
        return cache.computeIfAbsent(source, s -> {
            try {
                EntityType<?> type = BuiltInRegistries.ENTITY_TYPE.getValue(Identifier.withDefaultNamespace(TYPES.get(s)));
                return type.create(mc.level, EntitySpawnReason.LOAD) instanceof LivingEntity l ? l : null;
            } catch (RuntimeException e) {
                return null;
            }
        });
    }

    /** Draws the mob into the box; it slowly looks around, or at the mouse when it is close. */
    public static boolean draw(GuiGraphicsExtractor g, String source, int x1, int y1, int x2, int y2, int mouseX, int mouseY, boolean follow) {
        LivingEntity e = get(source);
        if (e == null) return false;
        float size = Math.max(e.getBbHeight(), e.getBbWidth() * 0.9f);
        int scale = Math.max(2, (int) ((y2 - y1) * 0.9f / size));
        float cx = (x1 + x2) / 2f, cy = (y1 + y2) / 2f;
        float mx, my;
        if (follow) {
            mx = mouseX;
            my = mouseY;
        } else {
            double t = (System.currentTimeMillis() % 6000) / 6000.0 * Math.PI * 2;
            mx = cx + (float) Math.sin(t) * 40;
            my = cy - 6;
        }
        try {
            InventoryScreen.extractEntityInInventoryFollowsMouse(g, x1, y1, x2, y2, scale, 0.0625f, mx, my, e);
            return true;
        } catch (RuntimeException ex) {
            return false;
        }
    }

    private Mobs() {}
}
