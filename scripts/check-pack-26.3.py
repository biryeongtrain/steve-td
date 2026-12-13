"""Validate the generated Polymer pack without extracting or publishing assets."""
import json
from pathlib import Path
import sys
from zipfile import ZipFile

pack = Path(sys.argv[1]) if len(sys.argv) > 1 else Path("build/run/gameTest/polymer/resource_pack.zip")
variants = ("dandelion sunflower orange_tulip cornflower blue_orchid azure_bluet "
            "lily_of_the_valley white_tulip oxeye_daisy allium lilac peony").split()
colors = ("white orange magenta light_blue yellow lime pink gray light_gray cyan "
          "purple blue brown green red black").split()
with ZipFile(pack) as archive:
    def check(path):
        if not archive.getinfo("assets/" + path).file_size:
            raise ValueError("Empty asset " + path)

    for name in ("penguin_egg_template", "template_crab_egg", "template_two_crab_eggs", "template_three_crab_eggs"):
        model = json.loads(archive.read(f"assets/friendsandfoes/models/block/{name}.json"))
        namespace, sprite = model["textures"]["all"]["sprite"].split(":")
        check(f"{namespace}/textures/{sprite}.png")
    if "assets/polyfactory/models/block/gated_cable.json" in archive.namelist():
        for atlas, expected in (("items", 1), ("blocks", 0)):
            sources = json.loads(archive.read(f"assets/minecraft/atlases/{atlas}.json"))["sources"]
            count = sum(source.get("source") == "sgui/elements" for source in sources)
            if count != expected:
                raise ValueError(f"SGUI atlas {atlas} has {count} entries")
        if any(" (kopia)" in path for path in archive.namelist()):
            raise ValueError("Invalid duplicate PolyFactory asset")
        for name in ("gated_cable", "gated_cable_on", "sawmill_saw", "sawmill_saw_active"):
            textures = json.loads(archive.read(f"assets/polyfactory/models/block/{name}.json"))["textures"]
            sprite = textures["particle"]
            if sprite.startswith("#"):
                sprite = textures[sprite[1:]]
            namespace, sprite = sprite.split(":")
            check(f"{namespace}/textures/{sprite}.png")
        canister = json.loads(archive.read("assets/polyfactory/models/block/fluid/canister_model.json"))
        if canister.get("parent") == "polyfactory:item/canister":
            check("polyfactory/models/item/canister.json")
    if "assets/dynamo/models/item/wheels.json" in archive.namelist():
        wheel = json.loads(archive.read("assets/dynamo/models/item/wheels.json"))
        if "particle" not in wheel["textures"]:
            raise ValueError("Dynamo wheel particle missing")
    for name in variants:
        check(f"friendsandfoes/textures/entity/moobloom/moobloom_{name}.png")
        check(f"friendsandfoes/items/-/entity/moobloom/moobloom_{name}/part_0.json")
    for family in ("frog", "mushroom", "octopus"):
        check(f"nightlights/models/block/night_light_{family}.json")
        for color in colors:
            check(f"nightlights/items/{family}_{color}.json")
            check(f"nightlights/models/item/{family}_{color}.json")
            check(f"nightlights/textures/block/{family}_{color}.png")
    check("bil/textures/item/prop/blackjack_table/blackjack_table.png.mcmeta")
    for path in archive.namelist():
        if path.endswith(".png.mcmeta"):
            animation = json.loads(archive.read(path)).get("animation", {})
            if animation.get("frametime", 1) < 1:
                raise ValueError("Invalid frame time in " + path)
    skies = [p for p in archive.namelist() if p.startswith("assets/semion-td/items/skybox/") and p.endswith(".json")]
    if skies:
        cube = json.loads(archive.read("assets/semion-td/models/item/skybox_base.json"))
        faces = cube["elements"][0]["faces"]
        if len(faces) != 6 or any(f.get("tintindex") != 0 for f in faces.values()):
            raise ValueError("Incomplete skybox face markers")
        vertex = archive.read("assets/minecraft/shaders/core/item.vsh").decode()
        if "mat3(ModelViewMat) * semionSkyCorner" not in vertex:
            raise ValueError("Skybox is not camera centered")
        for path in skies:
            tint = json.loads(archive.read(path))["model"]["tints"][0]
            r, g, b = tint["value"].to_bytes(3, "big")
            if tint["type"] != "minecraft:constant" or f"vec3({r}, {g}, {b})" not in vertex:
                raise ValueError("Skybox tint mismatch in " + path)
        for ext in ("vsh", "fsh"):
            if b"semionOriginalColor" not in archive.read(f"assets/minecraft/shaders/core/item.{ext}"):
                raise ValueError("Missing skybox shader patch " + ext)
print("OK", pack, "4 egg templates, 12 mooblooms, 48 cosmetics, texture timings")
