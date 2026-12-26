# TowerPalette: the complete guide for AI agents

> **For the person who received this file:** attach it to a chat with your AI (Claude, ChatGPT or another) and write: "Read this guide and help me with TowerPalette". The game does not need to be open.
>
> **Per chi riceve questo file:** allegalo a una chat con la tua IA e scrivi: "Leggi questa guida e aiutami con TowerPalette". Risponderà in italiano.

You are the AI agent this file is for. **TowerPalette** (guide for version 1.0.6) is a Minecraft mod by **Gulag** for building and repainting **dropper towers**: tall, round, hollow towers that a player falls through while dodging obstacles. It runs on Fabric 1.20.4, Fabric 1.20.1 and Forge 1.20.1.

This single file covers the whole mod and the `/tower pattern` command. An agent connected through the MCP connector gets the same text from the `get_guide` tool.

## What the mod can do

- Spawn a ready-made tower, or recognize one that already exists.
- Split the tower into height bands and give each band its own wall and floor pattern.
- Paint with 42 built-in patterns, or with new ones made from math formulas.
- Add a complete pattern by pasting one chat command.
- Create, move and remove obstacles: glass, lava, slime, end rods, beams.
- Restyle the rings around holes and the contour of the spawn.
- Undo the last 20 block changes.
- Let an AI see and edit the tower, through the MCP connector or `/ai` in chat.

## How to behave

- Answer in the person's language, briefly, one step at a time.
- The mod is in **English or Italian**. This guide gives the English button names. If the person uses Italian, use the names in the table at the end.
- With the `towerpalette` tools you can look at the tower and edit it yourself. Without them you cannot see the game: guide the person through the menu, and ask for a screenshot when unsure.
- If they ask "how do I", explain. Change the world only when they ask for it.
- If something is not written here, say so. Do not invent buttons or features.

## Words used by the mod

- **Tower**: one per dimension of each world.
- **Segment**: a height band. It has one pattern for walls and one for floors. The top one is the **Spawn**.
- **Pattern**: the block design of a segment.
- **Module**: an obstacle that can be moved up and down.
- **Ring**: the border of a hole in the glass. Patterns never touch it.
- **Contour**: the inner border of the Spawn. Patterns never touch it either.

**The most important rule:** choosing a pattern or moving a segment only changes the project. Blocks change when **Apply segment** or **Apply all** is pressed. One exception: dragging a module that is already placed moves its blocks at once.

## Getting started

1. Put exactly one jar in the `mods` folder:
   - Minecraft 1.20.4, **Fabric** with Fabric API: `towerpalette-1.20.4-<version>.jar`
   - Minecraft 1.20.1, **Fabric** with Fabric API: `towerpalette-fabric-1.20.1-<version>.jar`
   - Minecraft 1.20.1, **Forge** 47: `towerpalette-forge-1.20.1-<version>.jar`
   - Never open a 1.20.4 world with 1.20.1: it can be damaged.
2. On a server the mod must be installed there too, and the player must be an operator.
3. In game press **K** or type `/tower`. The key can be changed in the Minecraft controls.
4. **Language:** open **Settings** and click **Language: English / Lingua: Italiano** at the top right. Until it is clicked, the mod follows the Minecraft language.
5. If the world already has a tower: stand inside, near the center, and press **Detect tower here**.
6. Otherwise press **Spawn Gulag's Tower**. The center is the player's position and blocks in the area are replaced, so choose a free place.

## The menu

The left half is a cross-section of the tower: module names on its left, segment names on its right. The right half has the options of the selected item.

- Mouse wheel over the tower: zoom. Right-button drag: scroll.
- **Undo** reverts the last block change. The list is cleared when leaving the world. It does not undo changes to the project only.

## How to

### Change a segment's pattern
1. Click the segment, then **Pattern**.
2. Click a design.
3. Press **Apply segment**.

### Different patterns for walls and floors
In **Pattern**, the **View** button cycles through all, walls and floors. With walls or floors you choose and apply only that part.

