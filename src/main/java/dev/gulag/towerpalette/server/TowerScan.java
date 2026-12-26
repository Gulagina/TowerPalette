package dev.gulag.towerpalette.server;

import dev.gulag.towerpalette.core.BlockMix;
import dev.gulag.towerpalette.core.Expr;
import dev.gulag.towerpalette.core.Tower;
import it.unimi.dsi.fastutil.longs.LongArrayFIFOQueue;
import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import it.unimi.dsi.fastutil.longs.LongSet;
import net.minecraft.block.Block;
import net.minecraft.block.BlockState;
import net.minecraft.block.Blocks;
import net.minecraft.block.StairsBlock;
import net.minecraft.block.enums.StairShape;
import net.minecraft.registry.Registries;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Direction;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

import static dev.gulag.towerpalette.core.Lang.t;

/** Riconosce nella torre gia' costruita gli ostacoli (moduli), gli anelli dei buchi e il contorno dello spawn. */
final class TowerScan {
    private static final int MIN_CELLS = 8, MAX_THICKNESS = 32, GARDEN = 8;
    private static final Map<String, String> COLORS = Map.ofEntries(Map.entry("white", "bianco"), Map.entry("orange", "arancio"),
            Map.entry("magenta", "magenta"), Map.entry("light_blue", "azzurro"), Map.entry("yellow", "giallo"), Map.entry("lime", "lime"),
            Map.entry("pink", "rosa"), Map.entry("gray", "grigio"), Map.entry("light_gray", "grigio"), Map.entry("cyan", "ciano"),
            Map.entry("purple", "viola"), Map.entry("blue", "blu"), Map.entry("brown", "marrone"), Map.entry("green", "verde"),
            Map.entry("red", "rosso"), Map.entry("black", "nero"));

    private final ServerWorld world;
    private final Tower tower;

    TowerScan(ServerWorld world, Tower tower) {
        this.world = world;
        this.tower = tower;
    }

    /** Livelli consecutivi occupati da un ostacolo. cells = il livello piu' pieno. */
    private record Run(int y0, int y1, int cells, Map<Block, Integer> blocks) {
        Run join(Run o) {
            Map<Block, Integer> all = new LinkedHashMap<>(blocks);
            o.blocks.forEach((b, n) -> all.merge(b, n, Integer::sum));
            return new Run(Math.min(y0, o.y0), Math.max(y1, o.y1), Math.max(cells, o.cells), all);
        }
    }

    private boolean full(int x, int y, int z) {
        BlockPos pos = new BlockPos(x, y, z);
        return world.getBlockState(pos).isOpaqueFullCube(world, pos);
    }

    private double distance(int x, int z) { return Math.hypot(x - tower.cx, z - tower.cz); }

    /** Aggiunge moduli e anelli trovati e, se manca, il contorno dello spawn. */
    void run() {
        int inside = interior(tower.yMin, tower.yMax), radius = Math.max(1, inside < 0 ? tower.radius - 3 : inside);
        rings(radius);
        if (tower.trims.stream().noneMatch(Tower.Trim::isContour)) contour();
        modules(radius);
    }

    /** Fin dove puo' arrivare un modulo a questa quota: il muro appartiene alla torre. Lo spawn puo' essere piu' largo. */
    int moduleLimit(int y) {
        int inside = interior(tower.yMin, tower.yMax);
        Tower.Segment top = tower.top();
        if (inside > 0 && top != null && y >= top.y0 && y <= top.y1) inside = Math.max(inside, interior(top.y0, top.y1));
        return inside > 0 ? inside : Integer.MAX_VALUE;
    }

