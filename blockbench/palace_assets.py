"""Cobalt Palace assets: block textures, block/item models, data files, throne + guard model specs.
Run: python palace_assets.py   (writes into ../src/main/resources and throne_spec.json / guard_spec.json here)"""
import json, os, random, struct, zlib
HERE = os.path.dirname(os.path.abspath(__file__)); RES = os.path.join(HERE, "..", "src", "main", "resources")
A = os.path.join(RES, "assets", "cobaltified"); D = os.path.join(RES, "data", "cobaltified"); MC = os.path.join(RES, "data", "minecraft")
def hexc(h): return (h >> 16 & 255, h >> 8 & 255, h & 255)
NAVY, DARK, MID, COB, LIGHT, PALE, CYAN, WHITE = map(hexc, (0x0B1848, 0x132C74, 0x1B47A6, 0x2860D2, 0x5489E6, 0xA3C4F4, 0x37CBEA, 0xE4F6FF))
def mix(a, b, t): return tuple(round(a[i] + (b[i] - a[i]) * t) for i in range(3))
def png(path, w, h, px):
    os.makedirs(os.path.dirname(path), exist_ok=True)
    raw = b"".join(b"\0" + b"".join(bytes(px.get((x, y), (0, 0, 0, 0)) if len(px.get((x, y), (0, 0, 0, 0))) == 4 else px[(x, y)] + (255,)) for x in range(w)) for y in range(h))
    ch = lambda t, d: struct.pack(">I", len(d)) + t + d + struct.pack(">I", zlib.crc32(t + d))
    open(path, "wb").write(b"\x89PNG\r\n\x1a\n" + ch(b"IHDR", struct.pack(">IIBBBBB", w, h, 8, 6, 0, 0, 0)) + ch(b"IDAT", zlib.compress(raw, 9)) + ch(b"IEND", b""))
def js(path, o):
    os.makedirs(os.path.dirname(path), exist_ok=True); json.dump(o, open(path, "w"), indent=1)
def noise(seed, c, amt=.10):
    r = random.Random(seed); return lambda: mix(c, WHITE if r.random() < .5 else NAVY, r.random() * amt)