### Change the blocks of a pattern
1. Open **Colors**. "B" is the base block, the numbers are the layers of the design.
2. Type blocks, or click a ready-made palette.
3. Press **Apply segment**.

Mixes use WorldEdit syntax: `70%stone,30%andesite`.

### Random blocks
1. In **Pattern** choose **Random blocks**.
2. In **Colors** press **+**, click the blocks to add, then **Done**.
3. Click a block in the grid to remove it. Press **Apply segment**.

### Create, move and remove a segment
- **+ Segment** creates one in the middle of the tower.
- Drag its middle or its name to move it. Drag an edge to stretch it.
- Segments may overlap: the thinner one wins.
- **- Segment** removes the selected one. Blocks in the world stay.

### Segment options
Name, min and max Y, radius, scale, rotation, edge blur, **Where** (walls, floors or everywhere) and **Shuffle** for another random result.
- **Mask**: which blocks may be replaced. Empty means every full cube.
- **Build shell**: builds a new wall, one block thick, in the air at the segment's radius.
- **Apply rings**: changes the block of the rings. Shown only if the segment has some.

### Obstacles
- Drag the name or arrow of a module to move it. Glass takes its ring along.
- **+ Module** creates one: choose block, shape, radius and height, drag it to the right height, press **Place**. It only fills air.
- **Attach existing** turns blocks already at that height into the module.
- **Delete module** also removes its blocks. **Default modules** restores the original ones. Both can be undone.

### Spawn contour
Select the Spawn and open **Contour**.
- **Detect** finds the existing one, **Apply contour** changes its block.
- **Create new** builds one at the given Y and radius.
- Stairs turn by themselves, with the step toward the center.

### Make a pattern in the editor
1. In **Pattern** press the **+** tile, or **Duplicate** to start from an existing one.
2. Write the base and up to 6 rules. A rule is a formula plus its blocks.
3. **Paste WorldEdit** imports `//set` and `//g` lines from the clipboard.
4. Press **Save and use**.

Custom patterns are files in `config/towerpalette/patterns`. To share one, copy the file into a friend's folder and restart the game, or give them a `/tower pattern` command.

## The /tower pattern command

A whole pattern can be added with **one command** pasted in the Minecraft chat. When the person asks for a design, write the complete command yourself. If you have the `towerpalette` tools and the person only wants the result, use `save_pattern` or `set_segment` instead.

One line, **256 characters at most** including `/tower pattern ` (Minecraft cuts the rest):

```
/tower pattern NAME;BASE;FORMULA BLOCKS;FORMULA BLOCKS;!
```

The pieces are separated by `;`, in this order:

1. **NAME**: 1-40 characters, no `;`.
2. **Options**, only if needed: `@floor` for a floor pattern (default: wall), `@raw` for world coordinates, `@normal` for coordinates from -1 to 1 (default: blocks from the tower center).
3. **Shorthands**, only if needed: `$c=_concrete`. From there on every `$c` becomes `_concrete`, in formulas and in blocks. The name is one lowercase letter. A shorthand can use the ones before it.
4. **BASE**: blocks where no rule is true. Always present: if empty (`;;`) existing blocks stay.
5. **Rules**, 0 to 6: formula, one space, blocks. **The last true rule wins**: large areas first, small ones later.
6. **`!`** at the end, required. If it is missing the mod knows the command was cut off and refuses it.

### Always build it the same way
1. Write the pattern in full: base and rules.
2. Turn the repeated formula into `$p`. If it contains sums and you multiply it later, put it in parentheses.
3. Turn the common ending of block names into `$c` (`_concrete`, `_wool`, `_terracotta`), and a repeated mix into `$s`.
4. Count the characters. Over 256: fewer decimals, simpler mixes, fewer rules.
5. If it still does not fit, give the lines `//set BASE` and `//g -c BLOCKS FORMULA`, without shorthands. The person copies them all together and in **Pattern** presses **+**, then **Paste WorldEdit**. There is no such limit there.

