//! Deja cada proyecto instalado en el sistema, con su icono, para abrirlo sin pasar por el launcher.
use crate::{Installed, MAIN, Manifest, Place};
use std::{fs, path::PathBuf};

impl Place {
    /// Lo que el proyecto necesita saber para avisar de versiones nuevas aunque se abra solo.
    pub fn vars(&self) -> Vec<(&'static str, String)> {
        let me = std::env::current_exe().map(|p| p.to_string_lossy().into_owned()).unwrap_or_default();
        if self.app.id == MAIN { vec![("HZ404_LAUNCHER", me)] } else { vec![("LAUNCHER", me), ("LAUNCHER_APP", self.app.id.clone()), ("LAUNCHER_DIR", self.root.to_string_lossy().into_owned())] }
    }
    fn icon(&self) -> PathBuf { self.root.join("icono.png") }
    /// El icono firmado del proyecto, si trae uno.
    pub fn fetch_icon(&self, m: &Manifest) { if let Some(f) = m.files.get("icono") { let _ = self.fetch(m, f, &self.icon(), &|_| true); } }
    /// El nombre del proyecto como nombre de archivo.
    #[allow(dead_code)]
    fn title(&self) -> String { self.app.name.chars().map(|c| if c.is_control() || "<>:\"/\\|?*".contains(c) { ' ' } else { c }).collect::<String>().trim().trim_matches('.').to_string() }
    /// Lo pone en el sistema si es nuevo o cambió de versión. Si la persona quita después el icono, no vuelve hasta la siguiente versión.
    pub fn settle(&self) -> Result<(), String> {
        let i = self.installed().ok_or("No hay nada instalado.")?; let mark = self.root.join("en-el-sistema.txt"); if fs::read_to_string(&mark).is_ok_and(|s| s == i.file) { return Ok(()); }
        if self.app.id == MAIN || !self.icon().exists() { fs::write(self.icon(), if self.app.id == MAIN { &include_bytes!("../assets/404hz.png")[..] } else { &include_bytes!("../icono.png")[..] }).map_err(|e| e.to_string())?; }
        if let Some((_, me)) = self.vars().first() { let _ = fs::write(self.root.join("lanzador.txt"), me); }
        self.put(&i).map_err(|e| format!("No se pudo añadir {} a tus apps: {e}", self.app.name))?; fs::write(mark, &i.file).map_err(|e| e.to_string())
    }
    /// Lo desinstala. La biblioteca, los ajustes y la música de la persona se quedan.
    pub fn remove(&self) -> Result<(), String> {
        self.close()?; self.take()?; let Ok(l) = fs::read_dir(&self.root) else { return Ok(()) };
        for f in l.flatten() { let n = f.file_name().to_string_lossy().into_owned(); if n.starts_with(&format!("{}-", self.app.prefix())) || ["instalada.json", "abierta.json", "en-el-sistema.txt", "lanzador.txt", "icono.png"].contains(&n.as_str()) { fs::remove_file(f.path()).map_err(|e| e.to_string())?; } } let _ = fs::remove_dir(&self.root); Ok(())
    }
}

#[cfg(target_os = "linux")]
impl Place {
    fn entry(&self) -> Option<PathBuf> { Some(dirs::data_dir()?.join("applications").join(format!("{}.desktop", self.app.id))) }
    fn put(&self, i: &Installed) -> Result<(), String> {
        let q = |s: &str| format!("\"{}\"", s.replace('\\', "\\\\\\\\").replace('"', "\\\\\"").replace('`', "\\\\`").replace('$', "\\\\$").replace('%', "%%")); let line = |s: &str| s.replace(['\n', '\r'], " ").replace('\\', "\\\\"); let f = self.entry().ok_or("no hay carpeta de apps")?; fs::create_dir_all(f.parent().unwrap()).map_err(|e| e.to_string())?;
        let vars: Vec<String> = self.vars().iter().map(|(k, v)| q(&format!("{k}={v}"))).collect(); let me = std::env::current_exe().map_err(|e| e.to_string())?;
        fs::write(f, format!("[Desktop Entry]\nType=Application\nName={}\nComment={}\nExec=env {} {}\nIcon={}\nCategories={}\nTerminal=false\nStartupWMClass={}\nActions=quitar;\n\n[Desktop Action quitar]\nName=Desinstalar\nExec={} --quitar {}\n", line(&self.app.name), line(&self.app.about), vars.join(" "), q(&self.root.join(&i.file).to_string_lossy()), line(&self.icon().to_string_lossy()), if self.app.id == MAIN { "AudioVideo;Audio;" } else { "Utility;" }, if self.app.id == MAIN { "404hz-nativa" } else { &self.app.id }, q(&me.to_string_lossy()), self.app.id)).map_err(|e| e.to_string())
    }
    fn take(&self) -> Result<(), String> { if let Some(f) = self.entry().filter(|f| f.exists()) { fs::remove_file(f).map_err(|e| e.to_string())?; } Ok(()) }
    pub fn program(&self, i: &Installed) -> PathBuf { self.root.join(&i.file) }
}

