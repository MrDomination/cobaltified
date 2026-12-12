"""Cobalt Guard v2: shape, texture and Java body layer from one place.
Run: python guard_model.py -> texture png, guard_spec.json (for Blockbench) and the layer inside CobaltGuardModel.java"""
import json, os, re, struct, zlib
HERE = os.path.dirname(os.path.abspath(__file__)); ROOT = os.path.join(HERE, "..")
TW, TH = 128, 64
H = lambda h: (h >> 16 & 255, h >> 8 & 255, h & 255)
def mix(a, b, t): t = max(0, min(1, t)); return tuple(round(a[i] + (b[i] - a[i]) * t) for i in range(3))
BLACK, UNDER, SHADE, BASE, BRIGHT, SILVER, WHITE, CYAN = map(H, (0x060B22, 0x13235A, 0x1B3C8E, 0x2C62CE, 0x5C92EE, 0xB4CDF2, 0xECF6FF, 0x3FE0F8))

# ---------------------------------------------------------------- painters: (x, y, w, h) -> colour
def plate(base=BASE, trim=None, fade=.5):
    def f(x, y, w, h):
        c = mix(mix(base, BRIGHT, .30), SHADE, (y + .5) / h * fade + abs((x + .5) / w - .42) * .22)
        if y == 0: c = mix(c, trim or BRIGHT, .85)
        elif h > 2 and y == h - 1: c = mix(c, SHADE, .75)
        if x == 0 and y: c = mix(c, BRIGHT, .28)
        if x == w - 1: c = mix(c, SHADE, .35)
        return c
    return f
def flat(c): return lambda x, y, w, h: mix(c, SHADE, (y / max(1, h)) * .25)
silver = lambda x, y, w, h: mix(mix(SILVER, WHITE, .45 if y == 0 else 0), H(0x6E8CC4), (y + .5) / h * .55)
mail = lambda x, y, w, h: mix(UNDER, SHADE, .45 if (x + y) % 2 == 0 else 0)

def helm_front(x, y, w, h):
    if y in (3, 4):                                      # the dark slit under the brow
        if y == 3 and x in (1, 2, 5, 6): return CYAN if x in (1, 6) else mix(CYAN, WHITE, .7)
        return BLACK if 0 < x < 7 else mix(BASE, SHADE, .6)
    if x in (3, 4) and y > 4: return mix(BRIGHT, SILVER, .35)
    return plate()(x, y, w, h)
def helm_side(x, y, w, h):
    if y in (3, 4) and x >= w - 2: return BLACK          # the slit wraps round the corner
    if x == 2 and y > 2: return mix(BASE, SHADE, .7)      # hinge line
    if (x, y) == (3, 5): return SILVER
    return plate()(x, y, w, h)
def helm_top(x, y, w, h): return mix(BRIGHT, BASE, abs(x - 3.5) / 4)
def breast(x, y, w, h):
    if x in (3, 4) and y in (2, 3): return WHITE if (x, y) == (3, 2) else CYAN      # heart gem in a silver setting
    if (x in (2, 5) and y in (2, 3)) or (x in (3, 4) and y in (1, 4)): return SILVER
    if y == 0: return SILVER if x in (0, 1, 6, 7) else mix(BRIGHT, SILVER, .4)
    c = mix(mix(BASE, BRIGHT, .4), SHADE, y / h * .5)
    if x in (3, 4): c = mix(c, BRIGHT, .5)               # raised centre ridge
    if x in (0, 7): c = mix(c, SHADE, .45)
    if y == h - 1: c = mix(SILVER, BRIGHT, .4)
    return c
def back(x, y, w, h):
    if x in (3, 4): return mix(BASE, SHADE, .65)
    return plate()(x, y, w, h)
def belly(x, y, w, h):                                   # laminated plates over the stomach
    if y < 6: return mail(x, y, w, h)
    c = mix(BASE, SHADE, .25 + .35 * (y % 2)); return mix(c, SHADE, .4) if x in (0, w - 1) else c
def belt(x, y, w, h):
    if x in (3, 4): return CYAN if y == 0 else SILVER
    return mix(UNDER, SHADE, .5 if y == 0 else 0)
def shoulder(x, y, w, h):
    if y == h - 1: return SILVER
    return plate(fade=.35)(x, y, w, h)
