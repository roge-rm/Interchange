"""Renders trees, platforms, the engine house and signals for tools/gen_tiles.py to pack.

    blender -b --python tools/blender/render_scenery.py -- OUT_DIR [ONLY] [--lights]

ONLY, if given, renders just the files whose names start with it.

--lights renders only what shines at night, as <name>_lights.png, for tools/gen_lights.py (lights.py).

Files: tree_<kind>_<look>.png, station_<era>_<0 along u, 1 along v>.png and
station_bare_<a>.png (no canopy), depot_<era>_<edge>.png, signal_<0 clear, 1 stop>.png, house_<kind>_<edge>.png (a town
building facing that view edge), part_<piece>_<edge>.png (a piece of an
industry), station_house_<era>_<edge>.png (a station building facing its
platform at that edge), lock_<era * 4 + place>_<edge>.png, hangar_<era>_<edge>.png, tower_<era>.png and
terminal_<size>_<era>_<edge>.png (era 3 the first era with the cab on its roof), each a whole cell at twice the sharpest level.
A file already there is left alone.

Everything but signals comes twice: the thing itself with no shadow, and
<name>_shadow.png, its shadow alone, so the game can lay shadows over the ground
before it draws what stands on it. Then <name>_up.png, how much each pixel faces
the sky, from black (sideways or down) to white (flat on top), for laying snow.

span_deck_<style>_<0 along u, 1 along v>.png and span_pier_... are a tile of
bridge and a step of what holds it up, span_pier_top_... the top step with its cap,
span_pier_taper_<level>_<a>.png and span_pier_foot_taper_<level>_<a>.png concrete steps level steps below the cap,
span_truss_<kind>_<a>.png the other truss tiles (spans.TRUSS_KINDS); span_ramp_<style>_<edge>.png a head on flat ground
climbing to the deck at that view edge; span_portal_<edge>.png
a tunnel mouth; span_road_... the same with a road, by look, its tram rails and arrows; span_shed_<a>.png and span_shed_concrete_<a>.png snow sheds.

Maples, birches and aspens come again for the seasons, as
tree_<kind>_<look>_autumn.png and tree_<kind>_<look>_bare.png.

curve_<layer>_<key>.png are curved track on level tiles, by tools/blender/curve_keys.txt (curve_art.py).

Maglev guideway (maglev.py): guide_<piece>_<shape>.png a piece, guide_set_<mask>.png two or more on a level tile,
guide_curve_<key>.png a curved piece by the bed layer's keys, guide_end_<edge>.png a buffer where a beam stops,
guide_station_<a>.png and guide_station_bare_<a>.png raised platforms, guide_depot_<edge>.png the maintenance hall,
guide_deck_<a>.png, guide_ramp_<edge>.png and guide_portal_<edge>.png its bridges and tunnel mouths.

Hyperloop tube (hyperloop.py): tube_<piece>_<shape>.png, tube_set_<mask>.png, tube_curve_<key>.png and tube_end_<edge>.png
as for guideway, tube_station_<a>.png and tube_station_bare_<a>.png portal platforms, tube_depot_<edge>.png the pod hall,
tube_deck_<a>.png and tube_ramp_<edge>.png its bridges and tube_portal_<edge>.png a bore's entry hall.

pad_shed.png is a drone pad's charging shed (autonomy.py), in the tile's back corner behind the painted landing square.
"""
import sys
from pathlib import Path

sys.path.insert(0, str(Path(__file__).resolve().parent))
import bpy  # noqa: E402

import curve_art  # noqa: E402
import curves  # noqa: E402
import houses  # noqa: E402
import autonomy  # noqa: E402
import hyperloop  # noqa: E402
import industries  # noqa: E402
import lights  # noqa: E402
import maglev  # noqa: E402
import parts  # noqa: E402
import rig  # noqa: E402
import scenery  # noqa: E402
import spans  # noqa: E402
import roadcars  # noqa: E402
import waterside  # noqa: E402

TREES = ["spruce", "pine", "fir", "maple", "birch", "aspen"]
# Buildings are drawn at this share of their modelled height, so towns and trees sit lower against a 25 metre tile.
BUILDING_RISE = 0.75
# Signals and tunnel mouths beside the track, drawn lower to sit right against trains.
SIGNAL_RISE = 0.6
PORTAL_RISE = 0.8
# The seaplane base and strip hut, drawn at the float planes' scale: the shed comes to about 0.85 of a Beaver.
PLANE_RISE = 0.33
# The drone pad's charging shed, drawn at the drones' scale.
PAD_RISE = 0.5
LEAFY = ["maple", "birch", "aspen"]
DECOR = ["boulder", "shrub", "tall_grass"]
PIECES = ["X", "Y", "N", "E", "S", "W"]
# The shapes each piece lies on: flat, and for the straight ones the slopes running along them.
TRACK_SHAPES = {"X": [0, 6, 9], "Y": [0, 3, 12]}
EDGES = ["XM", "XP", "YM", "YP"]


