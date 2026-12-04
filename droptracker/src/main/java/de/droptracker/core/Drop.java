package de.droptracker.core;

/** One row of the drop sheet. rate is in percent; null means "varies". */
public class Drop {
    public String category, source, name, trigger;
    public Double rate, oldRate;

    public String id() { return category + "|" + source + "|" + name; }
}
