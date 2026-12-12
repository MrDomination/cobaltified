"""Turns cobalt_king.bbmodel into the Java createBodyLayer() body used by CobaltKingModel.
Run: python export_java_model.py  -> prints Java code (pasted between the GENERATED markers)."""
import json, os
d = json.load(open(os.path.join(os.path.dirname(os.path.abspath(__file__)), "cobalt_king.bbmodel")))
els = {e["uuid"]: e for e in d["elements"]}
groups = {g["uuid"]: g for g in d.get("groups", [])}  # format 5 keeps group data apart from the outliner tree
f = lambda v: f"{v:g}F"
out = []
def walk(node, parent_var, parent_pivot):
    g = {**groups.get(node["uuid"], {}), **node}
    o = g["origin"]
    rot = g.get("rotation", [0, 0, 0])
    assert not any(rot), f"{g['name']} is posed; save the model standing"
    # Blockbench (Y up, feet at 0) -> Java model space (Y down, feet at 24)
    off = (o[0] - parent_pivot[0], -(o[1] - parent_pivot[1]), o[2] - parent_pivot[2])
    if parent_var == "mesh": off = (o[0], 24 - o[1], o[2])
    cubes = ""
    for c in g["children"]:
        if isinstance(c, str):
            e = els[c]
            assert not e.get("rotation") or not any(e["rotation"]), e["name"]
            fr, to = e["from"], e["to"]
            size = [round(to[i] - fr[i]) for i in range(3)]
            x, y, z = fr[0] - o[0], -(to[1] - o[1]), fr[2] - o[2]
            u, v = e.get("uv_offset", [0, 0])  # Blockbench omits it when it is 0,0
            inf = e.get("inflate") or 0
            m = ".mirror()" if e.get("mirror_uv") else ".mirror(false)"
            cubes += f"\n            .texOffs({u}, {v}){m}.addBox({f(x)}, {f(y)}, {f(z)}, {f(size[0])}, {f(size[1])}, {f(size[2])}, new CubeDeformation({f(inf)}))"
    var = g["name"]
    out.append(f"        PartDefinition {var} = {parent_var}.addOrReplaceChild(\"{var}\", CubeListBuilder.create(){cubes},\n            PartPose.offset({f(off[0])}, {f(off[1])}, {f(off[2])}));")
    for c in g["children"]:
        if isinstance(c, dict): walk(c, var, o)
for g in d["outliner"]:
    walk(g, "mesh", [0, 0, 0])
print("\n".join(out))