def shadow_catcher():
    bpy.ops.mesh.primitive_plane_add(size=40, location=rig.game(0.5, 0.5, 0))
    plane = bpy.context.object
    plane.is_shadow_catcher = True
    return plane


ONLY = None
LIGHTS = False


def up_material():
    """Shows how much a surface faces up, from its normal, as plain light the render doesn't shade."""
    m = bpy.data.materials.new("up")
    m.use_nodes = True
    nt = m.node_tree
    nt.nodes.clear()
    geo = nt.nodes.new("ShaderNodeNewGeometry")
    sep = nt.nodes.new("ShaderNodeSeparateXYZ")
    ramp = nt.nodes.new("ShaderNodeMapRange")
    ramp.inputs["From Min"].default_value = 0.3
    ramp.inputs["From Max"].default_value = 0.7
    glow = nt.nodes.new("ShaderNodeEmission")
    out = nt.nodes.new("ShaderNodeOutputMaterial")
    nt.links.new(geo.outputs["Normal"], sep.inputs["Vector"])
    nt.links.new(sep.outputs["Z"], ramp.inputs["Value"])
    nt.links.new(ramp.outputs["Result"], glow.inputs["Color"])
    nt.links.new(glow.outputs["Emission"], out.inputs["Surface"])
    return m


def up_pass(out, name, model):
    """Renders the model again as how much each pixel faces up."""
    scene = bpy.context.scene
    scene.cycles.samples = 12
    scene.world.node_tree.nodes["Background"].inputs[1].default_value = 0.0
    for o in model.objects:
        o.visible_camera = not o.get("unseen", False)
        o.visible_shadow = False
    bpy.context.view_layer.material_override = up_material()
    rig.render(str(out / name.replace(".png", "_up.png")))


def shot(out, name, build, samples=48, shadow=True, placed=True, heading=0, rise=1.0):
    if ONLY and not name.startswith(ONLY):
        return
    if LIGHTS:
        lights.shot(out, name, build, placed, heading, rise)
        return
    shadow_name = name.replace(".png", "_shadow.png")
    up_name = name.replace(".png", "_up.png")
    if (out / name).exists() and (not shadow or (out / shadow_name).exists()) and (out / up_name).exists():
        return
    if (out / name).exists() and (not shadow or (out / shadow_name).exists()):
        # Only the up pass is missing.
        rig.clear()
        parts._materials.clear()
        rig.setup(samples=samples)
        catcher = shadow_catcher()
        catcher.hide_render = True
        model = parts.Model(name)
        build(model)
        if placed:
            model.place(heading).scale.z = rise
        up_pass(out, name, model)
        return
    rig.clear()
    parts._materials.clear()
    rig.setup(samples=samples)
    catcher = shadow_catcher()
    model = parts.Model(name)
    build(model)
    if placed:
        model.place(heading).scale.z = rise
    if not shadow:
        catcher.hide_render = True
        rig.render(str(out / name))
        up_pass(out, name, model)
        return
    # The thing alone: nothing to catch its shadow.
    catcher.hide_render = True
    rig.render(str(out / name))
    # Its shadow alone: the thing hidden from the camera but still casting.
    catcher.hide_render = False
    for o in model.objects:
        o.visible_camera = False
    rig.render(str(out / shadow_name))
    catcher.hide_render = True
    up_pass(out, name, model)


