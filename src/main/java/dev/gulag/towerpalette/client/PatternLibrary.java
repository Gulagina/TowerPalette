package dev.gulag.towerpalette.client;

import com.google.gson.JsonParseException;
import dev.gulag.towerpalette.TowerPaletteMod;
import dev.gulag.towerpalette.core.BlockMix;
import dev.gulag.towerpalette.core.CompiledPattern;
import dev.gulag.towerpalette.core.PatternDef;
import dev.gulag.towerpalette.core.Presets;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.text.Normalizer;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;

import static dev.gulag.towerpalette.core.Lang.t;

/** Preset inclusi piu' quelli personali in config/towerpalette/patterns/*.json. */
public final class PatternLibrary {
    private static final Pattern WE_LINE = Pattern.compile("^//(set|g|gen|generate)\\s+(.+)$");
    /** $p=testo, ma non la regola $p==0 blocco. */
    private static final Pattern MACRO = Pattern.compile("^\\$([a-z])=(?!=)(.*)$"), MACRO_USE = Pattern.compile("\\$(.?)");
    private static List<PatternDef> custom;

    private PatternLibrary() {}

    private static Path dir() { return Config.dir().resolve("patterns"); }

    public static List<PatternDef> custom() {
        if (custom != null) return custom;
        custom = new ArrayList<>();
        if (!Files.isDirectory(dir())) return custom;
        try (Stream<Path> files = Files.list(dir())) {
            for (Path f : files.filter(p -> p.toString().endsWith(".json")).sorted().toList()) {
                try {
                    PatternDef p = Presets.GSON.fromJson(Files.readString(f), PatternDef.class);
                    new CompiledPattern(p);
                    p.id = f.getFileName().toString().replaceFirst("\\.json$", "");
                    custom.add(p);
                } catch (IOException | JsonParseException | IllegalArgumentException e) {
                    TowerPaletteMod.LOGGER.warn("Preset {} ignored: {}", f.getFileName(), e.getMessage());
                }
            }
        } catch (IOException e) {
            TowerPaletteMod.LOGGER.error("Preset folder is unreadable", e);
        }
        return custom;
    }

    /** Prima i personali, poi quelli inclusi. */
    public static List<PatternDef> all() {
        List<PatternDef> out = new ArrayList<>(custom());
        out.addAll(Presets.patterns());
        return out;
    }

    public static boolean isCustom(String id) { return custom().stream().anyMatch(p -> p.id.equals(id)); }

    public static PatternDef get(String id) {
        return all().stream().filter(p -> p.id.equals(id)).findFirst()
                .orElseThrow(() -> new IllegalArgumentException(t("Unknown pattern: ", "Pattern inesistente: ") + id));
    }

    /** Crea o aggiorna un preset personale. I preset inclusi non si sovrascrivono: ne nasce una copia. */
    public static PatternDef save(PatternDef source) {
        PatternDef p = source.copy();
        if (p.name == null || p.name.isBlank() || p.name.length() > 40) throw new IllegalArgumentException(t("A name is needed (max 40 characters)", "Serve un nome (max 40 caratteri)"));
        if (!"floor".equals(p.kind)) p.kind = "wall";
        new CompiledPattern(p);
        if (!isCustom(p.id)) {
            String slug = Normalizer.normalize(p.name, Normalizer.Form.NFD).toLowerCase(Locale.ROOT)
                    .replaceAll("\\p{M}", "").replaceAll("[^a-z0-9]+", "_").replaceAll("^_+|_+$", "");
            String base = "custom_" + (slug.isEmpty() ? "pattern" : slug);
            p.id = base;
            for (int i = 2; isCustom(p.id); i++) p.id = base + "_" + i;
        }
        try {
            Files.createDirectories(dir());
            Files.writeString(dir().resolve(p.id + ".json"), Presets.GSON.toJson(p));
        } catch (IOException e) {
            throw new IllegalStateException(t("Could not save the preset: ", "Salvataggio del preset non riuscito: ") + e.getMessage());
        }
        custom().removeIf(x -> x.id.equals(p.id));
        custom().add(p);
        custom().sort(Comparator.comparing(x -> x.id));
        return p;
    }

