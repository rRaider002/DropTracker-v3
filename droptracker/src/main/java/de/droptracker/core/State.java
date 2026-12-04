package de.droptracker.core;

import java.util.HashMap;
import java.util.Map;

/** Everything that is saved to config/droptracker.json. */
public class State {
    public Map<String, Integer> drops = new HashMap<>();      // how often dropped
    public Map<String, Integer> attempts = new HashMap<>();   // attempts since the last drop
    public Map<String, Double> rates = new HashMap<>();       // own rate overrides in percent
    public String grind = "";
    public double magicFind = 0;
    public int hudX = 6, hudY = 6;
    public double hudScale = 1.0;
    public boolean hud = true;
    // settings
    public boolean hudTotal = true, hudIcons = true, hudHideNoGrind = false;
    public int hudOpacity = 80;
    public boolean chatDetect = true, invDetect = true, autoAttempts = true, dropMessage = true;
}