def main():
    global ONLY, LIGHTS
    args = sys.argv[sys.argv.index("--") + 1:]
    LIGHTS = "--lights" in args
    args = [a for a in args if a != "--lights"]
    out = Path(args[0])
    ONLY = args[1] if len(args) > 1 else None
    out.mkdir(parents=True, exist_ok=True)
    for kind in TREES:
        for look in range(len(scenery.TREE_SIZES)):
            shot(out, f"tree_{kind}_{look}.png", lambda m, kind=kind, look=look: scenery.tree(m, kind, look))
    for kind in LEAFY:
        for season in ("autumn", "bare"):
            for look in range(len(scenery.TREE_SIZES)):
                shot(out, f"tree_{kind}_{look}_{season}.png", lambda m, kind=kind, look=look, season=season: scenery.tree(m, kind, look, season))
    for a in (0, 1):
        for era in range(scenery.CANOPY_ERAS):
            shot(out, f"station_{era}_{a}.png", lambda m, a=a, era=era: scenery.station(m, a == 0, era=era), rise=BUILDING_RISE)
        shot(out, f"station_bare_{a}.png", lambda m, a=a: scenery.station(m, a == 0, canopy=False), rise=BUILDING_RISE)
    for edge in EDGES:
        for era in range(scenery.DEPOT_ERAS):
            shot(out, f"depot_{era}_{edge}.png", lambda m, era=era: scenery.depot(m, era), heading=houses.FACING[edge], rise=BUILDING_RISE)
        shot(out, f"garage_{edge}.png", scenery.garage, heading=houses.FACING[edge], rise=BUILDING_RISE)
    for a in (0, 1):
        shot(out, f"road_stop_{a}.png", lambda m, a=a: scenery.road_stop(m, a == 0), rise=BUILDING_RISE)
    shot(out, "salt_dome.png", roadcars.salt_dome, rise=BUILDING_RISE)
    for edge in EDGES:
        shot(out, f"dock_{edge}.png", waterside.dock, heading=waterside.WATER_HEADING[edge], rise=BUILDING_RISE)
        shot(out, f"shipyard_{edge}.png", waterside.shipyard, heading=waterside.WATER_HEADING[edge], rise=BUILDING_RISE)
        for era in range(waterside.LOCK_ERAS):
            for place in range(waterside.LOCK_PLACES):
                v = era * waterside.LOCK_PLACES + place
                shot(out, f"lock_{v}_{edge}.png", lambda m, era=era, place=place: waterside.lock(m, era, place), heading=houses.FACING[edge])
        shot(out, f"seaplane_{edge}.png", waterside.seaplane_dock, heading=waterside.WATER_HEADING[edge], rise=PLANE_RISE)
        for era in range(waterside.HANGAR_ERAS):
            shot(out, f"hangar_small_{era}_{edge}.png", lambda m, era=era: waterside.hangar(m, False, era), heading=houses.FACING[edge], rise=BUILDING_RISE)
            shot(out, f"hangar_{era}_{edge}.png", lambda m, era=era: waterside.hangar(m, True, era), heading=houses.FACING[edge], rise=BUILDING_RISE)
        for size in ("small", "mid", "big"):
            for era in range(waterside.TERMINAL_ERAS):
                shot(out, f"terminal_{size}_{era}_{edge}.png", lambda m, size=size, era=era: waterside.terminal(m, size, era),
                     heading=houses.FACING[edge], rise=BUILDING_RISE)
            if size != "small":
                # The 1940s one again with the control cab on its roof, for one tile of the row.
                shot(out, f"terminal_{size}_{waterside.TERMINAL_ERAS}_{edge}.png", lambda m, size=size: waterside.terminal(m, size, 0, cab=True),
                     heading=houses.FACING[edge], rise=BUILDING_RISE)
    for era in range(waterside.TOWER_ERAS):
        shot(out, f"tower_{era}.png", lambda m, era=era: waterside.tower(m, era), rise=BUILDING_RISE)
    shot(out, "strip_hut.png", waterside.strip_hut, rise=PLANE_RISE)
    shot(out, "pad_shed.png", autonomy.pad_shed, rise=PAD_RISE)
    for kind in houses.BUILDERS:
        for edge in EDGES:
            shot(out, f"house_{kind}_{edge}.png", lambda m, kind=kind: houses.house(m, kind), heading=houses.FACING[edge], rise=BUILDING_RISE)
    for era in range(5):
        for edge in EDGES:
            shot(out, f"station_house_{era}_{edge}.png", lambda m, era=era: scenery.station_house(m, era), heading=houses.FACING[edge], rise=BUILDING_RISE)
    for key in industries.PARTS:
        for edge in EDGES:
            shot(out, f"part_{key}_{edge}.png", lambda m, key=key: industries.part(m, key), heading=houses.FACING[edge], rise=BUILDING_RISE)
    # Bridges a tile and a step at a time, and tunnel mouths, drawn over trains so have no shadows of their own.
    for style in spans.STYLES:
        for a in (0, 1):
            shot(out, f"span_deck_{style}_{a}.png", lambda m, style=style, a=a: spans.deck(m, style, a == 0), shadow=False)
            if style != "concrete":
                shot(out, f"span_pier_{style}_{a}.png", lambda m, style=style, a=a: spans.pier(m, style, a == 0), shadow=False)
            shot(out, f"span_pier_top_{style}_{a}.png", lambda m, style=style, a=a: spans.pier(m, style, a == 0, top=True), shadow=False)
    # Concrete piers a step at each level below the cap, tapering, and the same on their footing.
    for d in range(1, spans.TAPER_STEPS + 2):
        for a in (0, 1):
            shot(out, f"span_pier_taper_{d}_{a}.png", lambda m, a=a, d=d: spans.pier(m, "concrete", a == 0, level=d), shadow=False)
            shot(out, f"span_pier_foot_taper_{d}_{a}.png", lambda m, a=a, d=d: spans.pier(m, "concrete", a == 0, foot=True, level=d), shadow=False)
    for kind in spans.TRUSS_KINDS[1:]:
        for a in (0, 1):
            shot(out, f"span_truss_{kind}_{a}.png", lambda m, kind=kind, a=a: spans.deck(m, "truss", a == 0, kind), shadow=False)
    for style in spans.STYLES:
        for edge in EDGES:
            shot(out, f"span_ramp_{style}_{edge}.png", lambda m, style=style, edge=edge: spans.ramp(m, style, edge), shadow=False)
    # Road ones: decks and ramps, the level road into a tunnel mouth, and tram rails and one-way arrows over them.
    for a in (0, 1):
        for style, look in spans.ROAD_LOOKS:
            for kind in spans.TRUSS_KINDS if style == "truss" else ["mid"]:
                shot(out, f"span_road_{style}_{look}_{kind}_{a}.png", lambda m, style=style, look=look, kind=kind, a=a: spans.road_deck(m, style, a == 0, look, kind), shadow=False)
        shot(out, f"span_road_rails_{a}.png", lambda m, a=a: spans.road_rails(m, a == 0), shadow=False)
    for edge in EDGES:
        for look in ("gravel", "paved"):
            shot(out, f"span_road_mouth_{look}_{edge}.png", lambda m, look=look, edge=edge: spans.road_floor(m, edge, look), shadow=False)
        shot(out, f"span_road_mouth_rails_{edge}.png", lambda m, edge=edge: spans.road_floor_rails(m, edge), shadow=False)
        for style, look in spans.ROAD_LOOKS:
            shot(out, f"span_road_ramp_{style}_{look}_{edge}.png", lambda m, style=style, look=look, edge=edge: spans.ramp(m, style, edge, look), shadow=False)
        d = 1 if edge in ("XP", "YP") else -1
        shot(out, f"span_road_ramp_rails_{edge}.png", lambda m, edge=edge, d=d: spans.road_rails(m, edge in ("XM", "XP"), d), shadow=False)
        for r, name in ((0, "flat"), (1, "up"), (-1, "down")):
            shot(out, f"span_road_arrow_{name}_{edge}.png", lambda m, edge=edge, r=r: spans.road_arrow(m, edge, r), shadow=False)
    for edge in EDGES:
        shot(out, f"span_portal_{edge}.png", lambda m, edge=edge: spans.portal(m, edge), shadow=False, rise=PORTAL_RISE)
    for a in (0, 1):
        shot(out, f"span_shed_{a}.png", lambda m, a=a: spans.shed(m, a == 0), shadow=False)
        shot(out, f"span_shed_concrete_{a}.png", lambda m, a=a: spans.shed(m, a == 0, "concrete"), shadow=False)
    for red in (0, 1):
        shot(out, f"signal_{red}.png", lambda m, red=red: scenery.signal(m, red == 1), shadow=False, rise=SIGNAL_RISE)
        shot(out, f"signal_light_{red}.png", lambda m, red=red: scenery.colour_light(m, red == 1), shadow=False, rise=SIGNAL_RISE)
    for kind in DECOR:
        for look in range(3):
            shot(out, f"decor_{kind}_{look}.png", lambda m, kind=kind, look=look: scenery.decor(m, kind, look))
    # Track is built in the tile's own terms, already in place, and lies on the ground so needs no shadow apart.
    for p, piece in enumerate(PIECES):
        for shape in TRACK_SHAPES.get(piece, [0]):
            shot(out, f"track_{piece}_{shape}.png", lambda m, piece=piece, shape=shape: scenery.track(m, piece, shape, "bed"), shadow=False, placed=False)
            shot(out, f"rails_{piece}_{shape}.png", lambda m, piece=piece, shape=shape: scenery.track(m, piece, shape, "rails"), shadow=False, placed=False)
    # The rails of two or more pieces on one tile, which is always level, with gaps where they cross.
    for mask in range(1, 64):
        if bin(mask).count("1") >= 2:
            shot(out, f"railset_{mask}.png", lambda m, mask=mask: scenery.rail_set(m, mask), shadow=False, placed=False)
    # Curved track on level tiles, a layer of one piece at a time, by curve_art's keys.
    for layer, found in curve_art.read_keys().items():
        for key, where in sorted(found.items()):
            shot(out, f"curve_{layer}_{key}.png", lambda m, layer=layer, key=key, where=where: curve(m, layer, key, where),
                 shadow=False, placed=False)
    guideway(out)
    tube(out)