    /** Raggio dello spazio vuoto dentro il muro, il piu' frequente tra due quote. -1 se non ci sono muri. */
    private int interior(int y0, int y1) {
        Map<Integer, Integer> votes = new HashMap<>();
        for (int y = y0; y <= y1; y++) {
            double near = Double.MAX_VALUE;
            int hits = 0;
            for (int i = 0; i < 32; i++) {
                double a = i * Math.PI / 16;
                for (int d = 3; d <= tower.radius + 1; d++) {
                    int x = (int) Math.floor(tower.cx + 0.5 + Math.cos(a) * d), z = (int) Math.floor(tower.cz + 0.5 + Math.sin(a) * d);
                    if (!full(x, y, z)) continue;
                    near = Math.min(near, distance(x, z));
                    hits++;
                    break;
                }
            }
            if (hits >= 28) votes.merge((int) Math.floor(near - 0.49), 1, Integer::sum);
        }
        return votes.entrySet().stream().max(Map.Entry.comparingByValue()).map(Map.Entry::getKey).orElse(-1);
    }

    // ---- moduli ----

    private void modules(int radius) {
        List<Run> runs = new ArrayList<>();
        Run open = null;
        for (int y = tower.yMin; y <= tower.yMax + 1; y++) {
            int at = y;
            boolean ledge = tower.trims.stream().anyMatch(t -> t.isContour() && t.y == at);
            Run level = y > tower.yMax || ledge ? null : level(y, radius);
            if (level != null) open = open == null ? level : open.join(level);
            else if (open != null) { runs.add(open); open = null; }
        }
        // Il giardino sul fondo e gli elementi troppo alti non sono ostacoli da spostare.
        runs.removeIf(r -> r.y0 < tower.yMin + GARDEN || r.y1 - r.y0 >= MAX_THICKNESS);
        // Travi sottili a pochi blocchi l'una dall'altra formano un modulo solo.
        for (int i = 0; i + 1 < runs.size(); ) {
            Run a = runs.get(i), b = runs.get(i + 1);
            if (b.y0 - a.y1 <= 5 && a.cells <= radius * 4 && b.cells <= radius * 4 && b.y1 - a.y0 < MAX_THICKNESS) {
                runs.set(i, a.join(b));
                runs.remove(i + 1);
            } else {
                i++;
            }
        }
        runs.sort(Comparator.comparingInt((Run r) -> -r.y0));
        for (Run r : runs) {
            if (tower.modules.stream().anyMatch(m -> m.placed && m.y <= r.y1 && m.y + m.placedHeight > r.y0)) continue;
            Tower.Module m = new Tower.Module();
            m.id = TowerServer.newId();
            m.name = name(r, radius);
            m.y = r.y0;
            m.height = m.placedHeight = r.y1 - r.y0 + 1;
            m.radius = m.placedRadius = radius;
            m.blocks = m.placedBlocks = names(r.blocks);
            m.placed = m.whole = true;
            tower.modules.add(m);
        }
    }

    private Run level(int y, int radius) {
        Map<Block, Integer> found = new LinkedHashMap<>();
        BlockPos.Mutable pos = new BlockPos.Mutable();
        int n = 0;
        boolean central = false;
        for (int x = (int) Math.floor(tower.cx - radius); x <= tower.cx + radius; x++) {
            for (int z = (int) Math.floor(tower.cz - radius); z <= tower.cz + radius; z++) {
                double d = distance(x, z);
                if (d >= radius + 0.5) continue;
                BlockState s = world.getBlockState(pos.set(x, y, z));
                if (s.isAir()) continue;
                n++;
                central |= d < radius * 0.8; // un cornicione attaccato al muro non e' un ostacolo
                found.merge(s.getBlock(), 1, Integer::sum);
            }
        }
        return n >= MIN_CELLS && central ? new Run(y, y, n, found) : null;
    }

    /** I blocchi piu' presenti, dal piu' frequente. */
    static String names(Map<Block, Integer> blocks) {
        return blocks.entrySet().stream().sorted(Map.Entry.<Block, Integer>comparingByValue().reversed()).limit(8)
                .map(e -> Registries.BLOCK.getId(e.getKey()).toString()).collect(Collectors.joining(","));
    }

