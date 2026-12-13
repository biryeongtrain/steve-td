"""Copy a balance repository to a new directory, archiving retired settings."""
import argparse
import json
from pathlib import Path
import shutil

parser = argparse.ArgumentParser(description=__doc__)
parser.add_argument("source", type=Path)
parser.add_argument("destination", type=Path)
args = parser.parse_args()
name = "tower_balance.json"
config = json.loads((args.source / name).read_text(encoding="utf-8"))
abilities = config["abilities"]
retired = {}
for owner, key in [("warlock_global", "awakeningAbsorptions"),
                   ("warlock_global", "damageSoftCap"),
                   ("base_warlock_tower", "fatalHeal")]:
    if key in abilities.get(owner, {}):
        retired.setdefault(owner, {})[key] = abilities[owner].pop(key)

args.destination.mkdir(parents=True, exist_ok=False)
for path in args.source.glob("*.json"):
    if path.name != name:
        shutil.copyfile(path, args.destination / path.name)
(args.destination / name).write_text(json.dumps(config, ensure_ascii=False, indent=2, allow_nan=False) + "\n", encoding="utf-8")
if retired:
    archive = args.destination / "archive"
    archive.mkdir()
    shutil.copyfile(args.source / name, archive / name)
    print("Archived in", archive, retired)
