package de.droptracker;

import de.droptracker.core.ChatParser;
import de.droptracker.core.Drop;
import de.droptracker.core.Names;
import de.droptracker.core.Tracker;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import net.minecraft.client.Minecraft;
import net.minecraft.core.component.DataComponents;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.level.Level;

/** Reads chat, inventory, fishing rod and killed mobs. It only watches and never clicks anything. */
public class Detector {
    private record Credit(String key, boolean fromChat, long time) {}
    private record Target(Entity entity, String name, long time) {}

    private final Tracker tracker;
    private final List<Credit> credits = new ArrayList<>();
    private final Map<Integer, Target> targets = new HashMap<>();
    private Map<String, Integer> inventory;
    private Object level;
    private int levelTicks, noScreenTicks, hookTicks;
    private String liquid, slayer, floor;
    private long rewardsUntil, lastSlayer;

    public Detector(Tracker tracker) { this.tracker = tracker; }

    private static long now() { return System.currentTimeMillis(); }

    public void chat(String line) {
        if (DropTrackerMod.debug) DropTrackerMod.LOG.info("[chat] {}", ChatParser.clean(line));
        long now = now();

        String type = ChatParser.slayerType(line);
        if (type != null) slayer = type;
        String f = ChatParser.floor(line);
        if (f != null) floor = f;

        var s = tracker.state;
        String done = s.autoAttempts ? ChatParser.completion(line) : null;
        if (done != null) completed(done, now);
        if (!s.chatDetect) return;

        String item = ChatParser.drop(line);
        if (item != null) found(Names.key(item), true);

        if (ChatParser.rewardHeader(line)) rewardsUntil = now + 1500;
        else if (now < rewardsUntil) {
            String reward = ChatParser.rewardLine(line);
            if (reward != null) found(Names.key(reward), true);
        }
    }

    private void completed(String what, long now) {
        switch (what) {
            case "slayer" -> {
                // Hypixel can send two messages for one boss.
                if (now - lastSlayer < 5000) return;
                lastSlayer = now;
                String type = slayer;
                Drop g = tracker.grind();
                if (type == null && g != null && g.trigger.startsWith("slayer:")) type = g.trigger.substring(7);
                if (type != null) tracker.attempt("slayer:" + type, 1, now);
            }
            case "dungeon" -> {
                if (floor != null) tracker.attempt("floor:" + floor, 1, now);
                tracker.attempt("floor:any", 1, now);
            }
            case "dragon", "golem", "arachne" -> tracker.attempt("event:" + what, 1, now);
            default -> tracker.attempt(what, 1, now);
        }
        DropTrackerMod.changed();
    }

    /** Chat and inventory both report the same drop; each one cancels out one report of the other. */
    private void found(String key, boolean fromChat) {
        Drop d = tracker.find(key);
        if (d == null) return;
        String same = Names.key(d.name);
        long now = now();
        credits.removeIf(c -> now - c.time() > 60_000);
        for (Iterator<Credit> it = credits.iterator(); it.hasNext(); ) {
            Credit c = it.next();
            if (c.key().equals(same) && c.fromChat() != fromChat) {
                it.remove();
                return;
            }
        }
        credits.add(new Credit(same, fromChat, now));
        tracker.dropped(d, now);
        DropTrackerMod.changed();
        Minecraft mc = Minecraft.getInstance();
        if (mc.player != null && tracker.state.dropMessage) mc.player.sendSystemMessage(Component.literal(
                "§6[DropTracker] §aCounted drop: §f" + d.name + " §7(x" + tracker.count(d) + ")"));
    }

    public void attacked(Level world, Entity entity) {
        StringBuilder name = new StringBuilder(entity.getName().getString());
        // Hypixel shows mob names on invisible armor stands above the mob.
        for (Entity near : world.getEntities(entity, entity.getBoundingBox().inflate(0.5, 2.5, 0.5))) {
            Component custom = near.getCustomName();
            if (custom != null) name.append(' ').append(custom.getString());
        }
        targets.put(entity.getId(), new Target(entity, name.toString().toLowerCase(Locale.ROOT), now()));
    }

