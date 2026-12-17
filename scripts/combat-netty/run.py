"""Compile the QA-only mod and run synthetic viewers against an isolated 26.3 server."""
import argparse
import hashlib
import json
import os
from pathlib import Path
import re
import shutil
import socket
import subprocess
import time
import uuid
from zipfile import ZipFile

HERE = Path(__file__).resolve().parent
MODES = ("java", "shadow", "native", "direct")
REQUIRED = ("fabric-api-", "friends-and-foes-fabric-", "friends-and-foes-flowery-",
            "friends-and-foes-polymer-", "polymer-bundled-", "resourcefullib-fabric-")


def single(files):
    files = list(files)
    if len(files) != 1:
        raise ValueError(f"Expected one matching file, found {files}")
    return files[0]


def cp(paths):
    return os.pathsep.join(str(p.resolve()) for p in paths)


def sha(path):
    return hashlib.sha256(path.read_bytes()).hexdigest()


def compile_fixture(seed, artifacts, out, match=None, legacy=False):
    base = Path.home() / ".gradle/caches/fabric-loom/26.3"
    product = single(artifacts.glob("semion-td-*.jar"))
    library = None if legacy else single(artifacts.glob("*semion_combat.*"))
    if legacy:
        with ZipFile(product) as archive:
            if "kim/biryeong/semiontd/combat/CombatRuntime.class" in archive.namelist():
                raise ValueError("Legacy comparison requires a pre-engine Java mod")
    deps = [single((seed / "mods").glob(name + "*.jar")) for name in REQUIRED]
    libs = sorted((seed / "libraries").rglob("*.jar"))
    client = out / "client"
    mod = out / "mod"
    client.mkdir()
    mod.mkdir()
    # Resolve only the compile-time dependencies packed inside the distributions.
    nested = []
    modules = [(deps[0], "fabric-lifecycle-events-v1"), (deps[0], "fabric-api-base"), (product, "map-templates")]
    modules.extend([(product, "blockbench-import-library"), (deps[4], "polymer-core")])
    for file, pattern in modules:
        with ZipFile(file) as archive:
            name = single(key for key in archive.namelist() if key.endswith(".jar")
                          and Path(key).name.startswith(pattern + "-"))
            target = out / Path(name).name
            target.write_bytes(archive.read(name))
            nested.append(target)
    server_cp = cp([base / "minecraft-common.jar", product, *deps, *nested, *libs])
    entry = "CatalogBattle" if match == "catalog" else "MatchBattle" if match else "NetworkBattle"
    sources = [HERE / (entry + ".java"), HERE / "SeedMixin.java", HERE / ("BossSeedMixin.java" if match else "NetMeter.java")]
    if match:
        sources.extend([HERE / "Invasion.java", HERE / "TowerClock.java"])
    if match:
        sources.append(HERE / "MetricsMixin.java")
    if match == "catalog":
        sources.extend([HERE / "MatchBattle.java", HERE / "LogicalSeedMixin.java", HERE / "QueenSeedMixin.java"])
    if match in ("invasion", "catalog"):
        sources.append(HERE / "ArcherSeedMixin.java")
    subprocess.run(["javac", "-proc:none", "-cp", server_cp, "-d", mod, *sources], check=True)
    metadata = json.loads((HERE / "fabric.mod.json").read_text())
    metadata["entrypoints"]["main"] = ["local.combat." + entry]
    mixins = json.loads((HERE / "seed.mixins.json").read_text())
    if match:
        mixins["mixins"].append("BossSeedMixin")
    if match in ("invasion", "catalog"):
        mixins["mixins"].append("ArcherSeedMixin")
    if match:
        mixins["mixins"].append("MetricsMixin")
    if match == "catalog":
        mixins["mixins"].extend(["LogicalSeedMixin", "TowerSeedMixin", "QueenSeedMixin"])
    (mod / "fabric.mod.json").write_text(json.dumps(metadata))
    (mod / "seed.mixins.json").write_text(json.dumps(mixins))
    fixture = out / "netqa.jar"
    subprocess.run(["jar", "cf", fixture, "-C", mod, "."], check=True)
    if not match or match == "invasion":
        subprocess.run(["javac", "-proc:none", "-cp", cp([base / "minecraft-client.jar", *libs]),
                        "-d", client, HERE / "Peer.java"], check=True)
    return (product, library, deps, fixture, cp([client, base / "minecraft-client.jar", *libs]))


