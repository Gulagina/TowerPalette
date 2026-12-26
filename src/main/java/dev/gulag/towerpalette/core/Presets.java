package dev.gulag.towerpalette.core;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Objects;

import static dev.gulag.towerpalette.core.Lang.t;

/** Preset inclusi nella mod. */
public final class Presets {
    public static final Gson GSON = new GsonBuilder().disableHtmlEscaping().create();

    public record Palette(String name, List<String> blocks) {}

    public record Shape(String name, String formula) {}

    private record Data(List<PatternDef> patterns, List<Palette> palettes, List<Shape> shapes) {}

    /** Torre pronta da piazzare. Quote e centro sono relativi all'angolo minimo della schematic. */
    public record TowerPreset(String id, String name, String file, double cx, double cz, int radius, int yMin, int yMax,
                              double[] spawn, List<Band> segments) {}

    public record Band(String name, int y0, int y1, int radius, String pattern) {}

    /** Le stesse cose due volte, coi nomi in inglese e in italiano: nei file sono scritti "inglese|italiano". */
    private static final Data ENGLISH = read("presets.json", Data.class, 0), ITALIAN = read("presets.json", Data.class, 1);
    private static final List<TowerPreset> TOWERS_ENGLISH = List.of(read("towers.json", TowerPreset[].class, 0));
    private static final List<TowerPreset> TOWERS_ITALIAN = List.of(read("towers.json", TowerPreset[].class, 1));

    private Presets() {}

    private static <T> T read(String file, Class<T> type, int language) {
        try (var in = new InputStreamReader(Objects.requireNonNull(Presets.class.getResourceAsStream("/towerpalette/" + file)), StandardCharsets.UTF_8)) {
            JsonElement json = JsonParser.parseReader(in);
            pickNames(json, language);
            return GSON.fromJson(json, type);
        } catch (IOException e) {
            throw new IllegalStateException(file + " is unreadable", e);
        }
    }

    private static void pickNames(JsonElement e, int language) {
        if (e.isJsonArray()) e.getAsJsonArray().forEach(x -> pickNames(x, language));
        if (!e.isJsonObject()) return;
        JsonObject o = e.getAsJsonObject();
        o.entrySet().forEach(x -> pickNames(x.getValue(), language));
        if (!o.has("name")) return;
        String[] names = o.get("name").getAsString().split("\\|");
        o.addProperty("name", names[Math.min(language, names.length - 1)]);
    }

    private static Data data() { return Lang.italian() ? ITALIAN : ENGLISH; }

    /** La palette con quel nome, in una delle due lingue. */
    public static Palette palette(String name) {
        for (Data d : List.of(ENGLISH, ITALIAN)) for (Palette p : d.palettes) if (p.name.equalsIgnoreCase(name)) return p;
        throw new IllegalArgumentException(t("Unknown palette: ", "Palette inesistente: ") + name);
    }

    public static List<PatternDef> patterns() { return data().patterns; }

    public static List<Palette> palettes() { return data().palettes; }

    public static List<Shape> shapes() { return data().shapes; }

    public static List<TowerPreset> towers() { return Lang.italian() ? TOWERS_ITALIAN : TOWERS_ENGLISH; }

    public static TowerPreset tower(String id) {
        for (TowerPreset p : towers()) if (p.id.equals(id)) return p;
        throw new IllegalArgumentException(t("Unknown tower: ", "Torre inesistente: ") + id);
    }

    public static PatternDef pattern(String id) {
        for (PatternDef p : data().patterns) if (p.id.equals(id)) return p;
        throw new IllegalArgumentException(t("Unknown pattern: ", "Pattern inesistente: ") + id);
    }
}
