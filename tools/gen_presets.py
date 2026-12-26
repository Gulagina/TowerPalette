# Genera src/main/resources/towerpalette/presets.json. Uso: python tools/gen_presets.py
# I primi pattern vengono dai file comandi_worldedit/*.txt della sessione WorldEdit.
import json
import pathlib

P = []


def p(id, name, kind, coords, base, *rules):
    P.append(dict(id=id, name=name, kind=kind, coords=coords, base=base,
                  rules=[dict(when=w, blocks=b) for b, w in rules]))


def oblique(k):
    return f"abs(sin((x+y)*{k}))+abs(sin((x-y)*{k}))+abs(sin((z+y)*{k}))+abs(sin((z-y)*{k}))"


p("casuale", "Blocchi casuali", "wall", "center", "stone,cobblestone,andesite,mossy_cobblestone,stone_bricks")
p("rombi_ciano", "Rombi ciano obliqui", "wall", "raw", "cyan_wool",
  ("dark_prismarine", oblique(.25) + ">2.8"), ("prismarine", oblique(.25) + ">3.15"), ("diamond_block", oblique(.25) + ">3.5"))
p("rombi_ciano_grandi", "Rombi ciano grandi", "wall", "raw", "cyan_wool",
  ("dark_prismarine", oblique(.16) + ">2.65"), ("prismarine", oblique(.16) + ">3.05"), ("diamond_block", oblique(.16) + ">3.45"))
row = "abs(sin(x*0.35))+abs(sin(y*0.35))+abs(sin(z*0.35))"
p("rombi_ciano_fila", "Rombi ciano in fila", "wall", "raw", "cyan_wool",
  ("dark_prismarine", row + ">1.9"), ("prismarine", row + ">2.25"), ("diamond_block", row + ">2.6"))
s = "sin(sqrt(x^2+z^2)*0.4+atan2(z,x)*2)"
p("spirale_ciano", "Spirale ciano", "floor", "center", "prismarine_bricks",
  ("dark_prismarine", s + "<-0.35"), ("diamond_block", s + ">0.35"))
p("spirale_oro", "Spirale oro", "floor", "center", "yellow_wool,yellow_concrete",
  ("honeycomb_block", s + "<-0.35"), ("gold_block", s + ">0.35"))
s = "sin(y*0.4+asin(sin(atan2(z,x)*4))*2.5)"
p("onde_smeraldo", "Onde di smeraldo", "wall", "center", "green_wool,moss_block",
  ("lime_wool", s + ">-0.25"), ("emerald_block", s + ">0.35"))
p("transizione_verde", "Transizione: verde che sale", "wall", "normal", "",
  ("green_wool,moss_block,lime_wool,emerald_block", "y<(sin(x*35)+sin(z*35)+sin((x+z)*70))*0.35"))
p("transizione_gialla", "Transizione: giallo che scende", "wall", "normal", "",
  ("gold_block,honeycomb_block,yellow_wool,yellow_concrete", "y>(sin(x*35)+sin(z*35)+sin((x-z)*70))*0.35"))
s = oblique(.16)
p("viola_oro", "Viola, ossidiana e stelle d'oro", "wall", "raw", "50%purple_concrete,30%purple_wool,20%purpur_block",
  ("70%purpur_block,30%pearlescent_froglight", s + "<1.4"), ("70%obsidian,30%crying_obsidian", s + ">2.5"),
  ("75%amethyst_block,25%purple_glazed_terracotta", s + ">2.8"), ("80%gold_block,20%glowstone", s + ">3.3"),
  ("sea_lantern", s + ">3.55"))
s = "sin(sqrt(x^2+z^2)*0.35+atan2(z,x)*2)"
p("spirale_diamante", "Spirale diamante e rame", "floor", "center", "50%prismarine_bricks,50%oxidized_cut_copper",
  ("diamond_block", s + ">0.2"), ("dark_prismarine", s + "<-0.93"))
# tube_coral_block muore senz'acqua: al suo posto sea_lantern.
p("abisso_cerchi", "Abisso: cerchi concentrici", "floor", "normal", "obsidian",
  *[(b, f"sqrt(x^2+z^2)<{t}") for b, t in [("blackstone", .85), ("blue_terracotta", .7), ("blue_concrete", .55),
                                          ("lapis_block", .4), ("sea_lantern", .25)]])