#[cfg(windows)]
impl Place {
    /// Siempre con el mismo nombre, para que sigan valiendo los accesos anclados a la barra.
    fn front(&self) -> PathBuf { self.root.join(format!("{}.exe", self.title())) }
    fn script(&self, name: &str, text: &str) -> Result<PathBuf, String> { let f = self.root.join(name); fs::write(&f, format!("\u{feff}{text}")).map_err(|e| e.to_string())?; Ok(f) }
    fn run(&self, f: &std::path::Path) -> Result<(), String> { use std::os::windows::process::CommandExt; let o = std::process::Command::new("powershell").args(["-NoProfile", "-ExecutionPolicy", "Bypass", "-File"]).arg(f).creation_flags(0x0800_0000).output().map_err(|e| e.to_string())?; if o.status.success() { Ok(()) } else { Err(String::from_utf8_lossy(&o.stderr).lines().next().unwrap_or("Windows no aceptó el cambio").to_string()) } }
    fn put(&self, i: &Installed) -> Result<(), String> {
        fs::copy(self.root.join(&i.file), self.front()).map_err(|e| e.to_string())?; let q = |s: &str| format!("'{}'", s.replace('\'', "''").replace(['\n', '\r'], " ")); let key = format!("HKCU:\\Software\\Microsoft\\Windows\\CurrentVersion\\Uninstall\\helloscript-{}", self.app.id);
        let links = format!("$n={}; $l=@([Environment]::GetFolderPath('Programs'),[Environment]::GetFolderPath('Desktop')) | Where-Object {{ $_ }} | ForEach-Object {{ Join-Path $_ ($n+'.lnk') }}", q(&self.title()));
        let off = self.script("desinstalar.ps1", &format!("$r={}; $exe={}; {links}\nGet-Process | Where-Object {{ $_.Path -eq $exe }} | ForEach-Object {{ [void]$_.CloseMainWindow(); [void]$_.WaitForExit(15000) }}\nif (Get-Process | Where-Object {{ $_.Path -eq $exe }}) {{ exit 1 }}\n$l | ForEach-Object {{ Remove-Item -LiteralPath $_ -ErrorAction SilentlyContinue }}\nRemove-Item -LiteralPath $exe -ErrorAction SilentlyContinue\nGet-ChildItem -LiteralPath $r -File | Where-Object {{ $_.Name -like {} -or @('instalada.json','abierta.json','en-el-sistema.txt','lanzador.txt','icono.png','desinstalar.ps1') -contains $_.Name }} | Remove-Item\nRemove-Item -LiteralPath {} -Recurse -ErrorAction SilentlyContinue\nif (-not (Get-ChildItem -LiteralPath $r -Force)) {{ Remove-Item -LiteralPath $r }}\n", q(&self.root.to_string_lossy()), q(&self.front().to_string_lossy()), q(&format!("{}-*.exe", self.app.prefix())), q(&key)))?;
        let on = self.script("instalar.ps1", &format!("$ErrorActionPreference='Stop'; $exe={}; {links}\n$w=New-Object -ComObject WScript.Shell\n$l | ForEach-Object {{ $s=$w.CreateShortcut($_); $s.TargetPath=$exe; $s.IconLocation=$exe; $s.Description={}; $s.Save() }}\n$k={}; New-Item -Path $k -Force | Out-Null\n@{{DisplayName=$n; DisplayVersion={}; Publisher='Ivi Olivos'; DisplayIcon=$exe; InstallLocation={}; UninstallString={}}}.GetEnumerator() | ForEach-Object {{ New-ItemProperty -Path $k -Name $_.Key -Value $_.Value -Force | Out-Null }}\n'NoModify','NoRepair' | ForEach-Object {{ New-ItemProperty -Path $k -Name $_ -Value 1 -PropertyType DWord -Force | Out-Null }}\n", q(&self.front().to_string_lossy()), q(&self.app.about), q(&key), q(&i.version), q(&self.root.to_string_lossy()), q(&format!("powershell -NoProfile -ExecutionPolicy Bypass -WindowStyle Hidden -File \"{}\"", off.display()))))?;
        let r = self.run(&on); let _ = fs::remove_file(on); r
    }
    fn take(&self) -> Result<(), String> { let f = self.root.join("desinstalar.ps1"); if f.exists() { self.run(&f) } else { Ok(()) } }
    pub fn program(&self, i: &Installed) -> PathBuf { if fs::read_to_string(self.root.join("en-el-sistema.txt")).is_ok_and(|s| s == i.file) && self.front().is_file() { self.front() } else { self.root.join(&i.file) } }
}

