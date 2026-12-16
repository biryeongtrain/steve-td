@echo off
setlocal
pushd "%~dp0" || exit /b 1
java --enable-native-access=ALL-UNNAMED -cp "checks\combat-check.jar;mods\semion-td-1.0-SNAPSHOT+26.3.jar" kim.biryeong.semiontd.combat.CombatSmoke "combat\semion_combat.dll"
set "rc=%errorlevel%"
popd
exit /b %rc%
