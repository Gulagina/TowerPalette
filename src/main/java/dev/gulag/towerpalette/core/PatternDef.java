package dev.gulag.towerpalette.core;

import java.util.ArrayList;
import java.util.List;

/** Un preset: blocco di base piu' regole in ordine. Vince l'ultima regola vera, come con //g in sequenza. */
public final class PatternDef {
    public static final int MAX_RULES = 6;

    public String id = "";
    public String name = "";
    /** wall | floor: serve solo per l'anteprima e i filtri. */
    public String kind = "wall";
    /** raw = coordinate mondo (//g -r), center = dal centro (//g -c), normal = -1..1 (//g senza flag). */
    public String coords = "center";
    /** Vuoto = lascia i blocchi esistenti dove nessuna regola e' vera. */
    public String base = "";
    public List<Rule> rules = new ArrayList<>();

    public static final class Rule {
        public String when = "";
        public String blocks = "";

        public Rule() {}

        public Rule(String when, String blocks) { this.when = when; this.blocks = blocks; }
    }

    public PatternDef copy() {
        PatternDef p = new PatternDef();
        p.id = id; p.name = name; p.kind = kind; p.coords = coords; p.base = base;
        for (Rule r : rules) p.rules.add(new Rule(r.when, r.blocks));
        return p;
    }

    /** Solo blocchi a caso, senza formule: la base e' l'elenco dei blocchi. */
    public boolean isRandom() { return rules.isEmpty(); }

    public int layers() { return rules.size() + 1; }

    public String layer(int i) { return i == 0 ? base : rules.get(i - 1).blocks; }

    public void setLayer(int i, String blocks) {
        if (i == 0) base = blocks; else rules.get(i - 1).blocks = blocks;
    }

    /** Distribuisce i colori di una palette sui livelli del pattern. Quello casuale li prende tutti. */
    public void applyPalette(List<String> colors) {
        if (isRandom()) {
            base = String.join(",", colors);
            return;
        }
        int first = base.isBlank() ? 1 : 0, n = layers() - first;
        for (int i = 0; i < n; i++) {
            int c = n == 1 ? 0 : (int) Math.round(i * (colors.size() - 1) / (double) (n - 1));
            setLayer(first + i, colors.get(c));
        }
    }
}
