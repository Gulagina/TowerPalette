package dev.gulag.towerpalette.core;

import net.minecraft.block.Block;
import net.minecraft.block.BlockState;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

import static dev.gulag.towerpalette.core.Lang.t;

/** Pattern pronto all'uso. Lo stesso codice serve per le anteprime e per costruire. Non e' thread-safe. */
public final class CompiledPattern {
    /** Contesto geometrico in cui il pattern viene calcolato. */
    public record Frame(double cx, double cz, double y0, double y1, double radius,
                        double scale, double rotation, double soft, int seed) {}

    private final String coords;
    @Nullable private final BlockMix base;
    private final List<Expr> tests = new ArrayList<>();
    private final List<BlockMix> mixes = new ArrayList<>();
    private final double[] vars = new double[Expr.VARS];

    public CompiledPattern(PatternDef def) {
        if (def == null || def.rules == null) throw new IllegalArgumentException(t("Missing pattern", "Pattern mancante"));
        coords = def.coords == null ? "" : def.coords;
        if (!Set.of("raw", "center", "normal").contains(coords)) {
            throw new IllegalArgumentException(t("coords must be raw, center or normal", "coords deve essere raw, center o normal"));
        }
        if (def.rules.size() > PatternDef.MAX_RULES) {
            throw new IllegalArgumentException(t("At most ", "Massimo ") + PatternDef.MAX_RULES + t(" rules", " regole"));
        }
        base = def.base == null || def.base.isBlank() ? null : BlockMix.parse(def.base);
        if (base == null && def.rules.isEmpty()) {
            throw new IllegalArgumentException(t("A base block or at least one rule is needed", "Serve un blocco di base o almeno una regola"));
        }
        for (int i = 0; i < def.rules.size(); i++) {
            PatternDef.Rule r = def.rules.get(i);
            try {
                if (r == null) throw new IllegalArgumentException(t("empty", "vuota"));
                tests.add(Expr.parse(r.when));
                mixes.add(BlockMix.parse(r.blocks));
            } catch (IllegalArgumentException e) {
                throw new IllegalArgumentException(t("Rule ", "Regola ") + (i + 1) + ": " + e.getMessage());
            }
        }
    }

    public Set<Block> blocks() {
        Set<Block> out = new LinkedHashSet<>();
        if (base != null) out.addAll(base.blocks());
        for (BlockMix m : mixes) out.addAll(m.blocks());
        return out;
    }

    /** Blocco per la posizione, o null se il pattern la lascia com'e'. */
    @Nullable
    public BlockState sample(Frame f, double wx, double wy, double wz, boolean floor) {
        int ix = (int) Math.floor(wx), iy = (int) Math.floor(wy), iz = (int) Math.floor(wz);
        double dx = wx - f.cx, dz = wz - f.cz, y = wy;
        if (f.soft > 0) {
            dx += (Expr.hash(ix, iy, iz, f.seed + 1) - 0.5) * 2 * f.soft;
            y += (Expr.hash(ix, iy, iz, f.seed + 2) - 0.5) * 2 * f.soft;
            dz += (Expr.hash(ix, iy, iz, f.seed + 3) - 0.5) * 2 * f.soft;
        }
        if (f.rotation != 0) {
            double c = Math.cos(Math.toRadians(f.rotation)), s = Math.sin(Math.toRadians(f.rotation));
            double rx = dx * c - dz * s;
            dz = dx * s + dz * c;
            dx = rx;
        }
        boolean normal = coords.equals("normal");
        double mid = (f.y0 + f.y1) / 2, half = Math.max(0.5, (f.y1 - f.y0) / 2), theta = Math.atan2(dz, dx);
        double[] v = vars;
        if (normal) {
            v[Expr.X] = dx / f.radius / f.scale;
            v[Expr.Y] = (y - mid) / half;
            v[Expr.Z] = dz / f.radius / f.scale;
        } else {
            boolean raw = coords.equals("raw");
            v[Expr.X] = dx / f.scale + (raw ? f.cx : 0);
            v[Expr.Y] = (raw ? y : y - mid) / f.scale;
            v[Expr.Z] = dz / f.scale + (raw ? f.cz : 0);
        }
        v[Expr.R] = Math.sqrt(dx * dx + dz * dz) / f.scale / (normal ? f.radius : 1);
        v[Expr.A] = theta;
        v[Expr.H] = f.y1 > f.y0 ? (y - f.y0) / (f.y1 - f.y0) : 0.5;
        if (floor) {
            v[Expr.U] = dx / f.scale;
            v[Expr.V] = dz / f.scale;
        } else {
            // Circonferenza arrotondata a un multiplo di 16: i motivi con periodo 2, 4, 8 o 16 si chiudono senza giunta.
            double turns = Math.max(1, Math.round(2 * Math.PI * f.radius / f.scale / 16)) * 16;
            v[Expr.U] = (theta / (2 * Math.PI) + 0.5) * turns;
            v[Expr.V] = (y - f.y0) / f.scale;
        }
        v[Expr.RANDOM] = Expr.hash(ix, iy, iz, f.seed + 4);
        BlockMix chosen = base;
        for (int i = tests.size() - 1; i >= 0; i--) {
            if (tests.get(i).test(v)) { chosen = mixes.get(i); break; }
        }
        return chosen == null ? null : chosen.pick(Expr.hash(ix, iy, iz, f.seed));
    }
}