#[cfg(target_os = "macos")]
impl Place {
    fn bundle(&self) -> Option<PathBuf> { Some(dirs::home_dir()?.join("Applications").join(format!("{}.app", self.title()))) }
    fn id(&self) -> String { format!("app.helloscript.{}", self.app.id) }
    /// Solo se toca una app creada por el launcher, nunca otra que se llame igual.
    fn ours(&self, b: &std::path::Path) -> bool { fs::read_to_string(b.join("Contents/Info.plist")).is_ok_and(|s| s.contains(&format!("<string>{}</string>", self.id()))) }
    fn put(&self, i: &Installed) -> Result<(), String> {
        let e = |e: std::io::Error| e.to_string(); let b = self.bundle().ok_or("no hay carpeta personal")?; if b.exists() && !self.ours(&b) { return Err("ya hay otra app con ese nombre".into()); } let new = b.with_extension("nueva"); let _ = fs::remove_dir_all(&new); let c = new.join("Contents"); for d in ["MacOS", "Resources"] { fs::create_dir_all(c.join(d)).map_err(e)?; }
        fs::copy(self.root.join(&i.file), c.join("MacOS").join(&self.app.id)).map_err(e)?; let x = |s: &str| s.replace('&', "&amp;").replace('<', "&lt;").replace('>', "&gt;"); let run = |p: &str, a: &[&std::ffi::OsStr]| std::process::Command::new(p).args(a).output().is_ok_and(|o| o.status.success());
        run("sips", &["-z".as_ref(), "512".as_ref(), "512".as_ref(), "-s".as_ref(), "format".as_ref(), "icns".as_ref(), self.icon().as_ref(), "--out".as_ref(), c.join("Resources/icono.icns").as_ref()]);
        let vars: String = self.vars().iter().map(|(k, v)| format!("<key>{k}</key><string>{}</string>", x(v))).collect();
        fs::write(c.join("Info.plist"), format!("<?xml version=\"1.0\" encoding=\"UTF-8\"?>\n<!DOCTYPE plist PUBLIC \"-//Apple//DTD PLIST 1.0//EN\" \"http://www.apple.com/DTDs/PropertyList-1.0.dtd\">\n<plist version=\"1.0\"><dict><key>CFBundleName</key><string>{n}</string><key>CFBundleDisplayName</key><string>{n}</string><key>CFBundleIdentifier</key><string>{}</string><key>CFBundleExecutable</key><string>{}</string><key>CFBundleIconFile</key><string>icono</string><key>CFBundlePackageType</key><string>APPL</string><key>CFBundleShortVersionString</key><string>{v}</string><key>CFBundleVersion</key><string>{v}</string><key>NSHighResolutionCapable</key><true/><key>NSMicrophoneUsageDescription</key><string>Para usar el micrófono</string><key>LSEnvironment</key><dict>{vars}</dict></dict></plist>\n", self.id(), self.app.id, n = x(&self.app.name), v = x(&i.version))).map_err(e)?;
        if !run("codesign", &["--force".as_ref(), "--sign".as_ref(), "-".as_ref(), new.as_ref()]) { let _ = fs::remove_dir_all(&new); return Err("no se pudo firmar".into()); } if b.exists() { fs::remove_dir_all(&b).map_err(e)?; } fs::rename(&new, &b).map_err(e)
    }
    fn take(&self) -> Result<(), String> { if let Some(b) = self.bundle().filter(|b| self.ours(b)) { fs::remove_dir_all(b).map_err(|e| e.to_string())?; } Ok(()) }
    pub fn program(&self, i: &Installed) -> PathBuf { self.root.join(&i.file) }
}
