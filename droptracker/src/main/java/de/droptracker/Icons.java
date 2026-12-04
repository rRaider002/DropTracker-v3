package de.droptracker;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import de.droptracker.core.Drop;
import de.droptracker.core.Names;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.Minecraft;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.ResolvableProfile;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.nbt.CompoundTag;
import com.google.gson.JsonArray;
import com.mojang.serialization.JsonOps;

/**
 * Item pictures. Order: the real item once it was in your inventory, then the SkyBlock
 * texture from Hypixel's public item list (needs Hypixel's resource pack), then a vanilla item.
 */
public final class Icons {
    private static final String URL = "https://api.hypixel.net/v2/resources/skyblock/items";
    private static final Map<String, JsonObject> api = new ConcurrentHashMap<>();
    private static final Map<String, JsonObject> byId = new ConcurrentHashMap<>();
    private static final Map<String, ItemStack> special = new HashMap<>();

    /** Icons for categories and groups: SkyBlock id (textured by FurfSky via Catharsis) + vanilla fallback. */
    private static final Map<String, String[]> GROUPS = Map.ofEntries(
            Map.entry("All", new String[] {"RECOMBOBULATOR_3000", "nether_star"}),
            Map.entry("Slayers", new String[] {"MADDOX_BATPHONE", "zombie_head"}),
            Map.entry("Dungeons", new String[] {"SPIRIT_LEAP", "wither_skeleton_skull"}),
            Map.entry("Kuudra", new String[] {"BURNING_KUUDRA_CORE", "magma_cream"}),
            Map.entry("Fishing", new String[] {"ROD_OF_THE_SEA", "fishing_rod"}),
            Map.entry("Mining", new String[] {"DIVAN_DRILL", "diamond_pickaxe"}),
            Map.entry("Misc", new String[] {"BOOSTER_COOKIE", "cookie"}),
            Map.entry("Revenant Horror", new String[] {"REVENANT_FLESH", "zombie_head"}),
            Map.entry("Tarantula Broodfather", new String[] {"TARANTULA_WEB", "cobweb"}),
            Map.entry("Sven Packmaster", new String[] {"WOLF_TOOTH", "bone"}),
            Map.entry("Voidgloom Seraph", new String[] {"NULL_SPHERE", "ender_pearl"}),
            Map.entry("Inferno Demonlord", new String[] {"DERELICT_ASHE", "blaze_powder"}),
            Map.entry("Floor 1", new String[] {"BONZO_MASK", "skeleton_skull"}),
            Map.entry("Floor 2", new String[] {"RED_SCARF", "skeleton_skull"}),
            Map.entry("Floor 3", new String[] {"ADAPTIVE_HELMET", "skeleton_skull"}),
            Map.entry("Floor 4", new String[] {"SPIRIT_WING", "bow"}),
            Map.entry("Floor 5", new String[] {"LIVID_DAGGER", "iron_sword"}),
            Map.entry("Floor 6", new String[] {"GIANTS_SWORD", "iron_sword"}),
            Map.entry("Floor 7", new String[] {"NECRON_HANDLE", "wither_skeleton_skull"}),
            Map.entry("Water", new String[] {"", "fishing_rod"}),
            Map.entry("Lava", new String[] {"", "lava_bucket"}),
            Map.entry("Crystal Nucleus", new String[] {"", "amethyst_cluster"}),
            Map.entry("Corpses", new String[] {"", "skeleton_skull"}),
            Map.entry("Pets", new String[] {"", "bone"}),
            Map.entry("Ender Dragons", new String[] {"", "dragon_head"}),
            Map.entry("Endstone Protector", new String[] {"", "end_stone"}),
            Map.entry("Diana", new String[] {"", "golden_shovel"}),
            Map.entry("Garden", new String[] {"", "composter"}),
            Map.entry("Arachne", new String[] {"", "spider_eye"}),
            Map.entry("Combat", new String[] {"", "iron_sword"}),
            Map.entry("Enchanting", new String[] {"", "enchanting_table"}),
            Map.entry("Shiny Pigs", new String[] {"", "carrot_on_a_stick"}));
    private static final Map<String, ItemStack> cache = new HashMap<>();
    private static final Map<String, ItemStack> seen = new HashMap<>();
    private static boolean started;