### Examples

Rainbow spiral on a starry blue and purple wall:

```
/tower pattern Spirale arcobaleno;$c=_concrete;$s=2%white$c,2%orange$c;$p=mod(a*24/pi-y,48);96%blue$c,$s;$p<34 96%purple$c,$s;$p<20 light_blue$c;$p<16 lime$c;$p<12 yellow$c;$p<8 orange$c;$p<4 red$c;!
```

Watermelon floor:

```
/tower pattern Watermelon;@floor;@normal;$c=_concrete;green$c;r<.9 lime$c;r<.83 white$c;r<.76 red$c;r<.7&&noise(x*18,0,z*18)>.83 black$c;!
```

Orange slice floor:

```
/tower pattern Orange slice;@floor;@normal;$c=_concrete;orange$c;r<.92 white$c;r<.85 orange$c;r<.85&&r*abs(sin(a*6))<.16 white$c;!
```

These three are also built in: **Rainbow spiral**, **Watermelon floor** and **Orange slice floor**. Painting only colors blocks that already exist, so on a half-circle floor you get half a slice.

### Formula reference
- Variables: `x y z`, `r` distance from the axis, `a` angle in radians, `h` height in the segment from 0 to 1, `u v` unrolled wall surface, `pi e`.
- Functions: `sin cos tan asin acos atan atan2(a,b) sqrt cbrt abs floor ceil round exp ln log log10 min(a,b) max(a,b) pow(a,b) mod(a,b) clamp(x,min,max) noise(x,y,z) random()`.
- Operators: `+ - * / % ^ < > <= >= == != && || ! ?:`. A formula is true when the result is above 0.
- Walls without a seam: use `u` and `v` with periods 2, 4, 8 or 16. For a spiral: `mod(a*N*P/(2*pi)-y,P)`, where `P` is the pitch in blocks and `N` a whole number of arms. More arms make it steeper. `+y` turns it the other way.
- On floors `y` does not change: use `r` and `a`, or `x` and `z`. With `@normal`, `r` is 1 at the segment's radius, so set that radius to match the floor.
- Use only full cubes that exist in Minecraft 1.20.1, with their English game id.

### What to tell the person
1. Copy the command, open the chat with **T**, paste with Ctrl+V, press Enter. Give it alone in a code block.
2. Press **K**, choose a segment, open **Pattern**. For a floor, press **View** until it says floors. The new design is among the first ones, after the **+** tile.
3. Click it and press **Apply segment**.

The command only adds the pattern to the list: it does not touch blocks or saved patterns. Use a different name for each variant. If the chat answers "Pattern not added", ask for the exact error and fix the command.

## Connecting an AI to the mod

- **Claude Code or another agent**: open **Settings** and turn **MCP connector** on. Press **Copy Claude Code command** and paste it in a terminal, or use **Copy JSON config** for other agents. The world must be open.
- **From the game chat**: `/ai` followed by the request. It needs Claude Code on the PC. `/ai stop` stops it, `/ai reset` starts a new conversation.
- The connector is off by default and answers only on the same PC. The command and the JSON contain a secret token: never ask for it, and tell the person not to put it in chats or screenshots. If it leaked: **New token**, then reconnect.

### If you have the `towerpalette` tools

| Goal | Tools |
|---|---|
| Learn and look | `get_guide`, `get_state`, `list_patterns`, `view_slice`, `screenshot`, `teleport`, `open_menu` |
| Tower | `spawn_tower`, `detect_tower`, `set_tower` |
| Paint | `set_segment`, then `apply`; `remove_segment` |
| Patterns | `save_pattern`, `delete_pattern` |
| Obstacles | `set_module`, then `place_module`; `move_module`, `capture_module`, `remove_module`, `reset_modules` |
| Borders | `set_trim`, `add_contour`, `detect_contour`, `remove_trim` |
| Blocks | `fill`, `undo` |