def ear(x, y, w, h): return WHITE if y == 0 else mix(SILVER, BRIGHT, (y - 1) / max(1, h - 1) * .7)   # silver plate fading to blue
def arm(x, y, w, h): return mail(x, y, w, h) if y < 8 else mix(UNDER, BLACK, .3)
def leg(x, y, w, h): return mail(x, y, w, h)
def gauntlet(x, y, w, h):
    if y == 0: return SILVER
    if y == 3: return mix(BASE, SHADE, .7)
    return plate()(x, y, w, h)
def greave(x, y, w, h):
    if x in (1, 2) and y < 4: return mix(BRIGHT, SILVER, .35)
    if y == 4: return SILVER
    return plate()(x, y, w, h)
def knee(x, y, w, h): return SILVER if y == 0 else mix(BASE, BRIGHT, .6 if x in (1, 2) else .1)
def tasset(x, y, w, h):
    if y == h - 1: return SILVER
    return mix(BASE, SHADE, .55) if y == 1 else plate(fade=.3)(x, y, w, h)

A = lambda f, **k: dict({"front": f, "side": f, "back": f, "top": f, "bottom": flat(UNDER)}, **k)
# bone, name, from, to (px, y up, front -z), inflate, painters, mirror_of
P = [
 ("head", "helm", (-4, 24, -4), (4, 32, 4), 0, A(plate(), front=helm_front, side=helm_side, top=helm_top), None),
 ("head", "brow", (-4, 29, -5), (4, 30, -4), .1, A(silver), None),
 ("head", "chin", (-2, 24, -5), (2, 27, -4), 0, A(plate(trim=SILVER)), None),
 ("head", "ridge", (-1, 31, -5), (1, 33, 4), 0, A(silver), None),
 ("head", "ridge_back", (-1, 26, 4), (1, 33, 5), 0, A(silver), None),
 ("head", "right_ear_plate", (-5, 27, -1), (-4, 31, 3), 0, A(ear), None),
 ("head", "left_ear_plate", (4, 27, -1), (5, 31, 3), 0, None, "right_ear_plate"),
 ("body", "torso", (-4, 12, -2), (4, 24, 2), 0, A(belly), None),
 ("body", "breastplate", (-4, 17, -2), (4, 24, 2), .55, A(plate(), front=breast, back=back), None),
 ("body", "gorget", (-3, 23, -3), (3, 25, 3), .1, A(silver), None),
 ("body", "belt", (-4, 12, -2), (4, 14, 2), .4, A(flat(UNDER), front=belt, side=lambda x, y, w, h: mix(UNDER, SHADE, .5 if y == 0 else 0)), None),
 ("right_arm", "right_arm", (-8, 12, -2), (-4, 24, 2), 0, A(arm), None),
 ("right_arm", "right_shoulder", (-9, 21, -3), (-4, 25, 3), .15, A(shoulder), None),
 ("right_arm", "right_shoulder_low", (-9, 19, -2), (-5, 21, 2), .25, A(shoulder), None),
 ("right_arm", "right_gauntlet", (-8, 12, -2), (-4, 18, 2), .35, A(gauntlet), None),
 ("left_arm", "left_arm", (4, 12, -2), (8, 24, 2), 0, None, "right_arm"),
 ("left_arm", "left_shoulder", (4, 21, -3), (9, 25, 3), .15, None, "right_shoulder"),
 ("left_arm", "left_shoulder_low", (5, 19, -2), (9, 21, 2), .25, None, "right_shoulder_low"),
 ("left_arm", "left_gauntlet", (4, 12, -2), (8, 18, 2), .35, None, "right_gauntlet"),
 ("right_leg", "right_leg", (-4, 0, -2), (0, 12, 2), 0, A(leg), None),
 ("right_leg", "right_tasset", (-4, 8, -2), (0, 12, 2), .45, A(tasset), None),
 ("right_leg", "right_greave", (-4, 0, -2), (0, 6, 2), .3, A(greave, bottom=flat(BLACK)), None),
 ("right_leg", "right_knee", (-4, 5, -3), (0, 7, -2), -.15, A(knee), None),
 ("left_leg", "left_leg", (0, 0, -2), (4, 12, 2), 0, None, "right_leg"),
 ("left_leg", "left_tasset", (0, 8, -2), (4, 12, 2), .45, None, "right_tasset"),
 ("left_leg", "left_greave", (0, 0, -2), (4, 6, 2), .3, None, "right_greave"),
 ("left_leg", "left_knee", (0, 5, -3), (4, 7, -2), -.15, None, "right_knee"),
]
PIV = {"head": (0, 24, 0), "body": (0, 24, 0), "right_arm": (-5, 22, 0), "left_arm": (5, 22, 0), "right_leg": (-2, 12, 0), "left_leg": (2, 12, 0)}
# the leg plates overlap in the middle: make the left ones a hair smaller so nothing flickers
P = [p[:4] + (p[4] - .03,) + p[5:] if p[0] == 'left_leg' and p[4] else p for p in P]
size = {p[1]: [p[3][i] - p[2][i] for i in range(3)] for p in P}
items = sorted([p for p in P if not p[6]], key=lambda p: (-(size[p[1]][1] + size[p[1]][2]), p[1]))
uv, x, y, shelf = {}, 0, 0, 0
for p in items:
    w, h, d = size[p[1]]; bw, bh = 2 * (w + d), h + d
    if x + bw > TW: x, y, shelf = 0, y + shelf, 0
    uv[p[1]] = (x, y); x += bw; shelf = max(shelf, bh)
