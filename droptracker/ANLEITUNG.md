# SkyBlock Drop Tracker (Minecraft 26.2, Fabric)

## 1. Mod bauen (kostenlos über GitHub, ohne Programme zu installieren)

1. ZIP entpacken.
2. Auf https://github.com ein Konto erstellen, dann oben rechts **+ → New repository**. Name z. B. `droptracker`, **Create repository**.
3. Auf der neuen Seite auf **uploading an existing file** klicken. Aus dem entpackten Ordner `droptracker` diese Dinge ins Fenster ziehen: den Ordner `src` sowie `build.gradle`, `settings.gradle` und `gradle.properties`. Dann **Commit changes**.
4. Der Ordner `.github` ist oft unsichtbar, deshalb legst du die Datei von Hand an: **Add file → Create new file**. Als Namen genau `.github/workflows/build.yml` eintippen. Den Inhalt aus dem Kasten unten einfügen, dann **Commit changes**.

```yaml
name: build
on: [push, workflow_dispatch]
jobs:
  build:
    runs-on: ubuntu-latest
    steps:
      - uses: actions/checkout@v4
      - uses: actions/setup-java@v4
        with:
          distribution: temurin
          java-version: '25'
      - uses: gradle/actions/setup-gradle@v4
        with:
          gradle-version: current
      - run: gradle build --stacktrace
      - uses: actions/upload-artifact@v4
        with:
          name: droptracker-jar
          path: build/libs/*.jar
```

5. Oben auf **Actions** klicken und den neuesten Lauf öffnen. Nach ein paar Minuten:
   - **Grüner Haken:** unten bei **Artifacts** `droptracker-jar` herunterladen und entpacken.
   - **Rotes X:** auf **build** klicken, den Schritt mit dem Fehler öffnen und mir die Zeilen mit `error:` oder `What went wrong` schicken.

## 2. Installieren

1. Fabric Loader für **26.2** installieren: https://fabricmc.net/use/
2. **Fabric API** für 26.2 herunterladen (Modrinth oder CurseForge).
3. Fabric API und `droptracker-1.0.0.jar` in den Ordner `mods` legen (Windows: `Win+R`, `%appdata%\.minecraft\mods`).
4. Im Launcher das Fabric-Profil starten.

## 3. Bedienung

| Taste / Befehl | Wirkung |
|---|---|
| `O` oder `/dt` | Menü öffnen |
| `H` | Anzeige ein/aus |
| `J` / `K` | Versuch +1 / -1 beim aktuellen Grind |
| `/dt mf 250` | Magic Find setzen (geht auch unten im Menü) |
| `/dt rate 0.25` | Chance (in %) des gewählten Drops korrigieren |
| `/dt attempts 40` | Versuche des gewählten Drops setzen |
| `/dt debug` | Chat-Zeilen ins Log schreiben |

Im Menü:
- **Klick auf den Namen:** diesen Drop grinden.
- **Klick auf das Kästchen:** manuell abhaken oder Haken entfernen (Entfernen setzt die Anzahl auf 0).
- **Rechtsklick:** Drop +1.
- **Move HUD:** Anzeige verschieben, mit dem Mausrad vergrößern.

**Odds:** Versuche seit dem letzten Drop × Chance. Bei 50 % Chance und 4 Versuchen ohne Drop sind das 200 %.

## 4. Was automatisch geht und was nicht

Die Chat-Texte für die Erkennung stammen aus meinem Wissensstand und sind **nicht im Spiel getestet**.

| Bereich | Versuch wird gezählt durch |
|---|---|
| Slayer | Meldung "Slayer Quest Complete" / "Boss Slain" |
| Dungeons | "Team Score" am Ende (Etage aus der Eintrittsmeldung; Master Mode zählt zur gleichen Etage) |
| Kuudra, Drachen, Golem, Arachne | "... DOWN!"-Meldung |
| Fishing | Angel war mindestens 2 Sekunden in Wasser/Lava und wurde eingeholt (auch ohne Fang) |
| Nucleus, Corpses | Loot-Meldung |
| Enderman, Squid, Magma Cube, Tarantula, Bal, Scatha | Mob, den du **direkt geschlagen** hast, stirbt (reine Fernkampf-/Ability-Kills fehlen) |
| Diana, Garden-Pests | Burrow- bzw. Pest-Meldung |
| Alles andere (im Tooltip "count with J / K") | von Hand |

Drops werden über Chat-Meldungen, Belohnungslisten und neue Items im Inventar erkannt. Items, die du aus Truhen oder Menüs nimmst, zählen nicht.

Wenn etwas nicht erkannt wird: `/dt debug` einschalten, die Situation wiederholen und mir die `[chat]`-Zeilen aus `.minecraft/logs/latest.log` schicken.

## 5. Zu den Chancen

- Hypixel hat im November 2026 Magic Find und viele Drop-Chancen geändert.
- Revenant, Tarantula und Sven (25 Drops) haben die **neuen** Werte aus deinem zweiten Screenshot.
- Alle anderen Werte stammen aus deiner Excel-Datei und können **veraltet** sein. Mit `/dt rate` kannst du sie korrigieren.
- Magic Find wird als `Chance × (1 + MF/100)` gerechnet, bei Slayer, Fishing und Misc (ohne Enchanting), nicht bei Dungeons, Kuudra und Mining. Diese Aufteilung ist meine Annahme. Pet Luck ist nicht berücksichtigt.

## Hinweis

Die Mod liest nur mit und klickt oder spielt nichts selbst. Mods auf Hypixel benutzt du trotzdem auf eigenes Risiko.

Dein Spielstand liegt in `.minecraft/config/droptracker.json`.
