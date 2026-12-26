# TowerPalette

**English** | [Italiano](README.it.md)

**Build and repaint Minecraft dropper towers with formula patterns, a visual menu and, if you like, help from an AI.**

![Tower with a rainbow spiral, half a watermelon and half an orange](docs/img/frutta.jpg)

| Minecraft | Loader |
|---|---|
| 1.20.4 | Fabric (with Fabric API) |
| 1.20.1 | Fabric (with Fabric API) |
| 1.20.1 | Forge 47 |

> **AI agents:** start from [AGENTS.md](AGENTS.md), then read the complete guide in [docs/AI_GUIDE.md](docs/AI_GUIDE.md).

## What it does

- **Segments:** split the tower into bands, each with its own wall and floor pattern.
- **42 built-in patterns**, plus your own made from formulas and any blocks.
- **Draggable obstacles:** move glass, lava, slime, end rods and beams up and down from the menu.
- **Safe:** glass, lava, slime and end rods are never painted over, and the last 20 block changes can be undone.
- **A ready-made tower**, placed with one click.
- **Patterns in one command:** paste it in chat and it is in your list.
- **English and Italian:** choose the language in **Settings**, top right.

## Install

1. Download the jar for your game from [Releases](https://github.com/Gulagina/TowerPalette/releases/latest).
2. Put it in the `mods` folder. Fabric also needs Fabric API.
3. On a server the mod must be installed there too, and you must be an operator.

## First steps

1. In a world press **K** or type `/tower`.
2. If you already have a round tower, stand inside near the center and press **Detect tower here**. Otherwise press **Spawn Gulag's Tower** in a free place: it replaces the blocks in the area.
3. Click a segment, choose a pattern and press **Apply segment**.

![The menu: tower on the left, patterns on the right](docs/img/menu.png)

| Spawn | Glass | Final |
|---|---|---|
| ![Spawn](docs/img/torre_spawn.jpg) | ![Glass](docs/img/torre_vetri.jpg) | ![Final](docs/img/torre_finale.jpg) |

## Some built-in patterns

<table>
<tr><td align="center"><img src="docs/img/p_aurora.jpg" alt="Aurora ribbons"><br>Aurora ribbons</td><td align="center"><img src="docs/img/p_vene_plasma.jpg" alt="Plasma veins"><br>Plasma veins</td><td align="center"><img src="docs/img/p_onde_ciliegia.jpg" alt="Pink cherry waves"><br>Pink cherry waves</td></tr>
<tr><td align="center"><img src="docs/img/p_onde_smeraldo.jpg" alt="Emerald waves"><br>Emerald waves</td><td align="center"><img src="docs/img/p_rombi_ciano.jpg" alt="Slanted cyan diamonds"><br>Slanted cyan diamonds</td><td align="center"><img src="docs/img/p_viola_oro.jpg" alt="Purple, obsidian and gold stars"><br>Purple, obsidian and gold stars</td></tr>
<tr><td align="center"><img src="docs/img/p_doppia_elica.jpg" alt="Double helix"><br>Double helix</td><td align="center"><img src="docs/img/p_montagne.jpg" alt="Mountains"><br>Mountains</td><td align="center"><img src="docs/img/p_zigzag.jpg" alt="Zigzag"><br>Zigzag</td></tr>
</table>

Change the blocks of any pattern in the **Colors** tab, by hand or with a ready-made palette:

![Colors tab](docs/img/colori.png)

## Patterns in one command

Paste the command in the Minecraft chat. The pattern appears in the **Pattern** tab; the world does not change until you press **Apply segment**.

### Rainbow spiral

```
/tower pattern Rainbow;$c=_concrete;$s=2%white$c,2%orange$c;$p=mod(a*24/pi-y,48);96%blue$c,$s;$p<34 96%purple$c,$s;$p<20 light_blue$c;$p<16 lime$c;$p<12 yellow$c;$p<8 orange$c;$p<4 red$c;!
```

![Rainbow spiral seen from above](docs/img/arcobaleno.jpg)

### Watermelon and orange floors

Both are built in. For floors, press **View** until it says **floors** before choosing the design. Patterns only color blocks that already exist: on a half-circle floor you get half a slice, as in the first picture.

```
/tower pattern Watermelon;@floor;@normal;$c=_concrete;green$c;r<.9 lime$c;r<.83 white$c;r<.76 red$c;r<.7&&noise(x*18,0,z*18)>.83 black$c;!
```

```
/tower pattern Orange slice;@floor;@normal;$c=_concrete;orange$c;r<.92 white$c;r<.85 orange$c;r<.85&&r*abs(sin(a*6))<.16 white$c;!
```

### How to write one

```
/tower pattern NAME;BASE;FORMULA BLOCKS;FORMULA BLOCKS;!
```

- **The last true rule wins.** At most 6 rules and 256 characters in total.
- `$p=...` is a shorthand: from there on `$p` stands for that text.
- `@floor` marks a floor pattern; `@raw` and `@normal` change the coordinates.
- The final `!` is required: it proves the chat did not cut the command.

Main variables: `x y z`, `r` distance from the center, `a` angle, `h` height from 0 to 1, `u v` unrolled surface. There is also an editor with a live preview:

![Pattern editor](docs/img/editor.png)

## Using it with an AI

- **Without connecting anything:** attach [the guide](docs/AI_GUIDE.md) to a chat with Claude, ChatGPT or another AI and ask for the pattern you want. It gives you the command to paste.
- **Connected to the game:** turn on **MCP connector** in **Settings** (off by default). The AI receives the same guide, can look at the tower and edit it.

The connector answers only on your PC and only with a random token created on your computer. **Do not share that token**, the command or JSON that contain it, or the `config/towerpalette` folder. To change it: **New token**.

## Limits

For now it works well only with round towers.

## Development

Code comments and test output are in Italian.

### Build

JDK 17 is needed. Run each line from the main folder:

    .\gradlew build                      # Fabric 1.20.4
    cd fabric-1.20.1; .\gradlew build    # Fabric 1.20.1
    cd forge; .\gradlew build            # Forge 1.20.1

Each build puts its jar in its own `build/libs`. The three versions share code and version number: raise `mod_version` in `gradle.properties` before each build you distribute.

In-game test: `.\gradlew runClient -Pautotest` for both Fabric versions; in `forge`, set `TP_AUTOTEST=1` and run `.\gradlew runClient`. Results appear in the console (`[TP-TEST]`). `TP_PART=foto` retakes the pictures in this README.

### Folders

- `src/main`: shared code and resources. No Fabric or Forge imports here
- `src/fabric`, `forge/`: entry points and networking for each loader
- `src/mc1.20.4`, `src/mc1.20.1`: differences between Minecraft versions
- `src/main/java/.../core`: formulas, patterns, tower data, languages (`Lang`)
- `src/main/java/.../server`: everything that touches the world
- `src/main/java/.../client`: screens, and `mcp/` for the AI connector
- `src/main/java/.../devtest`: automatic test, left out of the jar
- `src/main/resources/towerpalette/presets.json`: patterns and palettes, generated by `tools/gen_presets.py`
- `docs/AI_GUIDE.md`: the guide; it is copied into the jar and served by the connector

### Adding a ready-made tower

1. Put the WorldEdit schematic (`.schem`) in `src/main/resources/towerpalette/towers/`. Its first layer must be the ground.
2. Add an entry to `towers.json`. Measures are relative to the schematic's minimum corner: `cx`, `cz` (axis), `radius`, `yMin`, `yMax`, `spawn` and `segments`. Names are written `English|Italian`.

Modules, rings and the contour are recognized after placing.