    /**
     * Aggiunge un pattern scritto in forma compatta, che sta nei 256 caratteri della chat:
     * {@code nome;$p=testo;base;formula blocchi;formula blocchi;!}. $p e' una sigla: da li' in poi vale il suo testo.
     * @floor, @raw e @normal cambiano tipo e coordinate. Il ! finale prova che la chat non ha tagliato il comando.
     * Non tocca mai i preset esistenti; se e' identico a uno di loro lo riusa.
     */
    public static PatternDef addCompact(String text) {
        List<String> fields = new ArrayList<>(List.of(text.trim().split("\\s*;\\s*")));
        if (fields.size() < 3 || !fields.remove(fields.size() - 1).equals("!")) {
            throw new IllegalArgumentException(t("Command cut off: it must end with ;! and fit in 256 characters", "Comando tagliato: deve finire con ;! e stare in 256 caratteri"));
        }
        PatternDef p = new PatternDef();
        p.name = fields.remove(0);
        Map<String, String> macros = new HashMap<>();
        boolean based = false;
        for (String raw : fields) {
            Matcher m = MACRO.matcher(raw);
            boolean macro = m.matches();
            String field = expand(macro ? m.group(2) : raw, macros).replaceAll("\\s*,\\s*", ",");
            if (macro) macros.put(m.group(1), field);
            else if (field.startsWith("@")) {
                switch (field) {
                    case "@floor", "@wall" -> p.kind = field.substring(1);
                    case "@raw", "@center", "@normal" -> p.coords = field.substring(1);
                    default -> throw new IllegalArgumentException(t("Unknown option: ", "Opzione sconosciuta: ") + field);
                }
            } else if (!based) {
                p.base = field;
                based = true;
            } else {
                int space = field.lastIndexOf(' ');
                if (space < 0) throw new IllegalArgumentException(t("Rule ", "Regola ") + (p.rules.size() + 1) + t(": needs formula, space, blocks", ": serve formula, spazio, blocchi"));
                p.rules.add(new PatternDef.Rule(field.substring(0, space).trim(), field.substring(space + 1)));
            }
        }
        new CompiledPattern(p);
        for (PatternDef x : custom()) {
            p.id = x.id;
            if (Presets.GSON.toJson(p).equals(Presets.GSON.toJson(x))) return x;
        }
        p.id = "";
        return save(p);
    }

    private static String expand(String text, Map<String, String> macros) {
        Matcher m = MACRO_USE.matcher(text);
        StringBuilder out = new StringBuilder();
        int end = 0;
        while (m.find()) {
            String value = macros.get(m.group(1));
            if (value == null) throw new IllegalArgumentException(t("Undefined shorthand: $", "Sigla non definita: $") + m.group(1));
            out.append(text, end, m.start()).append(value);
            end = m.end();
            if (out.length() > BlockMix.MAX_LENGTH) throw new IllegalArgumentException(t("Pattern too long", "Pattern troppo lungo"));
        }
        return out.append(text, end, text.length()).toString();
    }

    public static void delete(String id) {
        if (!isCustom(id)) throw new IllegalArgumentException(t("Only custom presets can be deleted", "Si eliminano solo i preset personali"));
        try {
            Files.deleteIfExists(dir().resolve(id + ".json"));
        } catch (IOException e) {
            throw new IllegalStateException(t("Could not delete: ", "Eliminazione non riuscita: ") + e.getMessage());
        }
        custom().removeIf(p -> p.id.equals(id));
    }

    /** Traduce righe //set e //g di WorldEdit in un pattern. Le altre righe vengono ignorate. */
    public static PatternDef fromWorldEdit(String text) {
        PatternDef p = new PatternDef();
        String coords = null;
        for (String raw : text.split("\\R")) {
            Matcher m = WE_LINE.matcher(raw.trim());
            if (!m.matches()) continue;
            if (m.group(1).equals("set")) {
                p.base = m.group(2).trim();
                continue;
            }
            String rest = m.group(2).trim(), mode = "normal";
            while (rest.startsWith("-") && rest.contains(" ")) {
                String flags = rest.substring(0, rest.indexOf(' '));
                if (flags.contains("r")) mode = "raw";
                else if (flags.contains("c") || flags.contains("o")) mode = "center";
                rest = rest.substring(flags.length()).trim();
            }
            int space = rest.indexOf(' ');
            if (space < 0) throw new IllegalArgumentException(t("Missing formula: ", "Manca la formula: ") + raw.trim());
            if (coords != null && !coords.equals(mode)) throw new IllegalArgumentException(t("//g lines with different flags (-r, -c): import them separately", "Righe //g con flag diversi (-r, -c): importale separate"));
            coords = mode;
            p.rules.add(new PatternDef.Rule(rest.substring(space + 1).trim(), rest.substring(0, space)));
        }
        if (p.base.isEmpty() && p.rules.isEmpty()) throw new IllegalArgumentException(t("The clipboard has no //set or //g lines", "Negli appunti non ci sono righe //set o //g"));
        if (coords != null) p.coords = coords;
        new CompiledPattern(p);
        return p;
    }
}