def prepare(seed, root, port, modules):
    if "eula=true" not in (seed / "eula.txt").read_text().splitlines():
        raise ValueError("Requires an existing local test installation with a valid eula.txt")
    (root / "mods").mkdir(parents=True)
    for f in ("server.jar", "fabric.jar", "eula.txt"):
        shutil.copyfile(seed / f, root / f)
    for folder in ("versions", "libraries", ".fabric/server"):
        shutil.copytree(seed / folder, root / folder)
    for jar in modules:
        shutil.copyfile(jar, root / "mods" / jar.name)
    accounts = []
    for i in range(1, 9):
        name = f"NetQA{i}"
        digest = hashlib.md5(("OfflinePlayer:" + name).encode(), usedforsecurity=False).digest()
        accounts.append({"name": name, "uuid": str(uuid.UUID(bytes=digest, version=3))})
    (root / "whitelist.json").write_text(json.dumps(accounts))
    cache = seed / "polymer/cached_client_jars"
    if cache.is_dir():
        shutil.copytree(cache, root / "polymer/cached_client_jars")
    (root / "config/polymer").mkdir(parents=True)
    (root / "config/polymer/auto-host.json").write_text(json.dumps({"enabled": True, "setup_early": False}))
    (root / "server.properties").write_text(
        f"server-ip=127.0.0.1\nserver-port={port}\nlevel-name=netqa\nlevel-seed=263\n"
        'level-type=minecraft:flat\ngenerator-settings={"layers":[{"block":"minecraft:bedrock","height":1},'
        '{"block":"minecraft:grass_block","height":3}],"biome":"minecraft:plains"}\n'
        "white-list=true\nonline-mode=false\nenforce-secure-profile=false\nallow-flight=true\nspawn-protection=0\n"
        "enable-rcon=false\nenable-query=false\nmax-players=8\nview-distance=5\nsimulation-distance=4\n"
        "network-compression-threshold=256\npause-when-empty-seconds=-1\nmax-tick-time=60000\n"
        "difficulty=normal\ngenerate-structures=false\nsync-chunk-writes=false\n")


def wait_for(root, processes, condition, expected, timeout):
    deadline = time.monotonic() + timeout
    while time.monotonic() < deadline:
        for name, process in processes.items():
            if process.poll() is not None:
                raise RuntimeError(f"{name} exited with {process.returncode} before {expected}")
        log = (root / "server.log").read_text(errors="replace")
        if "NETQA_FAILURE" in log or "Combat divergence" in log:
            raise RuntimeError(f"Server rejected {expected}, inspect {root / 'server.log'}")
        if condition(log):
            return
        time.sleep(0.4)
    raise TimeoutError(f"Timed out waiting for {expected} in {root}")


def send(process, command):
    process.stdin.write((command + "\n").encode())
    process.stdin.flush()


def stop(process):
    if process.poll() is None:
        try:
            send(process, "stop")
            process.wait(timeout=60)
        except (BrokenPipeError, subprocess.TimeoutExpired):
            process.terminate()
            try:
                process.wait(timeout=10)
            except subprocess.TimeoutExpired:
                process.kill()
                process.wait()
    process.stdin.close()


def start_peers(root, processes, client_cp, port, env):
    client_log = root / "client.log"
    with client_log.open("wb") as stream:
        processes["client"] = subprocess.Popen(["java", "-Xmx1200m", f"-Dsemion.qa.port={port}",
                "-cp", client_cp, "Peer"], cwd=root, stdin=subprocess.PIPE, stdout=stream, stderr=subprocess.STDOUT, env=env)
    return client_log


def connect(root, processes, client_log, count):
    send(processes["client"], str(count))
    wait_for(root, processes, lambda _: f"NETQA_CONNECTED {count}" in client_log.read_text(errors="replace"),
             f"{count} connections", 90)