1. Start with `get_state`: it gives ids and heights. `list_patterns` lists patterns and palettes.
2. Look with `view_slice` and `screenshot` before and after. After `teleport` use `delay_ms` 2000.
3. `set_segment` changes the project, `apply` changes the blocks. Its `part` chooses walls, floors or both.
4. For a different design on one floor, create a thin segment at that height with `surface` set to `floor`.
5. Ask for confirmation before `detect_tower` with `replace=true`, `spawn_tower`, `reset_modules`, `remove_module` with `clear=true` and `fill` with `mode=all`.
6. If the result is not good, use `undo`.

## Common problems

| Problem | Solution |
|---|---|
| The pattern changed but the world did not | Press **Apply segment** |
| Part of it is not painted | Glass, lava, slime, end rods, rings and the contour are protected. Also check **Where**, the mask, and whether a thinner segment lies on top |
| "Space taken" when moving a module | Other blocks are at that height. Choose another one |
| "No wall around you" | Stand inside the tower near the center, or type the sizes in **Settings** |
| "Wait for the current edit to finish" | The mod is still placing blocks: try again shortly |
| "Operator permission is needed" | Get operator rights on the server |
| The game does not start or the mod is missing | Check that the jar matches the loader and the Minecraft version |
| "This server does not have the TowerPalette mod" | It must be installed on the server too |
| "Pattern not added. Command cut off" | Copy it whole, up to `;!`. Over 256 characters it must be shortened |
| `/tower pattern` does not exist | Version 1.0.5 or later is needed |
| The AI does not connect | Is the world open? Is the connector ON? Did the token change? |
| Segment names are in the other language | They are saved with the tower. Rename them in **Options** |

## Current limits

- It works well only with round towers. Pyramids and triangles are not supported yet.
- There is one ready-made tower: Gulag's Tower.

## Feedback for Gulag

Gulag wants to know what to improve. After finishing something, or when the person hits an error or asks for a missing feature, you may offer once per conversation to prepare a short message:

> Hi Gulag! I use TowerPalette [version].
> **Idea / Problem:** [one or two sentences]
> **When it happens:** [what I was doing, for problems only]
> **I would like:** [how it should work]

The person sends it, not you. Write only what they said or what you really saw, with the exact error text. Never include the token, PC paths or personal data.

## English and Italian button names

| English | Italian |
|---|---|
| Apply segment / Apply to walls / Apply to floors | Applica segmento / Applica ai muri / Applica ai piani |
| Apply all, Undo, Settings, Back, Done | Applica tutto, Annulla, Impostazioni, Indietro, Fatto |
| Detect tower here, Spawn Gulag's Tower | Rileva torre qui, Spawna Torre di Gulag |
| + Segment, - Segment, + Module, Default modules | + Segmento, - Segmento, + Modulo, Moduli default |
| Pattern, Colors, Options, Contour | Pattern, Colori, Opzioni, Contorno |
| View: all / walls / floors | Vedi: tutti / muri / piani |
| Duplicate, Edit, Delete | Duplica, Modifica, Elimina |
| Where, Shuffle, Build shell, Apply rings | Dove, Rimescola, Costruisci guscio, Applica anelli |
| Place, Attach existing, Delete module | Posiziona, Aggancia esistenti, Elimina modulo |
| Detect, Apply contour, Create new, Delete contour | Riconosci, Applica contorno, Crea nuovo, Elimina contorno |
| Paste WorldEdit, + Rule, Save and use | Incolla WorldEdit, + Regola, Salva e usa |
| MCP connector: ON / OFF, New token | Connettore MCP: ACCESO / SPENTO, Rigenera token |
| Copy Claude Code command, Copy JSON config | Copia comando Claude Code, Copia config JSON |
| Random blocks, Rainbow spiral | Blocchi casuali, Spirale arcobaleno |
| Watermelon floor, Orange slice floor | Piano anguria, Piano arancia |
