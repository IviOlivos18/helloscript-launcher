#!/bin/bash
# Firma y publica HelloScript Launcher:  ./publicar.sh "Qué cambió" ...
# Antes: instaladores/helloscript.sh (Linux y Windows), la rama construir-mac (Mac) y android/apk.sh (teléfono). Todo va a dist/vVERSIÓN.
set -euo pipefail
cd "$(dirname "$0")"; repo=git@github.com:IviOlivos18/helloscript-launcher.git; v=$(sed -n 's/^version = "\(.*\)"/\1/p' Cargo.toml | head -1); d=$PWD/dist/v$v
for f in helloscript-Instalador-{Windows.exe,Linux.deb,Mac.dmg} helloscript-{linux-x86_64,windows-x86_64.exe,macos-aarch64,macos-x86_64} "helloscript-Android-$v.apk"; do [ -f "$d/$f" ] || { echo "Falta $d/$f"; exit 1; }; done
CARGO_TARGET_DIR=${CARGO_TARGET_DIR:-$PWD/target} cargo run -q --release --bin publicar -- proyecto helloscript "$d" "$v" "$@"
t=$(mktemp -d -p "$HOME/.cache"); trap 'rm -rf "$t"' EXIT; mkdir -p "$t/archivos" "$t/.github/workflows"; cp "$d"/helloscript-* "$d"/version.json* "$t/archivos/"; cp instaladores/publicar.yml "$t/.github/workflows/"
echo "$v" > "$t/version.txt"; printf -- '- %s\n' "$@" > "$t/notas.md"; cd "$t"; git init -q -b publicar; git add .; git -c user.name=IviOlivos18 -c user.email=IviOlivos18@users.noreply.github.com commit -qm "Publicar $v"
git push -q "$repo" :refs/heads/publicar 2>/dev/null || true; git push -q "$repo" publicar; echo "Enviada la $v"