    private static String name(Run r, int radius) {
        Map<Block, Integer> b = r.blocks;
        Block top = b.entrySet().stream().max(Map.Entry.comparingByValue()).orElseThrow().getKey();
        String id = Registries.BLOCK.getId(top).getPath();
        if (b.containsKey(Blocks.POINTED_DRIPSTONE)) return t("Spikes", "Punte");
        if (b.containsKey(Blocks.END_ROD)) return "End rod";
        if (r.cells <= radius * 4 && r.y1 - r.y0 > 3) return t("Beams", "Travi");
        Block glass = b.entrySet().stream().filter(e -> Registries.BLOCK.getId(e.getKey()).getPath().endsWith("_stained_glass"))
                .max(Map.Entry.comparingByValue()).map(Map.Entry::getKey).orElse(null);
        if (glass != null) {
            String color = Registries.BLOCK.getId(glass).getPath().replace("_stained_glass", "");
            boolean pane = r.cells > radius * radius;
            String english = color.replace('_', ' ') + (pane ? " glass" : " ring");
            return t(english.substring(0, 1).toUpperCase() + english.substring(1), (pane ? "Vetro " : "Anello ") + COLORS.getOrDefault(color, ""));
        }
        boolean lava = b.containsKey(Blocks.LAVA), slime = b.containsKey(Blocks.SLIME_BLOCK);
        if (lava || slime) return lava && slime ? t("Slime and lava", "Slime e lava") : lava ? "Lava" : "Slime";
        String text = id.replace('_', ' ');
        return text.substring(0, 1).toUpperCase() + text.substring(1, Math.min(40, text.length()));
    }

    // ---- anelli ----

    /** Anello = gruppo di cubi pieni alla stessa Y, piccolo, staccato dal muro e con un buco in mezzo. */
    private void rings(int radius) {
        for (int y = tower.yMin; y <= tower.yMax; y++) {
            LongOpenHashSet left = new LongOpenHashSet();
            for (int x = (int) Math.floor(tower.cx - radius); x <= tower.cx + radius; x++) {
                for (int z = (int) Math.floor(tower.cz - radius); z <= tower.cz + radius; z++) {
                    if (distance(x, z) < radius + 0.5 && full(x, y, z)) left.add(BlockPos.asLong(x, y, z));
                }
            }
            while (!left.isEmpty()) {
                List<Long> group = component(left);
                if (group.size() < MIN_CELLS || !hollow(group, Math.max(8, radius / 2))) continue;
                Tower.Trim t = trim("ring", y, group);
                if (free(t)) tower.trims.add(t);
            }
        }
    }

    /** Nessun altro bordo occupa le stesse celle. */
    private boolean free(Tower.Trim t) {
        LongSet cells = cells(t);
        for (Tower.Trim o : tower.trims) if (cells(o).longStream().anyMatch(cells::contains)) return false;
        return true;
    }

    private static List<Long> component(LongOpenHashSet left) {
        List<Long> out = new ArrayList<>();
        LongArrayFIFOQueue queue = new LongArrayFIFOQueue();
        long first = left.iterator().nextLong();
        left.remove(first);
        queue.enqueue(first);
        while (!queue.isEmpty()) {
            long p = queue.dequeueLong();
            out.add(p);
            for (int dx = -1; dx <= 1; dx++) {
                for (int dz = -1; dz <= 1; dz++) {
                    long q = BlockPos.add(p, dx, 0, dz);
                    if (left.remove(q)) queue.enqueue(q);
                }
            }
        }
        return out;
    }

