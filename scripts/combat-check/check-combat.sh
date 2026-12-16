#!/bin/sh
set -eu
CDPATH= cd "$(dirname "$0")"
exec java --enable-native-access=ALL-UNNAMED \
    -cp "checks/combat-check.jar:mods/semion-td-1.0-SNAPSHOT+26.3.jar" \
    kim.biryeong.semiontd.combat.CombatSmoke "$PWD/combat/libsemion_combat.dylib"