assert y + shelf <= TH, y + shelf
for p in P:
    if p[6]: uv[p[1]] = uv[p[6]]
px = {}
for b, n, f, t, inf, paint, mir in items:
    w, h, d = size[n]; u, v = uv[n]
    for name, ox, oy, fw, fh in (("top", u + d, v, w, d), ("bottom", u + d + w, v, w, d), ("side", u, v + d, d, h), ("front", u + d, v + d, w, h), ("side2", u + d + w, v + d, d, h), ("back", u + 2 * d + w, v + d, w, h)):
        fn = paint.get(name) or paint["side"]
        for yy in range(fh):
            for xx in range(fw): px[ox + xx, oy + yy] = fn(fw - 1 - xx if name == "side2" else xx, yy, fw, fh)
raw = b"".join(b"\0" + b"".join(bytes(px[(i, j)] + (255,)) if (i, j) in px else b"\0\0\0\0" for i in range(TW)) for j in range(TH))
ch = lambda t, d: struct.pack(">I", len(d)) + t + d + struct.pack(">I", zlib.crc32(t + d))
open(os.path.join(ROOT, "src/main/resources/assets/cobaltified/textures/entity/cobalt_guard.png"), "wb").write(b"\x89PNG\r\n\x1a\n" + ch(b"IHDR", struct.pack(">IIBBBBB", TW, TH, 8, 6, 0, 0, 0)) + ch(b"IDAT", zlib.compress(raw, 9)) + ch(b"IEND", b""))
json.dump({"size": [TW, TH], "pivots": PIV, "cubes": [dict(bone=p[0], name=p[1], frm=p[2], to=p[3], uv=uv[p[1]], inflate=p[4], mirror=bool(p[6])) for p in P]}, open(os.path.join(HERE, "guard_spec.json"), "w"), indent=1)
out = []
for b, pv in PIV.items():
    s = f'        mesh.addOrReplaceChild("{b}", CubeListBuilder.create()'
    for bb, n, f, t, inf, paint, mir in P:
        if bb == b: s += f'\n            .texOffs({uv[n][0]}, {uv[n][1]}).mirror({str(bool(mir)).lower()}).addBox({f[0]-pv[0]}F, {-(t[1]-pv[1])}F, {f[2]-pv[2]}F, {size[n][0]}F, {size[n][1]}F, {size[n][2]}F, new CubeDeformation({inf}F))'
    out.append(s + f',\n            PartPose.offset({pv[0]}F, {24-pv[1]}F, {pv[2]}F));')
J = os.path.join(ROOT, "src/client/java/com/mrdomination80/cobaltified/client/model/CobaltGuardModel.java")
s = open(J, encoding="utf-8").read()
s, k = re.subn(r"(PartDefinition mesh = md\.getRoot\(\);\n).*?(        return LayerDefinition\.create\(md, )\d+, \d+\)", lambda m: m.group(1) + "\n".join(out) + "\n" + m.group(2) + f"{TW}, {TH})", s, flags=re.S)
assert k == 1
open(J, "w", encoding="utf-8").write(s.replace("generated by blockbench/palace_assets.py", "generated by blockbench/guard_model.py"))
print("cubes", len(P), "texture rows", y + shelf)
