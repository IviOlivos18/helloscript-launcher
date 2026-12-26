# HelloScript Launcher

Todos los proyectos de Ivi Olivos en una sola app: los instala con su propio icono, los actualiza y los abre. Una vez instalados, también se abren directamente, sin pasar por el launcher. Los proyectos nuevos aparecen solos, y el launcher también avisa cuando él mismo tiene versión nueva.

**[Descargar la última versión](https://github.com/IviOlivos18/helloscript-launcher/releases/latest)**

| Sistema | Archivo |
|---|---|
| Windows 10 o más nuevo (64 bits) | `helloscript-Instalador-Windows.exe` |
| macOS 11 o más nuevo | `helloscript-Instalador-Mac.dmg` |
| Ubuntu 22.04, Debian 12 o más nuevos | `helloscript-Instalador-Linux.deb` |
| Otros Linux | `helloscript-linux-x86_64` (dale permiso de ejecución) |
| Android 8 o más nuevo | `helloscript-Android-….apk` |

Los instaladores no llevan certificado de pago, así que Windows y macOS muestran un aviso la primera vez. En Android hay que autorizar la instalación desde el navegador y, después, desde el launcher.

## Proyectos

- [404 Hz](https://github.com/IviOlivos18/404hz), tu cabina de DJ

## Código

- `src/`: la app de Windows, Mac y Linux (Rust). `cargo run --release`
- `android/`: la app para teléfono (Java)
- `instaladores/`: instaladores de cada sistema
- [Cómo añadir un proyecto](PROYECTOS.md)

La letra es JetBrains Mono, con licencia OFL (`assets/LICENSE`).