s = "+sin(x*8)*0.22+cos(z*8)*0.22+sin((x+z)*22)*0.10+sin(x*1234+y*5678+z*9101)*0.07"
p("abisso_pareti", "Abisso: oceano estremo", "wall", "normal", "85%obsidian,15%crying_obsidian",
  *[(b, f"y>{t}{s}") for b, t in [("blackstone", "-0.35"), ("blue_terracotta", "-0.18"), ("blue_concrete", "0.0"),
                                  ("lapis_block", "0.18"), ("55%light_blue_concrete,30%blue_ice,15%sea_lantern", "0.35")]])
s = "abs(sin(x*0.2+cos(y*0.2)*2)+cos(z*0.2+sin(y*0.2)*2))"
p("vene_plasma", "Vene di plasma", "wall", "raw", "70%blackstone,30%cracked_polished_blackstone_bricks",
  ("50%red_nether_bricks,50%nether_wart_block", s + "<0.65"), ("red_concrete", s + "<0.38"),
  ("85%redstone_block,15%shroomlight", s + "<0.18"))
s = "sin(y*0.25+atan2(z,x)*3)"
p("aurora", "Nastri di aurora", "wall", "center", "70%purple_concrete,30%purple_wool",
  ("amethyst_block", s + ">0.1"), ("60%magenta_concrete,40%purpur_block", s + ">0.45"),
  ("70%pink_concrete,30%pearlescent_froglight", s + ">0.78"))
s = "sin(y*0.35+sin(atan2(z,x)*5)*1.5)"
p("onde_ciliegia", "Onde rosa e ciliegia", "wall", "center", "60%magenta_terracotta,40%pink_terracotta",
  ("60%pink_concrete,40%cherry_planks", s + ">0.1"), ("pearlescent_froglight", s + ">0.75"))
s = oblique(.22)
p("rombi_rame", "Rombi arancio e rame", "wall", "raw", "70%orange_terracotta,30%brown_terracotta",
  ("60%orange_concrete,40%copper_block", s + ">2.55"), ("70%honeycomb_block,30%shroomlight", s + ">3.25"))
s = "sin(x*0.25+y*0.25+sin(z*0.25)*2)"
p("fiamme_magma", "Fiamme cremisi e magma", "wall", "raw", "70%red_nether_bricks,30%blackstone",
  ("60%red_terracotta,40%nether_wart_block", s + ">0.15"), ("75%red_concrete,25%red_glazed_terracotta", s + ">0.55"),
  ("60%redstone_block,40%magma_block", s + ">0.82"))
s = "abs(sin(sqrt(x^2+z^2)*8+atan2(z,x)*3))"
p("vortice_plasma", "Vortice di plasma", "floor", "normal", "70%blackstone,30%cracked_polished_blackstone_bricks",
  ("red_nether_bricks", s + ">0.55"), ("red_concrete", s + ">0.75"), ("80%redstone_block,20%shroomlight", s + ">0.88"))
p("gorgo", "Gorgo oceanico", "floor", "normal", "80%obsidian,20%crying_obsidian",
  *[(b, f"sqrt(x^2+z^2)<{t}+sin(atan2(z,x)*6)*0.05") for b, t in [
      ("blackstone", .85), ("blue_concrete", .68), ("lapis_block", .5),
      ("55%light_blue_concrete,30%blue_ice,15%sea_lantern", .32)]])
p("stella_diamante", "Stella di diamante", "floor", "normal", "60%light_blue_concrete,40%blue_ice",
  *[(b, f"sqrt(x^2+z^2)<{t}+sin(atan2(z,x)*6)*{k}") for b, t, k in [
      ("70%blue_ice,30%sea_lantern", .85, .12), ("80%diamond_block,20%sea_lantern", .62, .12),
      ("60%sea_lantern,40%diamond_block", .30, .08)]])
p("raggi_magma", "Raggi di magma", "floor", "normal", "70%red_nether_bricks,30%blackstone",
  ("red_terracotta", "sin(atan2(z,x)*8)>0.0"), ("red_concrete", "sin(atan2(z,x)*8)>0.5"),
  ("70%redstone_block,30%magma_block", "sin(atan2(z,x)*8)>0.8"))