def observe(root, processes, client_cp, port, env, mode, counts, ticks):
    client_log = start_peers(root, processes, client_cp, port, env)
    for count in counts:
        connect(root, processes, client_log, count)
        (root / "request.tmp").write_text(str(count))
        (root / "request.tmp").replace(root / "netqa.request")
        report = root / f"netqa-{count}.json"
        wait_for(root, processes, lambda _: report.exists(), f"{count}-client combat", 75 + ticks / 10)
        stage = json.loads(report.read_text())
        print(mode, count, stage["spawned"], round(stage["damage"], 2), len(stage["wire"]), flush=True)


def run(seed, out, mode, counts, ticks, build, seeded, match=None, from_config=False, profile=False):
    product, library, deps, fixture, client_cp = build
    with socket.socket() as sock:
        sock.bind(("127.0.0.1", 0))
        port = sock.getsockname()[1]
    root = out / mode
    prepare(seed, root, port, [product, *deps, fixture])
    if (out / "lineups.json").exists():
        shutil.copyfile(out / "lineups.json", root / "lineups.json")
    if (out / "balance").exists():
        shutil.copytree(out / "balance", root / "config" / "semion-td")
    env = {key: os.environ[key] for key in ("PATH", "JAVA_HOME", "HOME", "TMPDIR", "LANG", "SystemRoot")
           if key in os.environ}
    env["SEMION_BALANCE_GITHUB_NOTIFICATIONS"] = "false"
    flags = ["-Dsemion.qa.local=true", f"-Dsemion.qa.ticks={ticks}", f"-Dsemion.qa.seeded={str(seeded).lower()}"]
    if profile:
        flags.extend(["-XX:FlightRecorderOptions=stackdepth=128",
                      "-XX:StartFlightRecording=filename=server.jfr,settings=profile,dumponexit=true,"
                      "jdk.ExecutionSample#period=2ms,jdk.NativeMethodSample#period=5ms"])
    engine = "native" if mode == "direct" else mode
    if from_config:
        # The Java control omits both files to exercise first-run default generation.
        if mode != "java":
            config = root / "config/semion-td/combat_engine.json"
            config.parent.mkdir(parents=True, exist_ok=True)
            config.write_text(json.dumps({"mode": engine}), encoding="utf-8")
            (root / "combat").mkdir()
            shutil.copyfile(library, root / "combat" / library.name)
        if mode == "native":
            # The direct case uses the exact production command. This extra case checks every decision.
            flags.append("-Dsemion.combat.verifyDirect=true")
    else:
        flags.extend(["--enable-native-access=ALL-UNNAMED", "-Dsemion.combat.mode=" + engine])
        if library:
            flags.extend([f"-Dsemion.combat.library={library}", "-Dsemion.combat.required=true",
                          "-Dsemion.combat.verifyDirect=" + str(mode != "direct").lower()])
    if match:
        flags.append(f"-Dsemion.qa.match={match}")
    print(f"{mode} starting local fixture", flush=True)
    processes = {}
    try:
        with (root / "server.log").open("wb") as stream:
            processes["server"] = subprocess.Popen(["java", "-Xms1G", "-Xmx4G", *flags, "-jar", "fabric.jar", "nogui"],
                    cwd=root, stdin=subprocess.PIPE, stdout=stream, stderr=subprocess.STDOUT, env=env)
        wait_for(root, processes, lambda log: re.search(r"Done \(.*?\)!", log)
                 and "Resource pack created successfully" in log and (root / "polymer/resource_pack.zip").exists(), "ready server", 180)
        if match:
            if match == "invasion":
                connect(root, processes, start_peers(root, processes, client_cp, port, env), 2)
            (root / "match.request").touch()
            report = root / "match.json"
            wait_for(root, processes, lambda _: report.exists(), "natural end of match", 900)
            result = json.loads(report.read_text())
            if match == "catalog":
                print(mode, match, len(result["results"]), result["ticks"], flush=True)
            else:
                print(mode, result["scenario"], result["round"], result["ticks"], result["winners"], flush=True)
        else:
            observe(root, processes, client_cp, port, env, mode, counts, ticks)
    finally:
        for process in reversed(list(processes.values())):
            stop(process)
    if any(p.returncode != 0 for p in processes.values()):
        raise RuntimeError("Client or server did not shut down cleanly")
    (root / "complete").touch()


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--server", type=Path, required=True, help="Local test server used only for runtime jars and eula.txt")
    parser.add_argument("--artifacts", type=Path, required=True)
    parser.add_argument("--output", type=Path, required=True)
    parser.add_argument("--modes", nargs="+", choices=MODES, default=list(MODES))
    parser.add_argument("--counts", type=int, nargs="+", default=[1, 4, 8])
    parser.add_argument("--lineups", type=Path, help="Use explicit builder boards instead of the single-item catalog")
    parser.add_argument("--balance", type=Path, help="Apply the same three balance JSON files before test server startup")
    parser.add_argument("--legacy", action="store_true", help="Single Java reference from a pre-engine match JAR")
    parser.add_argument("--from-config", action="store_true", help="Start from combat_engine.json and combat/ without JVM mode, library or native-access arguments")
    parser.add_argument("--profile", action="store_true", help="Record server.jfr in each isolated server directory")
    parser.add_argument("--unseeded", action="store_true", help="Use the original entity UUID and random sources")
    parser.add_argument("--ticks", type=int, default=300)
    parser.add_argument("--match", choices=("standard", "milestones", "invasion", "catalog"),
                        help="Replay a game or exercise each registered tower, augment and trait on the server")
    args = parser.parse_args()
    if (sorted(set(args.counts)) != args.counts or min(args.counts) < 1 or max(args.counts) > 8
            or len(set(args.modes)) != len(args.modes) or not 60 <= args.ticks <= 1800):
        parser.error("Use increasing counts from 1 to 8, distinct modes, and 60..1800 ticks")
    if args.match and args.unseeded:
        parser.error("Full match replay requires stable entity IDs")
    if args.lineups:
        if args.match != "catalog":
            parser.error("--lineups requires --match catalog")
        from catalog_report import validate_lineups
        validate_lineups(json.loads(args.lineups.read_text()))
    if args.from_config and args.legacy:
        parser.error("--from-config requires the combat engine")
    if args.legacy and (not args.match or args.modes != ["java"]):
        parser.error("--legacy needs --match and --modes java")
    out, seed = args.output.resolve(), args.server.resolve()
    out.mkdir(parents=True, exist_ok=False)
    build = compile_fixture(seed, args.artifacts.resolve(), out, args.match, args.legacy)
    product, library, deps, fixture, _ = build
    inputs = [product, *deps, fixture, seed / "server.jar", seed / "fabric.jar"]
    if library:
        inputs.append(library)
        shutil.copyfile(library, out / library.name)
    for path in HERE.iterdir():
        if path.suffix in (".java", ".json", ".py"):
            (out / "source").mkdir(exist_ok=True)
            shutil.copyfile(path, out / "source" / path.name)
    build = product, (out / library.name if library else None), deps, fixture, build[-1]
    state = dict(seeded=not args.unseeded, ticks=args.ticks, counts=args.counts, modes=args.modes, sha256={p.name: sha(p) for p in inputs})
    if args.lineups:
        shutil.copyfile(args.lineups, out / "lineups.json")
        state["lineups"] = sha(out / "lineups.json")
    if args.balance:
        balance = out / "balance"
        balance.mkdir()
        for key in ("tower", "augment", "trait"):
            name = key + "_balance.json"
            shutil.copyfile(args.balance / name, balance / name)
        state["balance"] = {p.name: sha(p) for p in balance.iterdir()}
    if args.from_config:
        state["fromConfig"] = True
    if args.profile:
        state["profile"] = True
    if args.legacy:
        state["legacy"] = True
    if args.match:
        state.pop("ticks")
        state.pop("counts")
        state["match"] = args.match
        if args.match == "catalog":
            state["ticks"] = args.ticks
        else:
            state["settlement"] = True
        state["individual"] = True
    (out / "setup.json").write_text(json.dumps(state, indent=2))
    for mode in args.modes:
        run(seed, out, mode, args.counts, args.ticks, build, not args.unseeded, args.match, args.from_config, args.profile)


if __name__ == "__main__":
    main()
