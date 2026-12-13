#!/usr/bin/env python3
"""Check the YSM runtime against the actual Fabric jar-in-jar declarations."""
import argparse
import io
import json
from pathlib import Path
from zipfile import ZipFile


def children(archive):
    declared = json.loads(archive.read("fabric.mod.json")).get("jars", [])
    for entry in declared:
        path = entry["file"]
        with ZipFile(io.BytesIO(archive.read(path))) as child:
            yield path, json.loads(child.read("fabric.mod.json")), child


def verify_configurate(bettermodel):
    """Axiom's bundled Configurate must never supply classes to BetterModel."""
    package = "kim/biryeong/semiontd/internal/configurate"
    required = {
        "semiontd_bettermodel_configurate-core": "loader/AbstractConfigurationLoader$Builder.class",
        "semiontd_bettermodel_configurate-yaml": "yaml/YamlConfigurationLoader.class",
    }
    for name in bettermodel.namelist():
        if name.endswith(".class") and b"org/spongepowered/configurate/" in bettermodel.read(name):
            raise ValueError(f"BetterModel still refers to shared Configurate in {name}")
    for path, metadata, lib in children(bettermodel):
        if "/configurate-" not in path:
            continue
        key = metadata["id"]
        if key not in required or not lib.read(f"{package}/{required.pop(key)}"):
            raise ValueError(f"Missing or duplicate private Configurate library: {path}")
        if key.endswith("-yaml"):
            dotted = package.replace("/", ".")
            service = lib.read(f"META-INF/services/{dotted}.loader.ConfigurationFormat")
            if service.decode().strip() != f"{dotted}.yaml.YamlConfigurationFormat":
                raise ValueError(f"Wrong YAML service provider in {path}")
        print("  ", path, key)
    if required:
        raise ValueError(f"Missing isolated Configurate libraries: {sorted(required)}")


def verify(path):
    expected = {"bettermodel", "fabric-language-kotlin", "entityvisibility"}
    apis = {"kr_toxicity_model_bettermodel-" + name for name in ("api", "mod-api", "core")}
    seen = set()
    with ZipFile(path) as mod:
        for location, metadata, child in children(mod):
            name = metadata["id"]
            if name in apis:
                raise ValueError(f"Redundant top-level BetterModel component: {location}")
            if name not in expected:
                continue
            if name in seen:
                raise ValueError(f"Duplicate runtime: {name}")
            seen.add(name)
            print(location, name, metadata["version"])
            if name == "bettermodel":
                verify_configurate(child)
                missing = apis.copy()
                for nested, info, _ in children(child):
                    if info["id"] not in apis:
                        continue
                    if info["id"] not in missing or info["version"] != metadata["version"]:
                        raise ValueError(f"Duplicate or mismatched BetterModel component: {nested}")
                    missing.remove(info["id"])
                    print("  ", nested)
                if missing:
                    raise ValueError(f"Missing BetterModel components: {sorted(missing)}")
    if expected - seen:
        raise ValueError(f"Missing bundled runtimes: {sorted(expected - seen)}")


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("jar", type=Path)
    verify(parser.parse_args().jar)