    private static boolean hollow(List<Long> group, int maxSize) {
        int x0 = Integer.MAX_VALUE, x1 = Integer.MIN_VALUE, z0 = Integer.MAX_VALUE, z1 = Integer.MIN_VALUE;
        for (long p : group) {
            x0 = Math.min(x0, BlockPos.unpackLongX(p));
            x1 = Math.max(x1, BlockPos.unpackLongX(p));
            z0 = Math.min(z0, BlockPos.unpackLongZ(p));
            z1 = Math.max(z1, BlockPos.unpackLongZ(p));
        }
        int w = x1 - x0 + 3, l = z1 - z0 + 3; // con un bordo vuoto tutto attorno
        if (w - 2 > maxSize || l - 2 > maxSize) return false;
        boolean[] seen = new boolean[w * l];
        for (long p : group) seen[BlockPos.unpackLongX(p) - x0 + 1 + (BlockPos.unpackLongZ(p) - z0 + 1) * w] = true;
        List<Integer> stack = new ArrayList<>(List.of(0));
        seen[0] = true;
        while (!stack.isEmpty()) {
            int k = stack.remove(stack.size() - 1), x = k % w, z = k / w;
            int[][] near = {{x + 1, z}, {x - 1, z}, {x, z + 1}, {x, z - 1}};
            for (int[] q : near) {
                if (q[0] < 0 || q[1] < 0 || q[0] >= w || q[1] >= l || seen[q[0] + q[1] * w]) continue;
                seen[q[0] + q[1] * w] = true;
                stack.add(q[0] + q[1] * w);
            }
        }
        for (boolean b : seen) if (!b) return true;
        return false;
    }

    private Tower.Trim trim(String kind, int y, List<Long> cells) {
        Tower.Trim t = new Tower.Trim();
        t.id = TowerServer.newId();
        t.kind = kind;
        t.y = y;
        t.cells = new int[cells.size() * 2];
        Set<Block> blocks = new HashSet<>();
        for (int i = 0; i < cells.size(); i++) {
            BlockPos p = BlockPos.fromLong(cells.get(i));
            t.cells[2 * i] = p.getX();
            t.cells[2 * i + 1] = p.getZ();
            blocks.add(world.getBlockState(p).getBlock());
        }
        // Un pattern puo' averlo gia' ridipinto: se non e' di quarzo, tornera' di quarzo alla prossima applicazione.
        String only = Registries.BLOCK.getId(blocks.iterator().next()).getPath();
        t.blocks = blocks.size() == 1 && only.contains("quartz") ? only : "quartz_block";
        return t;
    }

    // ---- contorno ----

    /** Orlo interno del cornicione dello spawn: il primo cerchio completo con il vuoto sopra e sotto. @return true se trovato */
    boolean contour() {
        Tower.Segment top = tower.top();
        if (top == null) return false;
        for (int y = top.y1; y >= top.y0; y--) {
            boolean before = true; // il cerchio precedente era gia' pieno
            for (int k = 4; k <= top.radius; k++) {
                List<Long> ring = circle(y, k), ledge = new ArrayList<>();
                int solid = 0;
                for (long p : ring) {
                    BlockPos pos = BlockPos.fromLong(p);
                    if (!full(pos.getX(), y, pos.getZ()) && !(world.getBlockState(pos).getBlock() instanceof StairsBlock)) continue;
                    solid++;
                    if (!full(pos.getX(), y + 1, pos.getZ()) && !full(pos.getX(), y - 1, pos.getZ())) ledge.add(p);
                }
                if (!before && ledge.size() >= ring.size() * 0.9) {
                    Tower.Trim t = trim("contour", y, ledge);
                    t.radius = k;
                    if (!free(t)) break;
                    tower.trims.add(t);
                    return true;
                }
                before = solid >= ring.size() * 0.9;
            }
        }
        return false;
    }

    private List<Long> circle(int y, int radius) {
        List<Long> out = new ArrayList<>();
        for (int x = (int) Math.floor(tower.cx - radius - 1); x <= tower.cx + radius + 1; x++) {
            for (int z = (int) Math.floor(tower.cz - radius - 1); z <= tower.cz + radius + 1; z++) {
                if (Math.round(distance(x, z)) == radius) out.add(BlockPos.asLong(x, y, z));
            }
        }
        return out;
    }

