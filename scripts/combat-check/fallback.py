"""Exercise native deactivation in fresh JVMs using only a local test installation."""
import argparse
import os
from pathlib import Path
import subprocess
from tempfile import TemporaryDirectory

HERE = Path(__file__).resolve().parent


def check(server, jar, library, previous):
    classes = [jar]
    for directory in ("libraries", "versions", ".fabric/processedMods", "mods"):
        if not (server / directory).is_dir():
            raise ValueError(f"Missing Fabric test directory {directory}")
        classes.extend(file for file in sorted((server / directory).rglob("*.jar"))
                       if not file.name.startswith("semion-td-") and file.name != "netqa.jar")
    for file in (jar, library, previous):
        if not file.is_file():
            raise FileNotFoundError(file)
    with TemporaryDirectory() as work:
        cp = os.pathsep.join([work, *map(str, classes)])
        subprocess.run(["javac", "--release", "25", "-proc:none", "-cp", cp, "-d", work,
                        HERE / "CombatFallback.java"], cwd=work, check=True)
        for case, lib in (("missing", Path(work) / "missing"), ("incompatible", previous), ("divergent", library)):
            for required in ("false", "true"):
                command = ["java", "--enable-native-access=ALL-UNNAMED", "-Dsemion.combat.mode=native",
                           f"-Dsemion.combat.library={lib}", f"-Dsemion.combat.required={required}", "-cp", cp,
                           "kim.biryeong.semiontd.combat.CombatFallback", case]
                result = subprocess.run(command, cwd=work, capture_output=True, text=True, timeout=30)
                label = f"OK {case} required={required}"
                if result.returncode or label not in result.stdout.splitlines():
                    raise RuntimeError(result.stdout + result.stderr)
                print(label)


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    for option in ("server", "jar", "library", "previous"):
        parser.add_argument("--" + option, type=Path, required=True)
    check(**{k: v.resolve() for k, v in vars(parser.parse_args()).items()})
