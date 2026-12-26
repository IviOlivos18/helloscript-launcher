#!/bin/bash
# Crea helloscript con sus instaladores de Linux y Windows:  instaladores/helloscript.sh   (sale en dist/vVERSIÓN)
set -euo pipefail
if [ "${1:-}" = dentro ]; then # dentro del contenedor
  export CARGO_HOME=/cache/cargo; o=/cache/obra-launcher; rm -rf $o; mkdir -p $CARGO_HOME $o; cd $o; tar -C /src -cf - Cargo.toml Cargo.lock src assets instaladores icono.png clave-publica.txt | tar xf -
  x86_64-w64-mingw32-windres instaladores/helloscript.rc -O coff -o /cache/launcher.o -I instaladores
  for t in x86_64-unknown-linux-gnu x86_64-pc-windows-gnu; do
    RUSTFLAGS=$([ $t = x86_64-pc-windows-gnu ] && echo "-C link-arg=/cache/launcher.o -C link-arg=-static" || true) cargo build --release --target $t --bin hz404-launcher --target-dir /cache/target-launcher
  done
  B=/cache/target-launcher; n=helloscript; install -m755 $B/x86_64-unknown-linux-gnu/release/hz404-launcher /out/helloscript-linux-x86_64; install -m755 $B/x86_64-pc-windows-gnu/release/hz404-launcher.exe /out/helloscript-windows-x86_64.exe
  D=/cache/deb-launcher; rm -rf $D; mkdir -p $D/DEBIAN $D/usr/bin $D/usr/share/applications $D/usr/share/pixmaps; install -m755 /out/helloscript-linux-x86_64 $D/usr/bin/$n; install -m644 icono.png $D/usr/share/pixmaps/$n.png
  printf '[Desktop Entry]\nType=Application\nName=HelloScript Launcher\nComment=404 Hz y el resto de los proyectos de Ivi Olivos\nExec=/usr/bin/%s\nIcon=%s\nCategories=Utility;\nTerminal=false\n' $n $n > $D/usr/share/applications/$n.desktop
  printf 'Package: %s\nVersion: %s\nArchitecture: amd64\nMaintainer: Ivi Olivos <IviOlivos18@users.noreply.github.com>\nSection: utils\nPriority: optional\nDepends: libc6 (>= 2.35), libasound2t64 | libasound2 (>= 1.2), libgl1, libegl1, libx11-6, libx11-xcb1, libxcursor1, libxi6, libxkbcommon0, libxkbcommon-x11-0\nRecommends: ffmpeg, yt-dlp, xdg-desktop-portal\nHomepage: https://github.com/IviOlivos18\nDescription: Los proyectos de Ivi Olivos\n Instala, actualiza y abre 404 Hz y los proyectos que vengan.\n' $n $2 > $D/DEBIAN/control
  dpkg-deb --root-owner-group --build $D /out/helloscript-Instalador-Linux.deb >/dev/null; chmod 644 /out/*.deb; exit
fi
aqui=$(cd "$(dirname "$0")" && pwd); raiz=$(cd "$aqui/.." && pwd); v=$(sed -n 's/^version = "\(.*\)"/\1/p' "$raiz/Cargo.toml" | head -1); c=$HOME/.cache/404hz-contenedor/cache; out=$raiz/dist/v$v; mkdir -p "$c" "$out"
podman image exists 404hz-constructor || podman build -t 404hz-constructor -f "$aqui/Containerfile" "$aqui"
podman image exists 404hz-nsis || podman build -t 404hz-nsis -f "$aqui/Containerfile.nsis" "$aqui"
podman run --rm -v "$raiz":/src:ro -v "$c":/cache -v "$out":/out localhost/404hz-constructor bash /src/instaladores/helloscript.sh dentro "$v"
podman run --rm -v "$aqui":/i:ro -v "$out":/out localhost/404hz-nsis makensis -V2 -DVERSION="$v" -DSALIDA=/out/helloscript-Instalador-Windows.exe -DICONO=/i/helloscript.ico -DLANZADOR=/out/helloscript-windows-x86_64.exe /i/helloscript.nsi
ls -la "$out"