    /** Contorno nuovo: un cerchio dove c'e' aria o un cubo pieno. Vetri, ostacoli trasparenti e altri bordi restano. */
    Tower.Trim newContour(int y, int radius, String blocks) {
        LongOpenHashSet taken = new LongOpenHashSet();
        for (Tower.Trim t : tower.trims) if (t.y == y) taken.addAll(cells(t));
        List<Long> cells = circle(y, radius);
        cells.removeIf(p -> {
            BlockPos pos = BlockPos.fromLong(p);
            BlockState s = world.getBlockState(pos);
            return taken.contains(p.longValue()) || !s.isAir() && !TowerServer.paintable(world, pos, s, Set.of(), Set.of());
        });
        if (cells.isEmpty()) throw new IllegalArgumentException(t("No room for a contour at Y ", "Nessuno spazio per un contorno a Y ") + y + t(", radius ", ", raggio ") + radius);
        List<Integer> air = new ArrayList<>();
        for (int i = 0; i < cells.size(); i++) if (world.getBlockState(BlockPos.fromLong(cells.get(i))).isAir()) air.add(i);
        Tower.Trim t = trim("contour", y, cells);
        t.radius = radius;
        t.blocks = blocks;
        t.added = air.stream().mapToInt(Integer::intValue).toArray();
        return t;
    }

    static LongSet cells(Tower.Trim t) {
        LongOpenHashSet out = new LongOpenHashSet();
        for (int i = 0; i < t.size(); i++) out.add(BlockPos.asLong(t.x(i), t.y, t.z(i)));
        return out;
    }

    /** Blocco del bordo in una posizione. Le scale tengono il gradino basso verso il centro della torre. */
    static BlockState state(ServerWorld w, Tower tower, LongSet cells, BlockMix mix, BlockPos pos) {
        BlockState s = mix.pick(Expr.hash(pos.getX(), pos.getY(), pos.getZ(), 0));
        if (!(s.getBlock() instanceof StairsBlock)) return s;
        double dx = pos.getX() - tower.cx, dz = pos.getZ() - tower.cz;
        int sx = (int) Math.signum(dx), sz = (int) Math.signum(dz);
        Direction ox = sx < 0 ? Direction.WEST : Direction.EAST, oz = sz < 0 ? Direction.NORTH : Direction.SOUTH;
        boolean openX = sx != 0 && open(w, cells, pos.add(-sx, 0, 0)), openZ = sz != 0 && open(w, cells, pos.add(0, 0, -sz));
        // facing = lato alto. Con le forme RIGHT l'angolo sta tra facing e la direzione alla sua destra.
        Direction corner = ox.rotateYClockwise() == oz ? ox : oz;
        if (openX && openZ) return s.with(StairsBlock.FACING, corner).with(StairsBlock.SHAPE, StairShape.OUTER_RIGHT);
        if (openX) return s.with(StairsBlock.FACING, ox).with(StairsBlock.SHAPE, StairShape.STRAIGHT);
        if (openZ) return s.with(StairsBlock.FACING, oz).with(StairsBlock.SHAPE, StairShape.STRAIGHT);
        if (sx != 0 && sz != 0 && open(w, cells, pos.add(-sx, 0, -sz))) {
            return s.with(StairsBlock.FACING, corner).with(StairsBlock.SHAPE, StairShape.INNER_RIGHT);
        }
        return s.with(StairsBlock.FACING, Math.abs(dx) >= Math.abs(dz) ? ox : oz).with(StairsBlock.SHAPE, StairShape.STRAIGHT);
    }

    private static boolean open(ServerWorld w, LongSet cells, BlockPos pos) {
        return !cells.contains(pos.asLong()) && !w.getBlockState(pos).isOpaqueFullCube(w, pos);
    }
}