def tube(out):
    """The hyperloop tube's pieces, portal platforms, pod hall, bridges and bore heads."""
    for piece in PIECES:
        for shape in TRACK_SHAPES.get(piece, [0]):
            shot(out, f"tube_{piece}_{shape}.png", lambda m, piece=piece, shape=shape: hyperloop.tube(m, piece, shape), shadow=False, placed=False)
    for mask in range(1, 64):
        if bin(mask).count("1") >= 2:
            shot(out, f"tube_set_{mask}.png", lambda m, mask=mask: hyperloop.tube_set(m, mask), shadow=False, placed=False)
    for key, where in sorted(curve_art.read_keys()["bed"].items()):
        shot(out, f"tube_curve_{key}.png", lambda m, key=key, where=where: hyperloop.curve_tube(m, curve_art.what("bed", key, where)),
             shadow=False, placed=False)
    for edge in EDGES:
        shot(out, f"tube_end_{edge}.png", lambda m, edge=edge: hyperloop.tube_end(m, edge), shadow=False, placed=False)
    for a in (0, 1):
        shot(out, f"tube_station_{a}.png", lambda m, a=a: hyperloop.station(m, a == 0), rise=BUILDING_RISE)
        shot(out, f"tube_station_bare_{a}.png", lambda m, a=a: hyperloop.station(m, a == 0, canopy=False), rise=BUILDING_RISE)
        shot(out, f"tube_deck_{a}.png", lambda m, a=a: hyperloop.deck(m, a == 0), shadow=False)
    for edge in EDGES:
        shot(out, f"tube_depot_{edge}.png", hyperloop.depot, heading=houses.FACING[edge], rise=BUILDING_RISE)
        shot(out, f"tube_ramp_{edge}.png", lambda m, edge=edge: hyperloop.ramp(m, edge), shadow=False)
        shot(out, f"tube_portal_{edge}.png", lambda m, edge=edge: hyperloop.portal(m, edge), shadow=False)


