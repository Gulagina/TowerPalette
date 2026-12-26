package dev.gulag.towerpalette.core;

import com.mojang.brigadier.StringReader;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import net.minecraft.block.Block;
import net.minecraft.block.BlockState;
import net.minecraft.command.argument.BlockArgumentParser;
import net.minecraft.registry.Registries;
import net.minecraft.util.Identifier;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import static dev.gulag.towerpalette.core.Lang.t;

/** Miscela di blocchi in stile WorldEdit: {@code 70%blackstone,30%end_rod[facing=up]}. */
public final class BlockMix {
    /** Basta per centinaia di blocchi e tiene un segmento dentro la dimensione massima di una richiesta. */
    public static final int MAX_LENGTH = 6000;
    private static final Pattern WEIGHT = Pattern.compile("^(\\d+(?:\\.\\d+)?)%(.+)$");
    private final List<BlockState> states = new ArrayList<>();
    private final List<Double> cumulative = new ArrayList<>();

    private BlockMix() {}

    /** Le voci della miscela cosi' come sono scritte, peso compreso. */
    public static List<String> parts(String text) {
        List<String> out = new ArrayList<>();
        for (String part : text.split(",(?![^\\[]*])")) if (!part.isBlank()) out.add(part.trim());
        return out;
    }

    /** Il blocco di una voce, o null se non e' valida. */
    @Nullable
    public static Block block(String part) {
        try {
            return parse(part).states.get(0).getBlock();
        } catch (IllegalArgumentException e) {
            return null;
        }
    }

    /** Toglie il blocco se c'e', altrimenti lo aggiunge in fondo. Puo' restituire una lista vuota. */
    public static String toggle(String text, Block block) {
        List<String> parts = parts(text);
        if (!parts.removeIf(p -> block(p) == block)) {
            Identifier id = Registries.BLOCK.getId(block);
            parts.add(id.getNamespace().equals(Identifier.DEFAULT_NAMESPACE) ? id.getPath() : id.toString());
        }
        return String.join(",", parts);
    }

    public static BlockMix parse(String text) {
        if (text != null && text.length() > MAX_LENGTH) throw new IllegalArgumentException(t("Block list too long", "Lista blocchi troppo lunga"));
        return parseAny(text);
    }

    /** Senza limite di lunghezza: per gli elenchi scritti dalla mod, che uniscono piu' miscele. */
    public static BlockMix parseAny(String text) {
        if (text == null || text.isBlank()) throw new IllegalArgumentException(t("No block given", "Nessun blocco indicato"));
        BlockMix mix = new BlockMix();
        double total = 0;
        for (String part : text.trim().split(",(?![^\\[]*])")) {
            String id = part.trim();
            double weight = 1;
            Matcher m = WEIGHT.matcher(id);
            if (m.matches()) {
                weight = Double.parseDouble(m.group(1));
                id = m.group(2).trim();
            }
            if (weight <= 0) continue;
            BlockState state;
            StringReader reader = new StringReader(id);
            try {
                state = BlockArgumentParser.block(Registries.BLOCK.getReadOnlyWrapper(), reader, false).blockState();
            } catch (CommandSyntaxException e) {
                throw new IllegalArgumentException(t("Invalid block: ", "Blocco non valido: ") + (id.isEmpty() ? t("(empty)", "(vuoto)") : id));
            }
            if (reader.canRead()) throw new IllegalArgumentException(t("Invalid block: ", "Blocco non valido: ") + id);
            total += weight;
            mix.states.add(state);
            mix.cumulative.add(total);
        }
        if (mix.states.isEmpty()) throw new IllegalArgumentException(t("No block given", "Nessun blocco indicato"));
        return mix;
    }

    /** @param t valore 0..1 */
    public BlockState pick(double t) {
        double target = t * cumulative.get(cumulative.size() - 1);
        for (int i = 0; i < states.size(); i++) if (target < cumulative.get(i)) return states.get(i);
        return states.get(states.size() - 1);
    }

    public Set<Block> blocks() {
        Set<Block> out = new LinkedHashSet<>();
        for (BlockState s : states) out.add(s.getBlock());
        return out;
    }
}
