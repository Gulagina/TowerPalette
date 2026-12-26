package dev.gulag.towerpalette.core;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;

import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Objects;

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

    private static final Data DATA = read("presets.json", Data.class);
    private static final List<TowerPreset> TOWERS = List.of(read("towers.json", TowerPreset[].class));

    private Presets() {}

    private static <T> T read(String file, Class<T> type) {
        try (var in = new InputStreamReader(Objects.requireNonNull(Presets.class.getResourceAsStream("/towerpalette/" + file)), StandardCharsets.UTF_8)) {
            return GSON.fromJson(in, type);
        } catch (IOException e) {
            throw new IllegalStateException(file + " illeggibile", e);
        }
    }

    public static List<PatternDef> patterns() { return DATA.patterns; }

    public static List<Palette> palettes() { return DATA.palettes; }

    public static List<Shape> shapes() { return DATA.shapes; }

    public static List<TowerPreset> towers() { return TOWERS; }

    public static TowerPreset tower(String id) {
        for (TowerPreset t : TOWERS) if (t.id.equals(id)) return t;
        throw new IllegalArgumentException("Torre inesistente: " + id);
    }

    public static PatternDef pattern(String id) {
        for (PatternDef p : DATA.patterns) if (p.id.equals(id)) return p;
        throw new IllegalArgumentException("Pattern inesistente: " + id);
    }
}
