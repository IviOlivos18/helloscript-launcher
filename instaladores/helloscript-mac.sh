#!/bin/bash
# En un Mac: compila helloscript para Apple Silicon e Intel y crea el instalador .dmg. Deja todo en salida/.
set -euo pipefail
cd "$(dirname "$0")/.."; v=$1; out=$PWD/salida; rm -rf "$out" obra-mac; mkdir -p "$out" obra-mac; export MACOSX_DEPLOYMENT_TARGET=11.0
for t in aarch64-apple-darwin x86_64-apple-darwin; do
  p=macos-${t%%-*}; rustup target add $t
  cargo build --release --target $t --bin hz404-launcher --target-dir obra-mac/t
  cp obra-mac/t/$t/release/hz404-launcher "$out/helloscript-$p"
done
app="obra-mac/dmg/HelloScript Launcher.app"; mkdir -p "$app/Contents/MacOS" "$app/Contents/Resources" obra-mac/icono.iconset
# Un solo instalador para los dos procesadores.
lipo -create -output "$app/Contents/MacOS/helloscript" "$out/helloscript-macos-aarch64" "$out/helloscript-macos-x86_64"
for s in 16 32 128 256 512; do sips -z $s $s icono.png --out obra-mac/icono.iconset/icon_${s}x$s.png >/dev/null; sips -z $((s*2)) $((s*2)) icono.png --out obra-mac/icono.iconset/icon_${s}x$s@2x.png >/dev/null; done
iconutil -c icns obra-mac/icono.iconset -o "$app/Contents/Resources/helloscript.icns"
cat > "$app/Contents/Info.plist" <<P
<?xml version="1.0" encoding="UTF-8"?>
<!DOCTYPE plist PUBLIC "-//Apple//DTD PLIST 1.0//EN" "http://www.apple.com/DTDs/PropertyList-1.0.dtd">
<plist version="1.0"><dict>
<key>CFBundleName</key><string>HelloScript Launcher</string><key>CFBundleDisplayName</key><string>HelloScript Launcher</string>
<key>CFBundleIdentifier</key><string>app.helloscript</string><key>CFBundleExecutable</key><string>helloscript</string>
<key>CFBundleIconFile</key><string>helloscript</string><key>CFBundlePackageType</key><string>APPL</string>
<key>CFBundleShortVersionString</key><string>$v</string><key>CFBundleVersion</key><string>$v</string>
<key>LSMinimumSystemVersion</key><string>11.0</string><key>NSHighResolutionCapable</key><true/>
</dict></plist>
P
codesign --force --sign - "$app"; ln -s /Applications obra-mac/dmg/Applications
hdiutil create -volname "HelloScript Launcher" -srcfolder obra-mac/dmg -ov -format UDZO "$out/helloscript-Instalador-Mac.dmg"; ls -la "$out"