# Motivi della griglia disegnata nello schizzo della GUI.
s = "mod(v,16)<12-abs(mod(u,16)-8)"
p("montagne", "Montagne", "wall", "center", "light_blue_concrete", ("stone,andesite", s), ("snow_block", s + "&&mod(v,16)>=8"))
p("righe_verticali", "Righe verticali", "wall", "center", "white_concrete", ("black_concrete", "mod(u,4)<2"))
p("righe_orizzontali", "Righe orizzontali", "wall", "center", "white_concrete", ("black_concrete", "mod(v,4)<2"))
p("scacchi", "Scacchi", "wall", "center", "white_concrete", ("black_concrete", "mod(floor(u/2)+floor(v/2),2)==0"))
p("rete", "Rete obliqua", "wall", "center", "white_concrete", ("black_concrete", "mod(u+v,8)<1.4||mod(u-v,8)<1.4"))
p("losanghe", "Losanghe", "wall", "center", "white_concrete", ("black_concrete", "abs(mod(u,8)-4)+abs(mod(v,8)-4)<=3"))
p("mattoni", "Mattoni", "wall", "center", "bricks", ("smooth_stone", "mod(v,4)<1||mod(u+4*mod(floor(v/4),2),8)<1.4"))
p("puntini", "Puntini", "wall", "center", "white_concrete",
  ("black_concrete", "mod(floor(u),4)==0&&mod(floor(v),4)==0||mod(floor(u),4)==2&&mod(floor(v),4)==2"))
p("pois", "Pois", "wall", "center", "white_concrete", ("red_concrete", "(mod(u,8)-4)^2+(mod(v,8)-4)^2<7"))
p("intreccio", "Intreccio", "wall", "center", "spruce_planks",
  ("birch_planks", "(mod(floor(u/4)+floor(v/4),2)==0?mod(floor(v),2):mod(floor(u),2))<1"))
p("zigzag", "Zig-zag", "wall", "center", "white_concrete",
  ("light_blue_concrete", "mod(v+abs(mod(u,8)-4),8)<4"), ("blue_concrete", "mod(v+abs(mod(u,8)-4),8)<2"))
p("ciottoli", "Ciottoli", "wall", "center", "stone",
  ("andesite", "noise(x*0.45,y*0.45,z*0.45)>0.5"), ("polished_andesite", "noise(x*0.45,y*0.45,z*0.45)>0.65"))
p("grana", "Grana fine", "wall", "center", "black_concrete",
  ("gray_concrete", "random()<0.5"), ("light_gray_concrete", "random()<0.15"))
p("sfumatura", "Sfumatura verticale", "wall", "center", "purple_concrete",
  ("magenta_concrete", "h+random()*0.2>0.3"), ("pink_concrete", "h+random()*0.2>0.55"), ("white_concrete", "h+random()*0.2>0.85"))
p("doppia_elica", "Doppia elica", "wall", "center", "black_concrete",
  ("cyan_concrete", "sin(a*2+y*0.3)>0.6"), ("magenta_concrete", "sin(a*2-y*0.3)>0.6"),
  ("sea_lantern", "sin(a*2+y*0.3)>0.6&&sin(a*2-y*0.3)>0.6"))
# 48 blocchi per giro, 4 per colore. Il viola e' sia l'ultimo colore sia una fascia dello sfondo.
s = "mod(a*24/pi-y,48)"
p("spirale_arcobaleno", "Spirale arcobaleno", "wall", "center", "96%blue_concrete,2%white_concrete,2%orange_concrete",
  ("96%purple_concrete,2%white_concrete,2%orange_concrete", s + "<34"), ("light_blue_concrete", s + "<20"),
  ("lime_concrete", s + "<16"), ("yellow_concrete", s + "<12"), ("orange_concrete", s + "<8"), ("red_concrete", s + "<4"))
# Frutta per i piani: raggio 1 = bordo del segmento.
p("piano_anguria", "Piano anguria", "floor", "normal", "green_concrete", ("lime_concrete", "r<.9"), ("white_concrete", "r<.83"),
  ("red_concrete", "r<.76"), ("black_concrete", "r<.7&&noise(x*18,0,z*18)>.83"))
p("piano_arancia", "Piano arancia", "floor", "normal", "orange_concrete", ("white_concrete", "r<.92"), ("orange_concrete", "r<.85"),
  ("white_concrete", "r<.85&&r*abs(sin(a*6))<.16"))
p("bersaglio", "Bersaglio", "floor", "center", "white_concrete", ("red_concrete", "mod(r,6)<3"), ("gold_block", "r<2.5"))
p("scacchi_radiali", "Scacchi radiali", "floor", "center", "white_concrete", ("black_concrete", "sin(a*8)*sin(r*0.7)>0"))

