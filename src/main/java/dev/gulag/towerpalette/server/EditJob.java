package dev.gulag.towerpalette.server;

import it.unimi.dsi.fastutil.longs.LongArrayList;
import net.minecraft.block.Block;
import net.minecraft.block.BlockState;
import net.minecraft.block.FallingBlock;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.math.BlockBox;
import net.minecraft.util.math.BlockPos;

import java.util.ArrayList;
import java.util.List;
import java.util.function.BiConsumer;
import java.util.function.Function;

/** Modifica di blocchi divisa su piu' tick, con registrazione per l'annullamento. */
final class EditJob {
    private static final int FLAGS = Block.NOTIFY_LISTENERS | Block.FORCE_STATE | Block.SKIP_DROPS;

    /** Stato precedente dei blocchi cambiati. restore = rimette a posto anche i dati della torre, o null. */
    record Undo(ServerWorld world, LongArrayList positions, List<BlockState> states, Runnable restore) {
        Undo(ServerWorld world, Runnable restore) { this(world, new LongArrayList(), new ArrayList<>(), restore); }
    }

    interface Cells {
        /** Prossima posizione, o null alla fine. */
        BlockPos next();
    }

    final ServerWorld world;
    private final Cells cells;
    private final Function<BlockPos, BlockState> plan;
    private final BiConsumer<Undo, Integer> done;
    private final Undo undo;
    private int changed;

    /** @param plan nuovo stato per la posizione, o null per lasciarla com'e' */
    EditJob(ServerWorld world, Cells cells, Runnable restore, Function<BlockPos, BlockState> plan, BiConsumer<Undo, Integer> done) {
        this(cells, new Undo(world, restore), plan, done);
    }

    /** Piu' lavori con lo stesso undo si annullano insieme. */
    EditJob(Cells cells, Undo undo, Function<BlockPos, BlockState> plan, BiConsumer<Undo, Integer> done) {
        this.world = undo.world;
        this.cells = cells;
        this.plan = plan;
        this.done = done;
        this.undo = undo;
    }

    /** @return true quando ha finito */
    boolean step(long deadline) {
        BlockBox quiet = null;
        boolean finished = false;
        int n = 0;
        while (true) {
            if ((++n & 63) == 0 && System.nanoTime() > deadline) break;
            BlockPos pos = cells.next();
            if (pos == null) { finished = true; break; }
            BlockState next = plan.apply(pos);
            if (next == null) continue;
            BlockState old = world.getBlockState(pos);
            if (old == next) continue;
            undo.positions.add(pos.asLong());
            undo.states.add(old);
            world.setBlockState(pos.toImmutable(), next, FLAGS); // i tick programmati conservano la posizione
            changed++;
            if (!next.getFluidState().isEmpty() || next.getBlock() instanceof FallingBlock) {
                quiet = quiet == null ? new BlockBox(pos) : quiet.encompass(pos);
            }
        }
        // Come WorldEdit: lava e sabbia appena messe restano ferme finche' qualcosa non aggiorna i blocchi vicini.
        if (quiet != null) {
            world.getFluidTickScheduler().clearNextTicks(quiet);
            world.getBlockTickScheduler().clearNextTicks(quiet);
        }
        if (finished) done.accept(undo, changed);
        return finished;
    }

    static Cells box(int x0, int y0, int z0, int x1, int y1, int z1) {
        return new Cells() {
            private final BlockPos.Mutable pos = new BlockPos.Mutable();
            private int x = x0, y = y0, z = z0;

            @Override
            public BlockPos next() {
                if (y > y1 || x0 > x1 || z0 > z1) return null;
                pos.set(x, y, z);
                if (++x > x1) { x = x0; if (++z > z1) { z = z0; y++; } }
                return pos;
            }
        };
    }

    /** Ripristina gli stati salvati, dall'ultimo al primo. */
    static EditJob revert(Undo undo, BiConsumer<Undo, Integer> done) {
        int[] i = {undo.positions.size()};
        BlockPos.Mutable pos = new BlockPos.Mutable();
        return new EditJob(undo.world, () -> --i[0] < 0 ? null : pos.set(undo.positions.getLong(i[0])), null,
                p -> undo.states.get(i[0]), done);
    }
}
