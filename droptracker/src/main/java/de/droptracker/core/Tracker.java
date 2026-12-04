package de.droptracker.core;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

public class Tracker {
    public final List<Drop> all;
    public State state;
    private final Map<String, Long> lastDrop = new HashMap<>();

    public Tracker(List<Drop> all, State state) {
        this.all = all;
        this.state = state;
    }

    public Drop grind() {
        for (Drop d : all) if (d.id().equals(state.grind)) return d;
        return null;
    }

    /** All drops that match an item key. If the current grind matches, only that one. */
    public Drop find(String key) {
        Drop grind = grind();
        if (grind != null && Names.key(grind.name).equals(key)) return grind;
        for (Drop d : all) if (Names.key(d.name).equals(key)) return d;
        return null;
    }

    public int count(Drop d) { return state.drops.getOrDefault(d.id(), 0); }
    public int attempts(Drop d) { return state.attempts.getOrDefault(d.id(), 0); }
    public Double rate(Drop d) { return state.rates.containsKey(d.id()) ? state.rates.get(d.id()) : d.rate; }

    /** Chance per attempt in percent including Magic Find (not for chests and mining). */
    public Double chance(Drop d) {
        Double r = rate(d);
        if (r == null) return null;
        boolean magicFind = d.category.equals("Slayers") || d.category.equals("Fishing")
                || (d.category.equals("Misc") && !d.source.equals("Enchanting"));
        return magicFind ? r * (1 + state.magicFind / 100.0) : r;
    }

    /** 50% chance and 4 attempts without a drop = 200%. */
    public Double progress(Drop d) {
        Double c = chance(d);
        return c == null ? null : attempts(d) * c;
    }

    public void dropped(Drop d, long now) {
        state.drops.merge(d.id(), 1, Integer::sum);
        state.attempts.put(d.id(), 0);
        lastDrop.put(d.id(), now);
    }

    /** Count one attempt (or take one back with -1) for every drop with this trigger. */
    public void attempt(String trigger, int amount, long now) {
        for (Drop d : all) {
            if (!d.trigger.equals(trigger)) continue;
            // The drop message often arrives just before the kill message: same attempt.
            if (amount > 0 && now - lastDrop.getOrDefault(d.id(), -100_000L) < 2000) continue;
            add(d, amount);
        }
    }

    public void add(Drop d, int amount) {
        state.attempts.put(d.id(), Math.max(0, attempts(d) + amount));
    }

    public void tick(Drop d, boolean done) {
        if (done) state.drops.merge(d.id(), 1, Math::max);
        else state.drops.remove(d.id());
    }

    public int done(String category) {
        int n = 0;
        for (Drop d : all) if ((category == null || d.category.equals(category)) && count(d) > 0) n++;
        return n;
    }

    public int total(String category) {
        int n = 0;
        for (Drop d : all) if (category == null || d.category.equals(category)) n++;
        return n;
    }

    public List<String> categories() {
        List<String> out = new ArrayList<>();
        for (Drop d : all) if (!out.contains(d.category)) out.add(d.category);
        return out;
    }
}