palettes = {
    "Ciano": "cyan_wool dark_prismarine prismarine prismarine_bricks diamond_block",
    "Oro": "yellow_terracotta yellow_wool honeycomb_block gold_block glowstone",
    "Smeraldo": "green_wool moss_block lime_wool emerald_block verdant_froglight",
    "Viola": "obsidian purple_concrete amethyst_block purpur_block pearlescent_froglight",
    "Abisso": "obsidian blue_terracotta blue_concrete lapis_block sea_lantern",
    "Redstone": "blackstone red_nether_bricks nether_wart_block red_concrete redstone_block",
    "Ciliegia": "magenta_terracotta magenta_concrete pink_concrete cherry_planks pearlescent_froglight",
    "Rame": "brown_terracotta orange_terracotta copper_block orange_concrete shroomlight",
    "Ghiaccio": "blue_ice light_blue_concrete packed_ice snow_block sea_lantern",
    "Mono": "black_concrete gray_concrete light_gray_concrete white_concrete quartz_block",
    "Pietra": "deepslate stone andesite polished_andesite smooth_stone",
    "Bosco": "dark_oak_planks spruce_planks oak_planks birch_planks stripped_birch_wood",
}
shapes = {
    "Disco": "1", "Foro": "r>0.25", "Anello": "r>0.55", "Croce": "abs(x)<0.2||abs(z)<0.2", "Spicchi": "sin(a*4)>0",
    "Stella": "r<0.6+sin(a*5)*0.3", "Spirale": "sin(r*8+a*2)>0", "Scacchi": "mod(floor(x*4)+floor(z*4),2)==0",
    "Punti": "random()<0.15", "Mezzo": "x>0", "Griglia": "mod(x*5,1)<0.35||mod(z*5,1)<0.35", "Cerchi": "sin(r*14)>0",
}
# Nomi in inglese. Nel file finiscono come "inglese|italiano".
EN = {
    "casuale": "Random blocks", "rombi_ciano": "Slanted cyan diamonds", "rombi_ciano_grandi": "Large cyan diamonds",
    "rombi_ciano_fila": "Cyan diamonds in rows", "spirale_ciano": "Cyan spiral", "spirale_oro": "Gold spiral",
    "onde_smeraldo": "Emerald waves", "transizione_verde": "Transition: rising green", "transizione_gialla": "Transition: falling yellow",
    "viola_oro": "Purple, obsidian and gold stars", "spirale_diamante": "Diamond and copper spiral", "abisso_cerchi": "Abyss: concentric circles",
    "abisso_pareti": "Abyss: extreme ocean", "vene_plasma": "Plasma veins", "aurora": "Aurora ribbons", "onde_ciliegia": "Pink cherry waves",
    "rombi_rame": "Orange and copper diamonds", "fiamme_magma": "Crimson and magma flames", "vortice_plasma": "Plasma vortex",
    "gorgo": "Ocean whirlpool", "stella_diamante": "Diamond star", "raggi_magma": "Magma rays", "montagne": "Mountains",
    "righe_verticali": "Vertical stripes", "righe_orizzontali": "Horizontal stripes", "scacchi": "Checkerboard", "rete": "Slanted net",
    "losanghe": "Lozenges", "mattoni": "Bricks", "puntini": "Small dots", "pois": "Polka dots", "intreccio": "Weave", "zigzag": "Zigzag",
    "ciottoli": "Pebbles", "grana": "Fine grain", "sfumatura": "Vertical gradient", "doppia_elica": "Double helix",
    "spirale_arcobaleno": "Rainbow spiral", "piano_anguria": "Watermelon floor", "piano_arancia": "Orange slice floor",
    "bersaglio": "Target", "scacchi_radiali": "Radial checkerboard",
    "Ciano": "Cyan", "Oro": "Gold", "Smeraldo": "Emerald", "Viola": "Purple", "Abisso": "Abyss", "Redstone": "Redstone", "Ciliegia": "Cherry",
    "Rame": "Copper", "Ghiaccio": "Ice", "Mono": "Mono", "Pietra": "Stone", "Bosco": "Forest",
    "Disco": "Disc", "Foro": "Hole", "Anello": "Ring", "Croce": "Cross", "Spicchi": "Slices", "Stella": "Star", "Spirale": "Spiral",
    "Scacchi": "Checkers", "Punti": "Dots", "Mezzo": "Half", "Griglia": "Grid", "Cerchi": "Circles",
}
for x in P:
    x["name"] = EN[x["id"]] + "|" + x["name"]
out = pathlib.Path(__file__).parent.parent / "src/main/resources/towerpalette/presets.json"
out.write_text(json.dumps(dict(
    patterns=P,
    palettes=[dict(name=EN[n] + "|" + n, blocks=b.split()) for n, b in palettes.items()],
    shapes=[dict(name=EN[n] + "|" + n, formula=f) for n, f in shapes.items()],
), indent=1, ensure_ascii=False), encoding="utf-8")
print(len(P), "pattern")
