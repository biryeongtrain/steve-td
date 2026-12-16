"""Create a local combat distribution from a built 26.3 JAR, native binaries and exported balance data."""
import argparse
import hashlib
import json
from pathlib import Path
import subprocess
from tempfile import TemporaryDirectory
from zipfile import ZIP_DEFLATED, ZipFile, ZipInfo

HERE = Path(__file__).resolve().parent
JAR = "semion-td-1.0-SNAPSHOT+26.3.jar"
CATALOG = ("current.json", "waves.json", "income.json", "villager-adv.json")


def package(args):
    windows = args.platform == "Windows-x64"
    library, binary, ext = (("semion_combat.dll", "semion-simulator.exe", "cmd") if windows
                            else ("libsemion_combat.dylib", "semion-simulator", "sh"))
    files = {
        "combat/" + library: (args.native / library).read_bytes(),
        "config/semion-td/combat_engine.json": b'{\n  "mode": "native"\n}\n',
        binary: (args.native / binary).read_bytes(),
    }
    jar = args.jar.resolve()
    with ZipFile(jar) as mod:
        if mod.testzip() or "kim/biryeong/semiontd/combat/CombatLibrary.class" not in mod.namelist():
            raise ValueError("Expected Semion TD combat JAR")
    files["mods/" + JAR] = jar.read_bytes()
    for name in CATALOG:
        data = (args.catalog / name).read_bytes()
        json.loads(data)
        files["catalog/" + name] = data
    for stem in ("check-combat", "simulate"):
        name = stem + "." + ext
        files[name] = (HERE / name).read_bytes()
    files["README.ko.txt"] = (HERE / ("README.ko.txt" if windows else "README.mac.ko.txt")).read_bytes()
    with TemporaryDirectory() as tmp:
        classes = Path(tmp) / "classes"
        classes.mkdir()
        subprocess.run(["javac", "--release", "25", "-proc:none", "-cp", jar,
                        "-d", classes, HERE / "CombatSmoke.java"], check=True)
        check = Path(tmp) / "combat-check.jar"
        subprocess.run(["jar", "--create", "--date=2026-01-01T00:00:00Z", "--file", check,
                        "-C", classes, "."], check=True)
        files["checks/combat-check.jar"] = check.read_bytes()
    hashes = "".join(f"{hashlib.sha256(content).hexdigest()}  {name}\n" for name, content in sorted(files.items()))
    files["SHA256SUMS"] = hashes.encode()
    args.output.parent.mkdir(parents=True, exist_ok=True)
    with TemporaryDirectory(dir=args.output.parent) as temp:
        archive = Path(temp) / args.output.name
        with ZipFile(archive, "w", compression=ZIP_DEFLATED) as z:
            for name, content in sorted(files.items()):
                item = ZipInfo(args.output.stem + "/" + name, date_time=(2026, 1, 1, 0, 0, 0))
                item.create_system = 3
                item.external_attr = (0o100755 if name.endswith(".sh") or name == binary else 0o100644) << 16
                z.writestr(item, content, compress_type=ZIP_DEFLATED)
        with ZipFile(archive) as z:
            if z.testzip():
                raise ValueError("Broken archive")
        archive.replace(args.output)
    print(hashlib.sha256(args.output.read_bytes()).hexdigest(), args.output.name)


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--platform", choices=("Windows-x64", "macOS-arm64"), required=True)
    for flag in ("jar", "native", "catalog", "output"):
        parser.add_argument("--" + flag, type=Path, required=True)
    package(parser.parse_args())
