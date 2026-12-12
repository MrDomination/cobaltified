"""
Cobalt King rig spec + UV packer (Minecraft-shaped, heavily jointed).

Run:  python cobalt_king_rig.py
Writes cobalt_king_rig.json next to this file. The texture painter (paint_cobalt_king.ps1) and the
Blockbench builder both read it, so this file is the single source of truth for the model's shape.

Shape: classic Minecraft player proportions (head 8x8x8, body 8x12x4, arms/legs 4x12x4) wearing the
Cobalt Helmet (with a T-shaped visor) + crown, chestplate, leggings, boots and the cape.
Every part is split into segments on their own bones so each joint can rotate on any axis:
  body = abdomen + chest, arm = upper arm + forearm + hand, leg = thigh + shin + foot, cape = 3 parts.

Each segment's texture is cut from the matching rows of the classic 64x32 layout ("src"), so the
segments line up seamlessly when the model stands straight.

Coordinates: Blockbench Modded Entity space, Y up, feet at y=0, facing north (-Z), right side = -X.
"""
import json, os

TEX_W, TEX_H = 128, 64
# classic 64x32 box-UV origins and sizes of the source parts
SRC = {"head": ([0, 0], [8, 8, 8]), "body": ([16, 16], [8, 12, 4]),
       "arm": ([40, 16], [4, 12, 4]), "leg": ([0, 16], [4, 12, 4]), "cape": ([0, 0], [10, 16, 1])}

bones, cubes = [], []

def bone(name, parent, pivot):
    bones.append({"name": name, "parent": parent, "pivot": pivot})

def cube(b, name, frm, to, src=None, rows=None, mat=None, mirror_of=None, inflate=0):
    cubes.append({"bone": b, "name": name, "from": frm, "to": to, "src": src, "rows": rows,
                  "mat": mat, "mirror_of": mirror_of, "inflate": inflate})

bone("root", None, [0, 0, 0])
bone("pelvis", "root", [0, 12, 0])

# torso: abdomen (lower half of the body texture) + chest (upper half)
bone("abdomen", "pelvis", [0, 12, 0])
cube("abdomen", "abdomen", [-4, 12, -2], [4, 18, 2], "body", [6, 12])
bone("chest", "abdomen", [0, 18, 0])
cube("chest", "chest", [-4, 18, -2], [4, 24, 2], "body", [0, 6])

# head on a neck joint, crown on the helm
bone("neck", "chest", [0, 24, 0])
bone("head", "neck", [0, 24, 0])
cube("head", "helm", [-4, 24, -4], [4, 32, 4], "head", [0, 8])
bone("crown", "head", [0, 32, 0])
# crown: flush with the sides of the head (tiny inflate only to avoid flicker), 6 tall
cube("crown", "crown_band", [-4, 31, -4], [4, 33, 4], mat="crown_band", inflate=0.05)
for n, (x0, z0, x1, z1, top, mat) in {
    "point_front": (-1, -4, 1, -3, 37, "spike_gem"), "point_back": (-1, 3, 1, 4, 37, "spike_gem"),
    "point_right": (-4, -1, -3, 1, 37, "spike_gem"), "point_left": (3, -1, 4, 1, 37, "spike_gem"),
    "point_fr": (-4, -4, -3, -3, 36, "spike"), "point_fl": (3, -4, 4, -3, 36, "spike"),
    "point_br": (-4, 3, -3, 4, 36, "spike"), "point_bl": (3, 3, 4, 4, 36, "spike")}.items():
    cube("crown", n, [x0, 33, z0], [x1, top, z1], mat=mat)

# arms: upper arm (rows 0-6) + forearm (6-10) + hand (10-12); left arm mirrors the right's texture
for side, s in (("right", -1), ("left", 1)):
    def X(a, b): return (a, b) if s == -1 else (-b, -a)
    m = (lambda n: n.replace("left", "right")) if s == 1 else (lambda n: None)
    bone(f"{side}_upper_arm", "chest", [s * 5, 22, 0])
    x0, x1 = X(-8, -4); cube(f"{side}_upper_arm", f"{side}_upper_arm", [x0, 18, -2], [x1, 24, 2], "arm", [0, 6], mirror_of=m(f"{side}_upper_arm"))
    bone(f"{side}_forearm", f"{side}_upper_arm", [s * 6, 18, 0])
    x0, x1 = X(-8, -4); cube(f"{side}_forearm", f"{side}_forearm", [x0, 14, -2], [x1, 18, 2], "arm", [6, 10], mirror_of=m(f"{side}_forearm"))
    bone(f"{side}_hand", f"{side}_forearm", [s * 6, 14, 0])
    x0, x1 = X(-8, -4); cube(f"{side}_hand", f"{side}_hand", [x0, 12, -2], [x1, 14, 2], "arm", [10, 12], mirror_of=m(f"{side}_hand"))

