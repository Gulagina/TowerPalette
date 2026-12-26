# TowerPalette: start here if you are an AI agent

TowerPalette is a Minecraft mod by Gulag for building and repainting **dropper towers**: round hollow towers a player falls through. It has formula patterns, draggable obstacles, a one-line `/tower pattern` chat command and an MCP connector. It runs on Fabric 1.20.4, Fabric 1.20.1 and Forge 1.20.1, in English and Italian.

**Read [docs/AI_GUIDE.md](docs/AI_GUIDE.md) before answering.** It is the complete guide: what the mod does, every menu, how to write patterns, examples, common problems. If you only have the repository link, read it here:
https://raw.githubusercontent.com/Gulagina/TowerPalette/main/docs/AI_GUIDE.md

Answer in the person's language.

## What does the person want?

- **To use the mod** (install, menus, a new pattern): follow the guide. Nothing needs to be cloned or built: the jars are in [Releases](https://github.com/Gulagina/TowerPalette/releases/latest). For a pattern, reply with one complete `/tower pattern` command of at most 256 characters.
- **To let you edit their tower**: they turn on the MCP connector in the mod's Settings. The guide explains how. Once connected, call `get_guide`, then `get_state`.
- **To change the code**: read the rules below and "Development" in [README.md](README.md).

## Rules for changing the code

- Use JDK 17. There are three builds: the main folder (Fabric 1.20.4), `fabric-1.20.1/` and `forge/`. They share `src/main`, so build all three after a change.
- No Fabric or Forge imports in `src/main`. Loader code goes in `src/fabric` or `forge/`, Minecraft version differences in `src/mc1.20.4` and `src/mc1.20.1`.
- Raise the patch number of `mod_version` in `gradle.properties` before building a changed mod. Never reuse a version for a different jar.
- Every text shown to the player needs both languages: `Lang.t("English", "Italiano")`. Names in the JSON files are written `English|Italiano`.
- Do not edit `presets.json` by hand: change `tools/gen_presets.py` and run it.
- When a feature, button or tool changes, update `docs/AI_GUIDE.md` too. It is copied into the jar and served by `get_guide`.
- Never commit `run*/`, `config/towerpalette/`, logs or tokens.