# ------------------------------------------------------------------ block textures
def bricks(seed, base, mortar, hi, lo):
    r = random.Random(seed); px = {}
    for y in range(16):
        row = y // 4; off = 0 if row % 2 == 0 else 4
        for x in range(16):
            bx = (x + off) % 8; by = y % 4; rr = random.Random(seed * 99 + row * 7 + ((x + off) // 8) % 2)
            tone = mix(base, hi if rr.random() < .5 else lo, rr.random() * .35)
            c = mix(tone, WHITE if r.random() < .5 else NAVY, r.random() * .07)
            if by == 0: c = mix(c, hi, .55)
            if by == 2: c = mix(c, lo, .35)
            if by == 3 or bx == 7: c = mortar
            px[x, y] = c
    return px
def polished(seed, base, hi, lo):
    n = noise(seed, base, .08); px = {}
    for y in range(16):
        for x in range(16):
            c = mix(n(), hi, .12 * (1 - (x + y) / 30))
            if x == 0 or y == 0: c = mix(c, hi, .6)
            if x == 15 or y == 15: c = mix(c, lo, .7)
            px[x, y] = c
    return px
CROWN = ["..#..#..#..", "..#..#..#..", "#.##.#.##.#", "#.#######.#", "###########", "###########", ".#########.", "..........."]
def chiseled():
    px = polished(5, COB, LIGHT, DARK)
    for i in range(16):
        for (x, y) in ((i, 1), (i, 14), (1, i), (14, i)):
            if 1 <= x <= 14 and 1 <= y <= 14: px[x, y] = mix(DARK, NAVY, .3)
    for x in range(2, 14):
        for y in range(2, 14): px[x, y] = mix(px[x, y], DARK, .45)
    # 10x8, the same on both sides, in the exact middle of the 12x12 panel
    crown = ["....##....", "#...##...#", "##.####.##", "##########", "##########", "##########", ".########.", ".########."]
    for j, row in enumerate(crown):
        for i, ch in enumerate(row):
            if ch == "#": px[3 + i, 4 + j] = PALE if j < 3 else mix(LIGHT, PALE, .4)
    for x in (4, 7, 8, 11): px[x, 8] = CYAN
    return px
def pillar_side():
    px = {}; prof = [DARK, MID, LIGHT, COB, MID, DARK, MID, LIGHT, LIGHT, COB, DARK, MID, LIGHT, COB, MID, DARK]; n = random.Random(8)
    for y in range(16):
        for x in range(16): px[x, y] = mix(prof[x], WHITE if n.random() < .5 else NAVY, n.random() * .06)
    return px
def pillar_top():
    px = polished(9, MID, LIGHT, NAVY)
    for k, c in ((3, DARK), (4, LIGHT), (6, DARK)):
        for i in range(k, 16 - k):
            for q in ((i, k), (i, 15 - k), (k, i), (15 - k, i)): px[q] = c
    return px
def lamp():
    px = {}
    for y in range(16):
        for x in range(16):
            d = max(abs(x - 7.5), abs(y - 7.5)); px[x, y] = mix(WHITE, CYAN, min(1, d / 6.5))
            if x in (0, 15) or y in (0, 15): px[x, y] = DARK
            elif x in (1, 14) or y in (1, 14): px[x, y] = MID
            elif x in (7, 8) or y in (7, 8):
                if d > 2: px[x, y] = mix(px[x, y], MID, .55)
    return px
T = lambda n: os.path.join(A, "textures", "block", n + ".png")
png(T("cobalt_bricks"), 16, 16, bricks(1, COB, DARK, LIGHT, MID)); png(T("dark_cobalt_bricks"), 16, 16, bricks(2, DARK, NAVY, MID, NAVY))
png(T("polished_cobalt"), 16, 16, polished(3, MID, LIGHT, DARK)); png(T("chiseled_cobalt"), 16, 16, chiseled())
png(T("cobalt_pillar"), 16, 16, pillar_side()); png(T("cobalt_pillar_top"), 16, 16, pillar_top()); png(T("cobalt_lamp"), 16, 16, lamp())
# throne materials
m = noise(20, DARK, .08); px = {(x, y): mix(m(), MID, .25 if (x + y) % 5 == 0 else 0) for x in range(16) for y in range(16)}; png(T("cobalt_throne_metal"), 16, 16, px)
m = noise(21, LIGHT, .1); px = {(x, y): mix(m(), PALE, .5 if y % 8 < 2 else .1) for x in range(16) for y in range(16)}; png(T("cobalt_throne_trim"), 16, 16, px)
def cushion(x, y):
    u, v = (x + 4 * ((y // 4) % 2)) % 8, y % 4; c = mix(hexc(0x1E8FC8), CYAN, .25); d = abs(u - 3.5) / 3.5
    return mix(c, hexc(0x0E4F86), .15 + .4 * d + (.25 if v == 3 else 0)) if not (u in (3, 4) and v == 1) else PALE
png(T("cobalt_throne_cushion"), 16, 16, {(x, y): cushion(x, y) for x in range(16) for y in range(16)})
png(T("cobalt_throne_gem"), 16, 16, {(x, y): mix(WHITE, CYAN, min(1, ((x % 8) + (y % 8)) / 9)) for x in range(16) for y in range(16)})

# ------------------------------------------------------------------ simple block models / states / items
def block(n): return "cobaltified:block/" + n
def cube(n): js(f"{A}/models/block/{n}.json", {"parent": "minecraft:block/cube_all", "textures": {"all": block(n)}}); js(f"{A}/blockstates/{n}.json", {"variants": {"": {"model": block(n)}}}); item(n, block(n))
def item(n, model): js(f"{A}/items/{n}.json", {"model": {"type": "minecraft:model", "model": model}})
for n in ("cobalt_bricks", "dark_cobalt_bricks", "polished_cobalt", "chiseled_cobalt", "cobalt_lamp"): cube(n)
js(f"{A}/models/block/cobalt_pillar.json", {"parent": "minecraft:block/cube_column", "textures": {"end": block("cobalt_pillar_top"), "side": block("cobalt_pillar")}})
js(f"{A}/models/block/cobalt_pillar_horizontal.json", {"parent": "minecraft:block/cube_column_horizontal", "textures": {"end": block("cobalt_pillar_top"), "side": block("cobalt_pillar")}})
js(f"{A}/blockstates/cobalt_pillar.json", {"variants": {"axis=y": {"model": block("cobalt_pillar")}, "axis=z": {"model": block("cobalt_pillar_horizontal"), "x": 90}, "axis=x": {"model": block("cobalt_pillar_horizontal"), "x": 90, "y": 90}}}); item("cobalt_pillar", block("cobalt_pillar"))
import zipfile
JAR = zipfile.ZipFile(os.path.expandvars(r"%APPDATA%\.minecraft\versions\26.3\26.3.jar"))
for base, fam in (("cobalt_bricks", "cobalt_brick"), ("dark_cobalt_bricks", "dark_cobalt_brick")):
    for kind in ("stairs", "slab", "wall"):
        s = JAR.read(f"assets/minecraft/blockstates/stone_brick_{kind}.json").decode()
        s = s.replace("minecraft:block/stone_bricks", block(base)).replace("minecraft:block/stone_brick_", block(fam + "_"))
        os.makedirs(f"{A}/blockstates", exist_ok=True); open(f"{A}/blockstates/{fam}_{kind}.json", "w").write(s)
        for sfx in {"stairs": ["", "_inner", "_outer"], "slab": ["", "_top"], "wall": ["_post", "_side", "_side_tall", "_inventory"]}[kind]:
            mname = f"stone_brick_{kind}{sfx}"
            try: s = JAR.read(f"assets/minecraft/models/block/{mname}.json").decode()
            except KeyError: print("no", mname); continue
            open(f"{A}/models/block/{fam}_{kind}{sfx}.json", "w").write(s.replace("minecraft:block/stone_bricks", block(base)))
        item(f"{fam}_{kind}", block(f"{fam}_{kind}" + ("_inventory" if kind == "wall" else "")))

# ------------------------------------------------------------------ throne (pixels, two blocks tall; the sitter looks toward -z)
M, TR, C, G = "metal", "trim", "cushion", "gem"
throne = [("base", (-7, 0, -8), (23, 2, 17), M), ("base_trim", (-6, 2, -7), (22, 3, 17), TR), ("footrest", (0, 3, -7), (16, 6, 1), M), ("foot_cushion", (1, 6, -6), (15, 7, 1), C),
 ("seat", (-2, 3, 1), (18, 10, 16), M), ("seat_trim", (-2, 9, 0), (18, 10, 1), TR), ("seat_cushion", (-1, 10, 1), (17, 12, 13), C),
 ("arm_l", (-6, 3, 0), (-2, 17, 15), M), ("arm_r", (18, 3, 0), (22, 17, 15), M), ("cap_l", (-7, 17, -2), (-1, 19, 15), TR), ("cap_r", (17, 17, -2), (23, 19, 15), TR),
 ("claw_l", (-7, 13, -3), (-1, 17, 0), TR), ("claw_r", (17, 13, -3), (23, 17, 0), TR), ("gem_l", (-5, 19, -1), (-3, 21, 1), G), ("gem_r", (19, 19, -1), (21, 21, 1), G),
 ("back", (-2, 10, 14), (18, 38, 16), M), ("back_cushion", (0, 12, 13), (16, 35, 14), C), ("back_top", (0, 35, 13), (16, 38, 14), TR),
 ("post_l", (-6, 15, 12), (-2, 40, 17), M), ("post_r", (18, 15, 12), (22, 40, 17), M), ("postcap_l", (-7, 40, 11), (-1, 42, 17.5), TR), ("postcap_r", (17, 40, 11), (23, 42, 17.5), TR),
 ("spire_l", (-5, 42, 13), (-3, 46, 15), G), ("spire_r", (19, 42, 13), (21, 46, 15), G),
 ("arch", (0, 38, 13.5), (16, 41, 16), TR), ("arch_mid", (3, 41, 13.5), (13, 44, 16), TR), ("crown_l", (3, 44, 14), (5, 47, 16), G), ("crown_m", (7, 44, 14), (9, 48, 16), G), ("crown_r", (11, 44, 14), (13, 47, 16), G), ("heart", (6, 39, 13), (10, 43, 14), G)]
js(os.path.join(HERE, "throne_spec.json"), [dict(name=n, frm=f, to=t, mat=k) for n, f, t, k in throne])
def faces(f, t, mat, dy):
    w = [t[i] - f[i] for i in range(3)]
    def uv(a, b): a = min(a, 16); b = min(b, 16); return [0, 0, a, b]
    return {"north": {"uv": uv(w[0], w[1]), "texture": "#" + mat}, "south": {"uv": uv(w[0], w[1]), "texture": "#" + mat}, "east": {"uv": uv(w[2], w[1]), "texture": "#" + mat}, "west": {"uv": uv(w[2], w[1]), "texture": "#" + mat}, "up": {"uv": uv(w[0], w[2]), "texture": "#" + mat}, "down": {"uv": uv(w[0], w[2]), "texture": "#" + mat}}
TEX = {k: block("cobalt_throne_" + k) for k in (M, TR, C, G)}; TEX["particle"] = TEX[M]
lower, upper, full = [], [], []
for n, f, t, k in throne:
    for lo, hi, out, dy in ((0, 16, lower, 0), (16, 48, upper, 16)):
        a, b = max(f[1], lo), min(t[1], hi)
        if a >= b: continue
        ff, tt = [f[0], a - dy, f[2]], [t[0], b - dy, t[2]]; e = {"name": n, "from": ff, "to": tt, "faces": faces(ff, tt, k, dy)}
        if a != f[1]: e["faces"].pop("down")
        if b != t[1]: e["faces"].pop("up")
        if k == G: e["light_emission"] = 12
        out.append(e)
    s = 1 / 3; ff = [8 + (f[0] - 8) * s, f[1] * s, 8 + (f[2] - 5) * s]; tt = [8 + (t[0] - 8) * s, t[1] * s, 8 + (t[2] - 5) * s]
    full.append({"from": ff, "to": tt, "faces": faces(f, t, k, 0)})
js(f"{A}/models/block/cobalt_throne_lower.json", {"parent": "minecraft:block/block", "textures": TEX, "elements": lower}); js(f"{A}/models/block/cobalt_throne_upper.json", {"parent": "minecraft:block/block", "textures": TEX, "elements": upper})
js(f"{A}/models/item/cobalt_throne.json", {"parent": "minecraft:block/block", "textures": TEX, "elements": full}); item("cobalt_throne", "cobaltified:item/cobalt_throne")
js(f"{A}/blockstates/cobalt_throne.json", {"variants": {f"facing={d},half={h}": dict(model=block("cobalt_throne_" + h), **({"y": r} if r else {})) for d, r in (("north", 0), ("east", 90), ("south", 180), ("west", 270)) for h in ("lower", "upper")}})

# the guard model lives in guard_model.py
R = random.Random(77)
STEEL, SHADE, EDGE = hexc(0x2C62CE), hexc(0x1B3C8E), hexc(0xB4CDF2)

# spawn egg: the King's egg recoloured darker is not his own look, so paint a simple egg with a visor slit
egg = {}
SH = ["......####......", ".....######.....", "....########....", "...##########...", "...##########...", "..############..", "..############..", "..############..", "..############..", "..############..", "..############..", "...##########...", "...##########...", "....########....", "......####......"]
for y, row in enumerate(SH):
    for x, ch in enumerate(row):
        if ch == "#":
            c = mix(STEEL, WHITE if R.random() < .5 else NAVY, R.random() * .1); c = mix(c, SHADE, max(0, (x + y - 12) / 18))
            if x and row[x - 1] == "." : c = mix(c, EDGE, .4)
            if y == 6 and 4 <= x <= 11: c = NAVY
            if y == 7 and 4 <= x <= 11: c = WHITE if x in (6, 9) else CYAN
            if y == 8 and 4 <= x <= 11: c = NAVY
            if x in (7, 8) and y < 4: c = CYAN
            egg[x, y + 1] = c
png(f"{A}/textures/item/cobalt_guard_spawn_egg.png", 16, 16, egg)
js(f"{A}/models/item/cobalt_guard_spawn_egg.json", {"parent": "minecraft:item/generated", "textures": {"layer0": "cobaltified:item/cobalt_guard_spawn_egg"}}); item("cobalt_guard_spawn_egg", "cobaltified:item/cobalt_guard_spawn_egg")

# ------------------------------------------------------------------ data: loot, recipes, tags, lang
ALL = ["cobalt_bricks", "dark_cobalt_bricks", "polished_cobalt", "chiseled_cobalt", "cobalt_pillar", "cobalt_lamp"] + [f"{f}_{k}" for f in ("cobalt_brick", "dark_cobalt_brick") for k in ("stairs", "slab", "wall")]
def selfdrop(n, extra=None): js(f"{D}/loot_table/blocks/{n}.json", {"type": "minecraft:block", "pools": [{"rolls": 1, "condition": {"type": "minecraft:survives_explosion"}, "entries": [dict({"type": "minecraft:item", "name": "cobaltified:" + n}, **(extra or {}))]}]})
for n in ALL:
    selfdrop(n, {"modifier": {"type": "minecraft:set_count", "count": 2, "condition": {"type": "minecraft:match_block", "blocks": "cobaltified:" + n, "state": {"type": "double"}}}} if n.endswith("slab") else None)
selfdrop("cobalt_throne", {"condition": {"type": "minecraft:match_block", "blocks": "cobaltified:cobalt_throne", "state": {"half": "lower"}}, "modifier": {"type": "minecraft:copy_state", "block": "cobaltified:cobalt_throne", "properties": ["waxed"]}})
js(f"{D}/loot_table/entities/cobalt_guard.json", {"type": "minecraft:entity", "pools": [{"rolls": 1, "entries": [{"type": "minecraft:item", "name": "cobaltified:cobalt_nugget", "modifier": [{"type": "minecraft:set_count", "count": {"type": "minecraft:uniform", "min": 1, "max": 3}}, {"type": "minecraft:enchanted_count_increase", "count": {"type": "minecraft:uniform", "min": 0, "max": 1}, "enchantment": "minecraft:looting"}]}]}]})
def I(n): return "cobaltified:" + n if ":" not in n else n
def shaped(name, pat, key, res, cnt): js(f"{D}/recipe/{name}.json", {"type": "minecraft:crafting_shaped", "category": "building", "pattern": pat, "key": {k: I(v) for k, v in key.items()}, "result": {"id": I(res), "count": cnt}})
shaped("cobalt_bricks", ["###", "#C#", "###"], {"#": "minecraft:stone_bricks", "C": "cobalt_ingot"}, "cobalt_bricks", 8)
shaped("dark_cobalt_bricks", ["###", "#C#", "###"], {"#": "minecraft:deepslate_bricks", "C": "cobalt_ingot"}, "dark_cobalt_bricks", 8)
shaped("polished_cobalt", ["##", "##"], {"#": "cobalt_bricks"}, "polished_cobalt", 4)
shaped("chiseled_cobalt", ["#", "#"], {"#": "cobalt_brick_slab"}, "chiseled_cobalt", 1)
shaped("cobalt_pillar", ["#", "#"], {"#": "polished_cobalt"}, "cobalt_pillar", 2)
shaped("cobalt_lamp", [" N ", "NGN", " N "], {"N": "cobalt_nugget", "G": "minecraft:glowstone"}, "cobalt_lamp", 1)
for f, b in (("cobalt_brick", "cobalt_bricks"), ("dark_cobalt_brick", "dark_cobalt_bricks")):
    shaped(f + "_stairs", ["#  ", "## ", "###"], {"#": b}, f + "_stairs", 4); shaped(f + "_slab", ["###"], {"#": b}, f + "_slab", 6); shaped(f + "_wall", ["###", "###"], {"#": b}, f + "_wall", 6)
ids = [I(n) for n in ALL] + ["cobaltified:cobalt_throne"]
p = f"{MC}/tags/block/mineable/pickaxe.json"; t = json.load(open(p)); t["values"] = list(dict.fromkeys(t["values"] + ids)); js(p, t)
for tier in ("wooden", "gold", "stone", "copper", "iron", "diamond"): js(f"{MC}/tags/block/incorrect_for_{tier}_tool.json", {"replace": False, "values": ["cobaltified:cobalt_throne", "cobaltified:cobalt_ore", "cobaltified:deepslate_cobalt_ore"]})  # netherite or better only
js(f"{MC}/tags/block/walls.json", {"replace": False, "values": ["cobaltified:cobalt_brick_wall", "cobaltified:dark_cobalt_brick_wall"]})
js(f"{D}/tags/block/palace_blocks.json", {"values": ids})   # the King never breaks these
p = f"{A}/lang/en_us.json"; l = json.load(open(p))
for n in ALL + ["cobalt_throne"]: l[f"block.cobaltified.{n}"] = l[f"item.cobaltified.{n}"] = n.replace("_", " ").title()
l["entity.cobaltified.cobalt_guard"] = "Cobalt Guard"; l["item.cobaltified.cobalt_guard_spawn_egg"] = "Cobalt Guard Spawn Egg"; js(p, l)
print("ok", len(ALL), "blocks; throne parts", len(throne), "lower", len(lower), "upper", len(upper))