    public void tick(Minecraft mc) {
        if (mc.player == null || mc.level == null) {
            inventory = null;
            level = null;
            targets.clear();
            return;
        }
        if (mc.level != level) {
            level = mc.level;
            levelTicks = 0;
            inventory = null;
            targets.clear();
            hookTicks = 0;
        }
        levelTicks++;
        noScreenTicks = mc.gui.screen() == null ? noScreenTicks + 1 : 0;
        if (tracker.state.autoAttempts) {
            kills();
            fishing(mc);
        } else {
            targets.clear();
            hookTicks = 0;
        }
        if (levelTicks % 10 == 0) scanInventory(mc);
    }

    private void kills() {
        long now = now();
        for (Iterator<Target> it = targets.values().iterator(); it.hasNext(); ) {
            Target t = it.next();
            boolean dead = t.entity() instanceof LivingEntity living && living.isDeadOrDying();
            if (dead && now - t.time() < 5000) {
                List<String> triggers = new ArrayList<>();
                for (Drop d : tracker.all) {
                    if (!d.trigger.startsWith("mob:") || triggers.contains(d.trigger)) continue;
                    if (t.name().matches("(?s).*\\b" + d.trigger.substring(4) + "\\b.*")) triggers.add(d.trigger);
                }
                for (String trigger : triggers) tracker.attempt(trigger, 1, now);
                if (!triggers.isEmpty()) DropTrackerMod.changed();
                it.remove();
            } else if (dead || t.entity().isRemoved() || now - t.time() > 15_000) {
                it.remove();
            }
        }
    }

    /** One attempt = a bobber that was in water or lava for at least 2 seconds and was pulled back. */
    private void fishing(Minecraft mc) {
        var hook = mc.player.fishing;
        if (hook != null) {
            if (hook.isInLava()) liquid = "lava";
            else if (hook.isInWater()) liquid = "water";
            if (hook.isInLava() || hook.isInWater()) hookTicks++;
            return;
        }
        if (hookTicks >= 40) {
            tracker.attempt("fish:" + liquid, 1, now());
            DropTrackerMod.changed();
        }
        hookTicks = 0;
    }

    private void scanInventory(Minecraft mc) {
        Map<String, Integer> current = new HashMap<>();
        var inv = mc.player.getInventory();
        for (int i = 0; i < inv.getContainerSize(); i++) {
            ItemStack stack = inv.getItem(i);
            if (stack.isEmpty()) continue;
            for (String key : keys(stack)) {
                current.merge(key, stack.getCount(), Integer::sum);
                Drop d = tracker.find(key);
                if (d != null) Icons.remember(d, stack);
            }
        }
        // Items taken out of chests, storage or auctions must not count: only while no menu was open.
        if (inventory != null && tracker.state.invDetect && levelTicks > 200 && noScreenTicks > 40) {
            List<String> counted = new ArrayList<>();
            for (var e : current.entrySet()) {
                if (e.getValue() <= inventory.getOrDefault(e.getKey(), 0)) continue;
                Drop d = tracker.find(e.getKey());
                if (d == null || counted.contains(d.id())) continue;
                counted.add(d.id());
                found(e.getKey(), false);
            }
        }
        inventory = current;
    }

    /** Names under which an item can appear in the sheet. */
    private static List<String> keys(ItemStack stack) {
        List<String> out = new ArrayList<>();
        CustomData data = stack.get(DataComponents.CUSTOM_DATA);
        if (data == null) return out;
        CompoundTag tag = data.copyTag();
        String id = tag.getStringOr("id", "");
        if (id.isEmpty()) return out;

        if (id.equals("ENCHANTED_BOOK")) {
            CompoundTag enchants = tag.getCompoundOrEmpty("enchantments");
            for (String name : enchants.keySet()) {
                int lvl = enchants.getIntOr(name, 0);
                out.add(Names.key(name + " " + lvl));
                if (lvl == 6 || lvl == 7) out.add("any tier " + lvl + " book");
            }
        } else if (id.equals("PET")) {
            String info = tag.getStringOr("petInfo", "");
            try {
                var json = com.google.gson.JsonParser.parseString(info).getAsJsonObject();
                String type = json.get("type").getAsString();
                String tier = json.get("tier").getAsString();
                out.add(Names.key(tier + " " + type));
                out.add(Names.key(type));
            } catch (RuntimeException ignored) { }
        } else if (id.equals("RUNE") || id.equals("UNIQUE_RUNE")) {
            out.add(Names.key(stack.getHoverName().getString().replaceAll("\\s+[IVX]+$", "")));
        } else {
            out.add(Names.key(stack.getHoverName().getString()));
            out.add(Names.key(id));
        }
        return out.stream().distinct().toList();
    }
}