    private static Path file() { return FabricLoader.getInstance().getConfigDir().resolve("droptracker-items.json"); }

    public static void load() {
        if (started) return;
        started = true;
        try {
            if (Files.exists(file())) parse(Files.readString(file()));
        } catch (Exception e) {
            DropTrackerMod.LOG.warn("Cached item list is broken", e);
        }
        HttpRequest request = HttpRequest.newBuilder(URI.create(URL)).header("User-Agent", "DropTracker").build();
        HttpClient.newHttpClient().sendAsync(request, HttpResponse.BodyHandlers.ofString()).thenAccept(r -> {
            if (r.statusCode() != 200) return;
            parse(r.body());
            try { Files.writeString(file(), r.body()); } catch (Exception ignored) { }
            Minecraft.getInstance().execute(Icons::clear);
        }).exceptionally(e -> {
            DropTrackerMod.LOG.warn("Could not download the SkyBlock item list: {}", e.toString());
            return null;
        });
    }

    private static void parse(String body) {
        for (JsonElement el : JsonParser.parseString(body).getAsJsonObject().getAsJsonArray("items")) {
            JsonObject o = el.getAsJsonObject();
            if (o.has("name")) api.putIfAbsent(Names.key(o.get("name").getAsString()), o);
            if (o.has("id")) byId.put(o.get("id").getAsString(), o);
        }
    }

    /** Called regularly so a resource pack loaded later is picked up. */
    public static void clear() { cache.clear(); special.clear(); }

    public static void remember(Drop d, ItemStack stack) {
        seen.put(d.id(), stack.copyWithCount(1));
    }

    private static final java.util.List<String> TIERS =
            java.util.List.of("COMMON", "UNCOMMON", "RARE", "EPIC", "LEGENDARY", "MYTHIC", "DIVINE", "SPECIAL", "VERY_SPECIAL");

    /** Item rarity from Hypixel's item list (higher = rarer), -1 if unknown. */
    public static int tier(Drop d) {
        String key = Names.key(d.name);
        JsonObject e = api.get(key);
        if (e == null || !e.has("tier")) {
            var m = java.util.regex.Pattern.compile("^(common|uncommon|rare|epic|legendary|mythic) ").matcher(key);
            return m.find() ? TIERS.indexOf(m.group(1).toUpperCase(Locale.ROOT)) : -1;
        }
        return TIERS.indexOf(e.get("tier").getAsString());
    }

    public static ItemStack icon(Drop d) {
        ItemStack real = seen.get(d.id());
        if (real != null) return real;
        return cache.computeIfAbsent(d.id(), k -> build(d));
    }

    /** Icon for a category (sidebar) or a group header; source "Misc" etc. may repeat, so category is used too. */
    public static ItemStack group(String category, String source) {
        String k = source == null ? category : source;
        if (source != null && source.equals("Misc")) k = category;
        String key = k;
        return special.computeIfAbsent(key, x -> {
            String[] def = GROUPS.get(key);
            if (def == null) def = GROUPS.getOrDefault(category, new String[] {"", "chest"});
            JsonObject e = def[0].isEmpty() ? null : byId.get(def[0]);
            if (e != null) {
                ItemStack s = fromApi(e);
                if (!s.isEmpty()) return s;
            }
            ItemStack v = vanilla(def[1]);
            return v.isEmpty() ? new ItemStack(Items.CHEST) : v;
        });
    }

    /** Builds the item like Hypixel sends it, so texture packs (FurfSky via Catharsis) recognise it. */
    private static ItemStack fromApi(JsonObject e) {
        ItemStack s = vanilla(material(e));
        if (s.is(Items.PLAYER_HEAD)) skin(s, e);
        if (e.has("item_model")) {
            Identifier model = Identifier.tryParse(e.get("item_model").getAsString());
            if (model != null && modelExists(model)) {
                if (s.isEmpty()) s = new ItemStack(Items.PAPER);
                s.set(DataComponents.ITEM_MODEL, model);
            }
        }
        if (s.isEmpty()) return s;
        if (e.has("id")) {
            CompoundTag tag = new CompoundTag();
            tag.putString("id", e.get("id").getAsString());
            s.set(DataComponents.CUSTOM_DATA, CustomData.of(tag));
        }
        return s;
    }