def guideway(out):
    """The maglev guideway's pieces, platforms, hall, bridges and tunnel mouths."""
    for piece in PIECES:
        for shape in TRACK_SHAPES.get(piece, [0]):
            shot(out, f"guide_{piece}_{shape}.png", lambda m, piece=piece, shape=shape: maglev.guide(m, piece, shape), shadow=False, placed=False)
    for mask in range(1, 64):
        if bin(mask).count("1") >= 2:
            shot(out, f"guide_set_{mask}.png", lambda m, mask=mask: maglev.guide_set(m, mask), shadow=False, placed=False)
    for key, where in sorted(curve_art.read_keys()["bed"].items()):
        shot(out, f"guide_curve_{key}.png", lambda m, key=key, where=where: maglev.curve_guide(m, curve_art.what("bed", key, where)),
             shadow=False, placed=False)
    for edge in EDGES:
        shot(out, f"guide_end_{edge}.png", lambda m, edge=edge: maglev.guide_end(m, edge), shadow=False, placed=False)
    for a in (0, 1):
        shot(out, f"guide_station_{a}.png", lambda m, a=a: maglev.station(m, a == 0), rise=BUILDING_RISE)
        shot(out, f"guide_station_bare_{a}.png", lambda m, a=a: maglev.station(m, a == 0, canopy=False), rise=BUILDING_RISE)
        shot(out, f"guide_deck_{a}.png", lambda m, a=a: maglev.deck(m, a == 0), shadow=False)
    for edge in EDGES:
        shot(out, f"guide_depot_{edge}.png", maglev.depot, heading=houses.FACING[edge], rise=BUILDING_RISE)
        shot(out, f"guide_ramp_{edge}.png", lambda m, edge=edge: maglev.ramp(m, edge), shadow=False)
        shot(out, f"guide_portal_{edge}.png", lambda m, edge=edge: maglev.portal(m, edge), shadow=False, rise=PORTAL_RISE)


def curve(m, layer, key, where):
    """One layer of a curved piece as curve_art finds it: bed, ties with any long ties, running rails, or the gear
    at one switch end."""
    got = curve_art.what(layer, key, where)
    if layer in ("bed", "running"):
        curves.track(m, got, layer)
    elif layer == "ties":
        curves.track(m, got[0], "sleepers", got[1])
    else:
        curves.track(m, got[0], "gear", got[1], got[2])


main()
