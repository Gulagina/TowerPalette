# TowerPalette

[English](README.md) | **Italiano**

**Costruisci e ridipingi torri dropper in Minecraft con pattern matematici, un menu visuale e, se vuoi, l'aiuto di un'IA.**

![Torre con spirale arcobaleno, mezza anguria e mezza arancia](docs/img/frutta.jpg)

| Minecraft | Loader |
|---|---|
| 1.20.4 | Fabric (con Fabric API) |
| 1.20.1 | Fabric (con Fabric API) |
| 1.20.1 | Forge 47 |

> **Agenti IA:** partite da [AGENTS.md](AGENTS.md), poi leggete la guida completa in [docs/AI_GUIDE.md](docs/AI_GUIDE.md).

## Cosa fa

- **Segmenti:** dividi la torre in fasce, ognuna con il suo pattern per i muri e per i piani.
- **42 pattern inclusi**, più quelli che crei tu con formule e blocchi a scelta.
- **Ostacoli trascinabili:** vetri, lava, slime, end rod e travi si spostano in altezza dal menu.
- **Sicura:** vetri, lava, slime ed end rod non vengono dipinti, e le ultime 20 modifiche ai blocchi si annullano.
- **Torre pronta** da piazzare con un clic.
- **Italiano e inglese:** la lingua si sceglie in **Impostazioni**, in alto a destra.
- **Pattern in un comando:** si incolla in chat ed è subito nella lista.

## Installazione

1. Prendi il jar giusto per il tuo gioco. Sono nella pagina [Releases](https://github.com/Gulagina/TowerPalette/releases/latest).
2. Mettilo nella cartella `mods`. Con Fabric serve anche Fabric API.
3. In un server la mod va installata anche lì, e bisogna essere operatori.

## Primi passi

1. In un mondo premi **K**, oppure scrivi `/tower`.
2. Se hai già una torre rotonda, mettiti dentro vicino al centro e premi **Rileva torre qui**. Altrimenti premi **Spawna Torre di Gulag** in un posto libero: sostituisce i blocchi nell'area.
3. Clicca un segmento, scegli un pattern e premi **Applica segmento**.

![Il menu in inglese: torre a sinistra, pattern a destra](docs/img/menu.png)

| Spawn | Vetri | Finale |
|---|---|---|
| ![Spawn](docs/img/torre_spawn.jpg) | ![Vetri](docs/img/torre_vetri.jpg) | ![Finale](docs/img/torre_finale.jpg) |

## Alcuni pattern inclusi

<table>
<tr><td align="center"><img src="docs/img/p_aurora.jpg" alt="Nastri di aurora"><br>Nastri di aurora</td><td align="center"><img src="docs/img/p_vene_plasma.jpg" alt="Vene di plasma"><br>Vene di plasma</td><td align="center"><img src="docs/img/p_onde_ciliegia.jpg" alt="Onde rosa e ciliegia"><br>Onde rosa e ciliegia</td></tr>
<tr><td align="center"><img src="docs/img/p_onde_smeraldo.jpg" alt="Onde di smeraldo"><br>Onde di smeraldo</td><td align="center"><img src="docs/img/p_rombi_ciano.jpg" alt="Rombi ciano obliqui"><br>Rombi ciano obliqui</td><td align="center"><img src="docs/img/p_viola_oro.jpg" alt="Viola, ossidiana e stelle d'oro"><br>Viola, ossidiana e stelle d'oro</td></tr>
<tr><td align="center"><img src="docs/img/p_doppia_elica.jpg" alt="Doppia elica"><br>Doppia elica</td><td align="center"><img src="docs/img/p_montagne.jpg" alt="Montagne"><br>Montagne</td><td align="center"><img src="docs/img/p_zigzag.jpg" alt="Zig-zag"><br>Zig-zag</td></tr>
</table>

I blocchi di ogni pattern si cambiano nella scheda **Colori**, a mano o con una palette pronta:

![Scheda Colori](docs/img/colori.png)

## Pattern con un solo comando

Incolla il comando nella chat di Minecraft. Il pattern compare nella scheda **Pattern**; il mondo non cambia finché non premi **Applica segmento**.

### Spirale arcobaleno

```
/tower pattern Spirale arcobaleno;$c=_concrete;$s=2%white$c,2%orange$c;$p=mod(a*24/pi-y,48);96%blue$c,$s;$p<34 96%purple$c,$s;$p<20 light_blue$c;$p<16 lime$c;$p<12 yellow$c;$p<8 orange$c;$p<4 red$c;!
```

![Spirale arcobaleno vista dall'alto](docs/img/arcobaleno.jpg)

### Piano anguria e piano arancia

Sono già inclusi. Per i piani, premi **Vedi** finché mostra **piani** prima di scegliere il disegno. Il pattern colora solo i blocchi che ci sono già: su un piano a semicerchio esce mezza fetta, come nella prima immagine.

```
/tower pattern Piano anguria;@floor;@normal;$c=_concrete;green$c;r<.9 lime$c;r<.83 white$c;r<.76 red$c;r<.7&&noise(x*18,0,z*18)>.83 black$c;!
```

```
/tower pattern Piano arancia;@floor;@normal;$c=_concrete;orange$c;r<.92 white$c;r<.85 orange$c;r<.85&&r*abs(sin(a*6))<.16 white$c;!
```

### Come si scrive

```
/tower pattern NOME;BASE;FORMULA BLOCCHI;FORMULA BLOCCHI;!
```

- **Vince l'ultima regola vera.** Massimo 6 regole e 256 caratteri in tutto.
- `$p=...` è una sigla: da lì in poi `$p` vale quel testo.
- `@floor` indica un pattern da piano; `@raw` e `@normal` cambiano coordinate.
- Il `!` finale è obbligatorio: conferma che la chat non ha tagliato il comando.

Variabili principali: `x y z`, `r` distanza dal centro, `a` angolo, `h` altezza da 0 a 1, `u v` superficie srotolata. Se preferisci, c'è l'editor con anteprima dal vivo:

![Editor dei pattern](docs/img/editor.png)

## Usarla con un'IA

- **Senza collegare niente:** allega [la guida per l'IA](docs/AI_GUIDE.md) a una chat con Claude, ChatGPT o altri e chiedi il pattern che vuoi. Ti darà il comando da incollare.
- **Collegata al gioco:** in **Impostazioni** accendi il **Connettore MCP**, spento di base. L'IA riceve la stessa guida, può guardare la torre e modificarla.

Il connettore risponde solo dal tuo PC e solo con un token casuale, creato sul tuo computer. **Non condividere quel token**, il comando o il JSON che lo contengono, né la cartella `config/towerpalette`. Per cambiarlo: **Rigenera token**.

## Limiti

Per ora funziona bene solo con torri rotonde.

Per compilare la mod vedi [Development](README.md#development).