    private static ItemStack build(Drop d) {
        String key = Names.key(d.name);
        JsonObject e = api.get(key);
        if (e == null) {
            for (var en : api.entrySet()) {
                if (en.getKey().startsWith(key + " ")) { e = en.getValue(); break; }
            }
        }
        if (e != null) {
            ItemStack s = fromApi(e);
            if (!s.isEmpty()) return s;
        }
        if (d.source.equals("Pets") || d.name.matches("(Common|Uncommon|Rare|Epic|Legendary) [A-Z][a-z]+( [A-Z][a-z]+)?")) {
            String type = key.replaceFirst("^(common|uncommon|rare|epic|legendary) ", "").replace(' ', '_');
            ItemStack egg = vanilla(type + "_spawn_egg");
            return egg.isEmpty() ? new ItemStack(Items.BONE) : egg;
        }
        if (key.matches(".* \\d+$") || key.contains("book")) return new ItemStack(Items.ENCHANTED_BOOK);
        return new ItemStack(switch (d.category) {
            case "Slayers" -> Items.IRON_SWORD;
            case "Dungeons" -> Items.WITHER_SKELETON_SKULL;
            case "Kuudra" -> Items.MAGMA_CREAM;
            case "Fishing" -> Items.FISHING_ROD;
            case "Mining" -> Items.DIAMOND_PICKAXE;
            default -> Items.CHEST;
        });
    }

    /** Hypixel still uses some 1.8 material names. */
    private static String material(JsonObject e) {
        if (!e.has("material")) return "";
        String m = e.get("material").getAsString().toLowerCase(Locale.ROOT);
        return switch (m) {
            case "skull_item" -> "player_head";
            case "ink_sack" -> "ink_sac";
            case "wood_sword" -> "wooden_sword";
            case "gold_sword" -> "golden_sword";
            case "gold_helmet" -> "golden_helmet";
            case "gold_chestplate" -> "golden_chestplate";
            case "gold_leggings" -> "golden_leggings";
            case "gold_boots" -> "golden_boots";
            case "watch" -> "clock";
            case "raw_fish" -> "cod";
            case "eye_of_ender" -> "ender_eye";
            case "fireball" -> "fire_charge";
            case "sulphur" -> "gunpowder";
            default -> m;
        };
    }

    /** Puts the head texture from the item list on the head. False if there is none. */
    private static boolean skin(ItemStack stack, JsonObject e) {
        if (!e.has("skin")) return false;
        try {
            JsonElement skin = e.get("skin");
            JsonObject prop = new JsonObject();
            prop.addProperty("name", "textures");
            if (skin.isJsonObject()) {
                prop.addProperty("value", skin.getAsJsonObject().get("value").getAsString());
                if (skin.getAsJsonObject().has("signature"))
                    prop.addProperty("signature", skin.getAsJsonObject().get("signature").getAsString());
            } else {
                prop.addProperty("value", skin.getAsString());
            }
            JsonArray props = new JsonArray();
            props.add(prop);
            JsonObject profile = new JsonObject();
            profile.addProperty("name", "DropTracker");
            JsonArray uuid = new JsonArray();
            int h = prop.get("value").getAsString().hashCode();
            uuid.add(h); uuid.add(0x44540000); uuid.add(~h); uuid.add(0x1234);
            profile.add("id", uuid);
            profile.add("properties", props);
            var result = ResolvableProfile.CODEC.parse(JsonOps.INSTANCE, profile).result();
            if (result.isEmpty()) return false;
            stack.set(DataComponents.PROFILE, result.get());
            return true;
        } catch (RuntimeException ex) {
            return false;
        }
    }

    private static ItemStack vanilla(String path) {
        if (path.isEmpty()) return ItemStack.EMPTY;
        Identifier id = Identifier.tryParse("minecraft:" + path);
        if (id == null) return ItemStack.EMPTY;
        Item item = BuiltInRegistries.ITEM.getValue(id);
        return item == Items.AIR ? ItemStack.EMPTY : new ItemStack(item);
    }

    private static boolean modelExists(Identifier model) {
        Identifier file = Identifier.fromNamespaceAndPath(model.getNamespace(), "items/" + model.getPath() + ".json");
        return Minecraft.getInstance().getResourceManager().getResource(file).isPresent();
    }

    private Icons() {}
}
