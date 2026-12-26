# Añadir un proyecto a helloscript

helloscript lee `catalogo.json` de la rama `main`. Quien ya lo tenga verá el proyecto nuevo sin descargar nada más.

1. Añade el proyecto a `proyectos.json`: `id` en minúsculas, `name`, `about`, `repo` de GitHub y `color` de 6 cifras.
2. Firma la lista con `cargo run --release --bin publicar -- catalogo proyectos.json catalogo.json` y sube el cambio a `main`.
3. En una carpeta, deja un ejecutable por sistema: `ID-linux-x86_64`, `ID-windows-x86_64.exe`, `ID-macos-aarch64` e `ID-macos-x86_64`. Cada uno es un solo archivo, por ejemplo un AppImage en Linux o un `.exe` portátil en Windows.
4. Firma la versión con `cargo run --release --bin publicar -- proyecto ID CARPETA 1.0.0 "Qué cambió"`.
5. En el repositorio del proyecto, crea la versión `v1.0.0` como «latest» y sube todo lo de la carpeta, con `version.json` y `version.json.sig`.

El proyecto recibe `LAUNCHER_APP` (su id) y `LAUNCHER_DIR` (su carpeta en helloscript; no guardes ahí datos de la persona).

## Para teléfono (Android)

Añade a su entrada de `proyectos.json` un bloque `android`: `package` (el paquete), `signer` (la huella SHA-256 de su firma, con `apksigner verify --print-certs`), `tag` (la etiqueta de GitHub donde van las versiones) y `prefix`. El archivo se llama `PREFIJO1.2.3.apk` y su versión empieza por `1.2.3`. La entrada `helloscript` es la propia app de teléfono y no sale en la lista.
