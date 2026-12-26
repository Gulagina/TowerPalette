package dev.gulag.towerpalette.core;

import java.util.ArrayList;
import java.util.List;

import static dev.gulag.towerpalette.core.Lang.t;

/** Descrizione della torre salvata nel mondo. */
public final class Tower {
    public double cx, cz;
    public int yMin, yMax, radius;
    /** Dall'alto verso il basso. */
    public List<Segment> segments = new ArrayList<>();
    public List<Module> modules = new ArrayList<>();
    /** Bordi protetti dai pattern: anelli dei buchi e contorno dello spawn. */
    public List<Trim> trims = new ArrayList<>();
    /** Falso finche' ostacoli, anelli e contorno non sono stati cercati nel mondo. */
    public boolean scanned;

    /** Fascia verticale della torre a cui si applica un pattern. */
    public static final class Segment {
        public String id = "", name = "";
        public int y0, y1, radius;
        /** all | wall | floor */
        public String surface = "all";
        public double scale = 1, rotation, soft;
        public int seed;
        /** Blocchi sostituibili separati da virgola. Vuoto = tutti i cubi pieni opachi. */
        public String mask = "";
        /** Pattern dei muri. */
        public PatternDef pattern;
        /** Pattern dei piani. */
        public PatternDef floorPattern;
        /** Blocchi usati dall'ultima applicazione: restano ridipingibili anche se trasparenti. */
        public String applied = "";

        /** Le torri salvate dalla 1.0.0 avevano un pattern solo, valido per muri e piani. */
        public void upgrade() { if (floorPattern == null && pattern != null) floorPattern = pattern.copy(); }

        public CompiledPattern.Frame frame(Tower t) {
            return new CompiledPattern.Frame(t.cx, t.cz, y0, y1, radius, scale, rotation, soft, seed);
        }
    }

    /** Ostacolo spostabile dentro la torre: lava, slime, end rod, vetri. */
    public static final class Module {
        public String id = "", name = "";
        public int y, height = 1, radius;
        public String blocks = "lava";
        /** Formula con coordinate normalizzate: r=1 al bordo del modulo. */
        public String shape = "r>0.45";
        public boolean placed;
        /** Tutto cio' che sta nel volume del modulo gli appartiene, qualunque blocco sia. Altrimenti conta placedBlocks. */
        public boolean whole;
        /** Dati dei blocchi realmente presenti nel mondo, validi se placed. */
        public String placedBlocks = "";
        public int placedHeight, placedRadius;
    }

    /** Bordo di blocchi fissi, tutti alla stessa Y. */
    public static final class Trim {
        public String id = "";
        /** ring = anello attorno a un buco, contour = contorno dello spawn */
        public String kind = "ring";
        public int y, radius;
        public String blocks = "quartz_block";
        /** x e z alternati. */
        public int[] cells = {};
        /** Indici delle celle che erano vuote prima del contorno. */
        public int[] added = {};

        public int size() { return cells.length / 2; }

        public int x(int i) { return cells[2 * i]; }

        public int z(int i) { return cells[2 * i + 1]; }

        public boolean isContour() { return "contour".equals(kind); }
    }

    /** Il segmento piu' alto, cioe' lo spawn. */
    public Segment top() {
        Segment best = null;
        for (Segment s : segments) if (best == null || s.y1 > best.y1) best = s;
        return best;
    }

    /** Segmenti piu' sottili appoggiati sopra a questo: dove si sovrappongono vincono loro, in qualunque ordine si applichi. */
    public List<Segment> above(Segment s) {
        List<Segment> out = new ArrayList<>();
        boolean after = false;
        for (Segment o : segments) {
            if (o.id.equals(s.id)) { after = true; continue; }
            int d = (o.y1 - o.y0) - (s.y1 - s.y0);
            if (o.y0 <= s.y1 && o.y1 >= s.y0 && (d < 0 || d == 0 && after)) out.add(o);
        }
        return out;
    }

    /** @param distance dal centro della torre */
    public static boolean covered(List<Segment> above, int y, double distance, boolean floor) {
        for (Segment o : above) {
            if (y >= o.y0 && y <= o.y1 && distance < o.radius + 0.5 && !o.surface.equals(floor ? "wall" : "floor")) return true;
        }
        return false;
    }

    public Trim trim(String id) {
        for (Trim t : trims) if (t.id.equals(id)) return t;
        throw new IllegalArgumentException(t("Unknown trim: ", "Bordo inesistente: ") + id);
    }

    /** Bordi alla quota del segmento. */
    public List<Trim> trims(Segment s, boolean contour) {
        List<Trim> out = new ArrayList<>();
        for (Trim t : trims) if (t.isContour() == contour && t.y >= s.y0 && t.y <= s.y1) out.add(t);
        return out;
    }

    public Segment segment(String id) {
        for (Segment s : segments) if (s.id.equals(id)) return s;
        throw new IllegalArgumentException(t("Unknown segment: ", "Segmento inesistente: ") + id);
    }

    public Module module(String id) {
        for (Module m : modules) if (m.id.equals(id)) return m;
        throw new IllegalArgumentException(t("Unknown module: ", "Modulo inesistente: ") + id);
    }
}
