"""What shines at night on buildings and platforms, rendered as plain grey for tools/gen_lights.py to pack.

Panes of glass are RANK_LOW to 1, a grey each, which the game lights the brightest of first, so some windows in a
building stay dark. On platforms and anything else in ALWAYS the glass is white, and what's near a lamp is grey
by how close it is. Everything else is black and hides what's behind it.
"""

import bpy

import parts
import rig

# Files with something to light. Engine houses are drawn again over their trains, so theirs wouldn't show.
LIT = ("house_", "part_", "station_", "terminal_", "hangar_", "tower_", "strip_hut", "pad_shed", "garage_", "road_stop_", "dock_",
       "shipyard_", "seaplane_", "guide_station_", "tube_station_")
# Those whose lights are all on, with lamps lighting what's round them.
ALWAYS = ("station_", "road_stop_", "guide_station_", "tube_station_")
GLASS = ("glass", "window band", "skylight")
NOT_LIT = ("cab glass", "cockpit glass", "glass balustrade")
LAMPS = ("lamp glass", "lamp globe", "lamp lens", "lamp shade", "wall lamp", "door lamp", "flood glass", "floodlight", "canopy light", "lobby light")
RANK_LOW = 0.3
# A pane wider than this, in tiles, is a wall of glass, lit in bays of BAY.
WIDE = 0.2
BAY = 0.1
# How far a platform lamp reaches, in tiles, and how grey what's right by it is.
REACH = 0.42
POOL = 0.45


def shot(out, name, build, placed, heading, rise):
    target = out / name.replace(".png", "_lights.png")
    if not name.startswith(LIT) or target.exists():
        return
    rig.clear()
    parts._materials.clear()
    scene = rig.setup(samples=16)
    scene.view_settings.view_transform = "Raw"
    scene.world.node_tree.nodes["Background"].inputs[1].default_value = 0.0
    scene.cycles.max_bounces = 0
    model = parts.Model(name)
    build(model)
    if placed:
        model.place(heading).scale.z = rise
    bpy.context.view_layer.update()
    always = name.startswith(ALWAYS)
    lamps = []
    names = set()
    for o in model.objects:
        for slot in o.material_slots:
            if slot.material:
                names.add(slot.material.name.split(".")[0])
                if is_lamp(slot.material.name):
                    corners = [o.matrix_world @ v.co for v in o.data.vertices]
                    lamps.append(sum(corners, corners[0] * 0) / len(corners))
    print("LIGHTS", name, sorted(n for n in names if "glass" in n or "lamp" in n or "light" in n), len(lamps))
    dark = pool(lamps[:12]) if always and lamps else grey(0.0)
    white = grey(1.0)
    n = 0
    for o in model.objects:
        if o.type != "MESH":
            continue
        o.visible_camera = not o.get("unseen", False)
        for slot in o.material_slots:
            if slot.material is None:
                continue
            if is_lamp(slot.material.name):
                slot.material = white
            elif not is_glass(slot.material.name):
                slot.material = dark
            elif always:
                slot.material = white
            else:
                # The golden ratio's steps spread the greys evenly however few panes there are.
                n += 1
                rank = RANK_LOW + (1 - RANK_LOW) * (n * 0.61803399 % 1.0)
                xs = [o.matrix_world @ v.co for v in o.data.vertices]
                wide = max(max(v[k] for v in xs) - min(v[k] for v in xs) for k in (0, 1))
                slot.material = bays(rank) if wide > WIDE else grey(rank)
    rig.render(str(target))


def is_lamp(name):
    return name.startswith(LAMPS)


def is_glass(name):
    return any(g in name for g in GLASS) and not name.startswith(NOT_LIT + LAMPS)


def _shader(name):
    m = bpy.data.materials.new(name)
    m.use_nodes = True
    nt = m.node_tree
    nt.nodes.clear()
    glow = nt.nodes.new("ShaderNodeEmission")
    out = nt.nodes.new("ShaderNodeOutputMaterial")
    nt.links.new(glow.outputs["Emission"], out.inputs["Surface"])
    return m, nt, glow


def grey(v):
    m, _, glow = _shader("grey")
    glow.inputs["Color"].default_value = (v, v, v, 1)
    return m


def bays(seed):
    """A grey for each bay of a wall of glass."""
    m, nt, glow = _shader("bays")
    geo = nt.nodes.new("ShaderNodeNewGeometry")
    snap = nt.nodes.new("ShaderNodeVectorMath")
    snap.operation = "SNAP"
    snap.inputs[1].default_value = (BAY, BAY, 10.0)
    noise = nt.nodes.new("ShaderNodeTexWhiteNoise")
    noise.noise_dimensions = "4D"
    noise.inputs["W"].default_value = seed * 97.0
    span = nt.nodes.new("ShaderNodeMapRange")
    span.inputs["To Min"].default_value = RANK_LOW
    nt.links.new(geo.outputs["Position"], snap.inputs[0])
    nt.links.new(snap.outputs["Vector"], noise.inputs["Vector"])
    nt.links.new(noise.outputs["Value"], span.inputs["Value"])
    nt.links.new(span.outputs["Result"], glow.inputs["Color"])
    return m


def pool(lamps):
    """Grey by how near the closest of lamps is."""
    m, nt, glow = _shader("pool")
    geo = nt.nodes.new("ShaderNodeNewGeometry")
    up = nt.nodes.new("ShaderNodeSeparateXYZ")
    nt.links.new(geo.outputs["Position"], up.inputs["Vector"])
    last = None
    for at in lamps:
        far = nt.nodes.new("ShaderNodeVectorMath")
        far.operation = "DISTANCE"
        far.inputs[1].default_value = at
        fall = nt.nodes.new("ShaderNodeMapRange")
        fall.interpolation_type = "SMOOTHSTEP"
        fall.inputs["From Max"].default_value = REACH
        fall.inputs["To Min"].default_value = POOL
        fall.inputs["To Max"].default_value = 0.0
        nt.links.new(geo.outputs["Position"], far.inputs[0])
        nt.links.new(far.outputs["Value"], fall.inputs["Value"])
        # Only what's below it, so a lamp under a roof doesn't light the top.
        under = nt.nodes.new("ShaderNodeMath")
        under.operation = "LESS_THAN"
        under.inputs[1].default_value = at.z + 0.01
        nt.links.new(up.outputs["Z"], under.inputs[0])
        lit = nt.nodes.new("ShaderNodeMath")
        lit.operation = "MULTIPLY"
        nt.links.new(fall.outputs["Result"], lit.inputs[0])
        nt.links.new(under.outputs["Value"], lit.inputs[1])
        got = lit.outputs["Value"]
        if last is not None:
            most = nt.nodes.new("ShaderNodeMath")
            most.operation = "MAXIMUM"
            nt.links.new(last, most.inputs[0])
            nt.links.new(got, most.inputs[1])
            got = most.outputs["Value"]
        last = got
    nt.links.new(last, glow.inputs["Color"])
    return m