# legs: thigh (rows 0-6) + shin (6-10) + foot (10-12)
for side, s in (("right", -1), ("left", 1)):
    def X(a, b): return (a, b) if s == -1 else (-b, -a)
    m = (lambda n: n.replace("left", "right")) if s == 1 else (lambda n: None)
    bone(f"{side}_thigh", "pelvis", [s * 2, 12, 0])
    x0, x1 = X(-4, 0); cube(f"{side}_thigh", f"{side}_thigh", [x0, 6, -2], [x1, 12, 2], "leg", [0, 6], mirror_of=m(f"{side}_thigh"))
    bone(f"{side}_shin", f"{side}_thigh", [s * 2, 6, 0])
    x0, x1 = X(-4, 0); cube(f"{side}_shin", f"{side}_shin", [x0, 2, -2], [x1, 6, 2], "leg", [6, 10], mirror_of=m(f"{side}_shin"))
    bone(f"{side}_foot", f"{side}_shin", [s * 2, 2, 0])
    x0, x1 = X(-4, 0); cube(f"{side}_foot", f"{side}_foot", [x0, 0, -2], [x1, 2, 2], "leg", [10, 12], mirror_of=m(f"{side}_foot"))

# cape in three segments hanging off the chest
bone("cape_top", "chest", [0, 24, 2.5])
cube("cape_top", "cape_top", [-5, 20, 2], [5, 24, 3], mat="cape")
bone("cape_mid", "cape_top", [0, 20, 2.5])
cube("cape_mid", "cape_mid", [-5, 13, 2], [5, 20, 3], mat="cape")   # 7 tall: emblem sits clear of both hinges
bone("cape_low", "cape_mid", [0, 13, 2.5])
cube("cape_low", "cape_low", [-5, 8, 2], [5, 13, 3], mat="cape")


# ---------------- joint pieces: cover the gap that opens when a segment bends ----------------
# Each limb joint has TWO slightly inflated blocks centred on the pivot: one on the upper segment and
# one on the lower segment. Whichever way the joint bends, their union covers the wedge that opens.
cube("abdomen", "waist_ring", [-4, 16.5, -2], [4, 19.5, 2], mat="joint", inflate=0.2)        # 8x3x4
cube("chest", "neck_collar", [-3, 23, -2], [3, 25, 2], mat="joint", inflate=0.1)             # 6x2x4: same depth as the body so it never pokes out above the cape
for side, s in (("right", -1), ("left", 1)):
    def X(a, b): return (a, b) if s == -1 else (-b, -a)
    x0, x1 = X(-8, -4)
    cube("chest", f"{side}_shoulder_plate", [x0, 20, -2], [x1, 24, 2], mat="shoulder", inflate=0.35)          # 4x4x4
    cube(f"{side}_upper_arm", f"{side}_elbow_joint", [x0, 16, -2], [x1, 20, 2], mat="joint", inflate=0.2)
    cube(f"{side}_forearm", f"{side}_wrist_joint", [x0, 13, -2], [x1, 15, 2], mat="joint", inflate=0.15)      # 4x2x4
    x0, x1 = X(-4, 0)
    cube("pelvis", f"{side}_hip_joint", [x0, 10, -2], [x1, 13, 2], mat="joint", inflate=0.25)                 # 4x3x4
    cube(f"{side}_thigh", f"{side}_knee_joint", [x0, 4, -2], [x1, 8, 2], mat="joint", inflate=0.2)
    cube(f"{side}_shin", f"{side}_ankle_joint", [x0, 1, -2], [x1, 3, 2], mat="joint", inflate=0.15)
    cube(f"{side}_thigh", f"{side}_hip_joint_2", [x0, 10, -2], [x1, 13, 2], mat="joint", inflate=0.2)
    cube(f"{side}_shin", f"{side}_knee_joint_2", [x0, 4, -2], [x1, 8, 2], mat="joint", inflate=0.25)
    cube(f"{side}_foot", f"{side}_ankle_joint_2", [x0, 1, -2], [x1, 3, 2], mat="joint", inflate=0.2)
    x0, x1 = X(-8, -4)
    cube(f"{side}_upper_arm", f"{side}_shoulder_joint", [x0, 20, -2], [x1, 24, 2], mat="joint", inflate=0.3)
    cube(f"{side}_forearm", f"{side}_elbow_joint_2", [x0, 16, -2], [x1, 20, 2], mat="joint", inflate=0.25)
    cube(f"{side}_hand", f"{side}_wrist_joint_2", [x0, 13, -2], [x1, 15, 2], mat="joint", inflate=0.2)

# ---------------- box-UV packing (mirrored cubes reuse their twin's region) ----------------
for c in cubes:
    c["size"] = [round(c["to"][i] - c["from"][i]) for i in range(3)]
items = [(2 * (c["size"][0] + c["size"][2]), c["size"][2] + c["size"][1], i)
         for i, c in enumerate(cubes) if not c["mirror_of"]]
items.sort(key=lambda t: (-t[1], -t[0]))
x = y = shelf = 0
for bw, bh, i in items:
    if x + bw > TEX_W:
        x, y, shelf = 0, y + shelf, 0
    cubes[i]["uv"] = [x, y]; x += bw; shelf = max(shelf, bh)
assert y + shelf <= TEX_H, f"texture too small: needs {y + shelf}px"
by_name = {c["name"]: c for c in cubes}
for c in cubes:
    if c["mirror_of"]:
        c["uv"] = by_name[c["mirror_of"]]["uv"]

json.dump({"texture": [TEX_W, TEX_H], "src": SRC, "bones": bones, "cubes": cubes},
          open(os.path.join(os.path.dirname(os.path.abspath(__file__)), "cobalt_king_rig.json"), "w"), indent=1)
print(f"{len(bones)} bones, {len(cubes)} cubes, texture rows used: {y + shelf}/{TEX_H}")
