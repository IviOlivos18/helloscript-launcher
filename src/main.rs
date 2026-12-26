//! helloscript: muestra los proyectos de Ivi Olivos, los instala, los actualiza y los abre.
//! Con el nombre 404Hz-Launcher solo se ocupa de 404 Hz: es el que ponen sus instaladores.
//! `--abrir ID` va directo a uno; sin nada, enseña la lista.
#![cfg_attr(not(debug_assertions), windows_subsystem = "windows")]
use eframe::egui::{self, Align2, Color32, CursorIcon, FontFamily, FontId, Pos2, Rect, Sense, Stroke, StrokeKind, Ui, pos2, vec2};
use hz404_launcher::{App, can_renew, myself, own_update, Manifest, Place, catalog, known, newer, unhex};
use std::{sync::{Arc, Mutex, atomic::{AtomicBool, Ordering::Relaxed}}, time::{Duration, Instant}};
const ANDROID_RELEASE: &str = "https://github.com/IviOlivos18/helloscript-launcher/releases/latest";

#[derive(Clone, Copy)]
struct Palette { bg: Color32, well: Color32, hover: Color32, line: Color32, ink: Color32, dim: Color32, coral: Color32, mint: Color32 }
impl Palette {
    const fn dark() -> Self {
        Self { bg: Color32::from_rgb(0x17, 0x17, 0x19), well: Color32::from_rgb(0x0f, 0x0f, 0x11), hover: Color32::from_rgb(0x14, 0x14, 0x17), line: Color32::from_rgb(0x3c, 0x3c, 0x41), ink: Color32::from_rgb(0xf5, 0xf0, 0xe8), dim: Color32::from_rgb(0xa4, 0xa0, 0x9c), coral: Color32::from_rgb(0xff, 0x95, 0x76), mint: Color32::from_rgb(0x8c, 0xdb, 0xc0) }
    }
    const fn light() -> Self {
        Self { bg: Color32::from_rgb(0xf6, 0xf4, 0xef), well: Color32::from_rgb(0xff, 0xff, 0xff), hover: Color32::from_rgb(0xef, 0xec, 0xe6), line: Color32::from_rgb(0xd4, 0xd0, 0xc8), ink: Color32::from_rgb(0x18, 0x18, 0x1b), dim: Color32::from_rgb(0x6e, 0x6a, 0x64), coral: Color32::from_rgb(0xe8, 0x6f, 0x4c), mint: Color32::from_rgb(0x2b, 0x9e, 0x7e) }
    }
}

#[derive(Clone, PartialEq)]
enum Step { Home, Look, Get(f32), Opening, Open, Done, Ask(String), Already, Failed { why: String, crash: bool } }
#[derive(Clone)]
struct Row { app: App, now: Option<String>, new: Option<Result<String, String>> }
/// Versión nueva del propio launcher: cuál, cuánto lleva bajado y qué falló.
#[derive(Clone)]
struct Fresh { m: Manifest, part: Option<f32>, why: String }
struct Shared { fresh: Option<Fresh>, rows: Vec<Row>, step: Step, new: Option<Manifest>, now: Option<String>, can_back: bool }
struct Launcher { s: Arc<Mutex<Shared>>, leave: Arc<AtomicBool>, busy: Arc<AtomicBool>, agreed: bool, menu: bool, app: App, direct: bool, dark: bool }

/// Llena la lista: primero lo que ya se sabe y luego lo que diga el servidor.
fn look(ctx: egui::Context, s: Arc<Mutex<Shared>>) {
    if !only() { let (s, ctx) = (s.clone(), ctx.clone()); std::thread::spawn(move || { if let Some(m) = own_update() { let mut l = s.lock().unwrap(); if l.fresh.is_none() { l.fresh = Some(Fresh { m, part: None, why: String::new() }); } drop(l); ctx.request_repaint(); } }); }
    std::thread::spawn(move || {
        let fill = |apps: Vec<App>| { let mut l = s.lock().unwrap(); let old = std::mem::take(&mut l.rows); l.rows = apps.into_iter().map(|app| { let new = old.iter().find(|r| r.app.id == app.id).and_then(|r| r.new.clone()); Row { now: Place::new(app.clone()).installed().map(|i| i.version), app, new } }).collect(); drop(l); ctx.request_repaint(); };
        // Lo instalado con un launcher anterior también recibe su icono.
        if !only() { for a in known().apps { let p = Place::new(a); if p.installed().is_some() && p.running().is_none() && let Err(e) = p.settle() { eprintln!("launcher: {e}"); } } }
        fill(known().apps); if let Ok(c) = catalog() { fill(c.apps); } let apps: Vec<App> = s.lock().unwrap().rows.iter().map(|r| r.app.clone()).collect();
        std::thread::scope(|t| for app in apps { let (s, ctx) = (&s, &ctx); t.spawn(move || { let r = Place::new(app.clone()).check().and_then(|m| if m.files.contains_key(hz404_launcher::PLATFORM) { Ok(m.version) } else { Err("Todavía no está para este sistema".into()) }); if let Some(x) = s.lock().unwrap().rows.iter_mut().find(|x| x.app.id == app.id) { x.new = Some(r); } ctx.request_repaint(); }); });
    });
}
fn work(app: App, ctx: egui::Context, s: Arc<Mutex<Shared>>, leave: Arc<AtomicBool>, busy: Arc<AtomicBool>, look: bool, agreed: bool, stay: bool) {
    if busy.swap(true, Relaxed) { return; } leave.store(false, Relaxed);
    std::thread::spawn(move || {
        let name = app.name.clone(); let p = Place::new(app); let set = |v: Step| { s.lock().unwrap().step = v; ctx.request_repaint(); }; let refresh = || { let i = p.installed(); let mut l = s.lock().unwrap(); l.can_back = i.as_ref().is_some_and(|i| i.before.is_some()); l.now = i.map(|i| i.version); }; refresh();
        let first = p.installed().is_none(); let mut found = None; let mut trouble = None;
        if look { set(Step::Look); match p.check() { Ok(m) => { match p.pending(&m) { Ok(Some(_)) if !agreed && let Some(state) = p.running() => { s.lock().unwrap().new = Some(m.clone()); set(Step::Ask(state)); busy.store(false, Relaxed); return; }
            Ok(Some(f)) => { s.lock().unwrap().new = Some(m.clone()); set(Step::Get(0.0)); let r = p.install(&m, f, &|k| { set(Step::Get(k)); !leave.load(Relaxed) }); if let Err(e) = r { trouble = Some(e); } refresh(); } Ok(None) => {} Err(e) => trouble = Some(e) } found = Some(m); } Err(e) => trouble = Some(e) } }
        // Primero se baja y solo entonces se cierra: si falla la descarga, la app sigue abierta.
        if p.running().is_some() { if agreed && trouble.is_none() { if let Err(e) = p.close() { set(Step::Failed { why: e, crash: false }); busy.store(false, Relaxed); return; } } else if agreed { set(Step::Failed { why: trouble.unwrap_or_default(), crash: false }); busy.store(false, Relaxed); return; } else { p.show(); set(Step::Already); std::thread::sleep(Duration::from_millis(1800)); std::process::exit(0); } }
        // Sin red o con la descarga a medias, se abre lo que ya hay.
        if p.installed().is_none() { set(Step::Failed { why: trouble.unwrap_or("No hay nada instalado.".into()), crash: false }); busy.store(false, Relaxed); return; }
        // Queda en el sistema con su icono. La primera vez no se abre sola: la persona decide.
        if !only() && let Err(e) = p.settle() { eprintln!("launcher: {e}"); if first && stay { set(Step::Failed { why: e, crash: false }); busy.store(false, Relaxed); return; } }
        if first && stay { set(Step::Done); busy.store(false, Relaxed); return; }
        set(Step::Opening); match p.start() { Err(e) => set(Step::Failed { why: e, crash: true }), Ok(mut c) => { let t = Instant::now(); let mut died = false; while t.elapsed() < Duration::from_millis(2500) { if let Ok(Some(x)) = c.try_wait() { died = !x.success(); break; } std::thread::sleep(Duration::from_millis(80)); }
            if died { set(Step::Failed { why: format!("{name} se cerró nada más abrirse."), crash: true }); } else { /* El de «Solo 404 Hz» se renueva con ella; HelloScript Launcher avisa en su lista. */ if only() && let Some(m) = found && let Err(e) = p.renew(&m) { eprintln!("lanzador: {e}"); } set(Step::Open); std::thread::sleep(Duration::from_millis(400)); std::process::exit(0); } } }
        busy.store(false, Relaxed);
    });
}
#[cfg(target_os = "linux")]
mod menu {
    use std::{fs, path::PathBuf};
    fn file() -> Option<PathBuf> { Some(dirs::data_dir()?.join("applications/helloscript.desktop")) }
    pub fn missing() -> bool { file().is_some_and(|f| !f.exists()) }
    pub fn add() -> std::io::Result<()> { let f = file().ok_or(std::io::ErrorKind::NotFound)?; let icon = dirs::data_dir().unwrap().join("icons/helloscript.png"); for d in [&f, &icon] { fs::create_dir_all(d.parent().unwrap())?; } fs::write(&icon, include_bytes!("../icono.png"))?; let me = std::env::current_exe()?.to_string_lossy().replace('\\', "\\\\").replace('"', "\\\""); fs::write(f, format!("[Desktop Entry]\nType=Application\nName=HelloScript Launcher\nComment=404 Hz y el resto de los proyectos de Ivi Olivos\nExec=\"{me}\"\nIcon={}\nCategories=Utility;\nTerminal=false\n", icon.display())) }
}
#[cfg(not(target_os = "linux"))]
mod menu { pub fn missing() -> bool { false } pub fn add() -> std::io::Result<()> { Ok(()) } }

fn font(s: f32) -> FontId { FontId::proportional(s) }
fn bold(s: f32) -> FontId { FontId::new(s, FontFamily::Name("negrita".into())) }
fn button(ui: &mut Ui, q: Rect, s: &str, main: bool, pal: &Palette) -> bool {
    button_colored(ui, q, s, main, pal.coral, pal)
}
fn button_colored(ui: &mut Ui, q: Rect, s: &str, main: bool, accent: Color32, pal: &Palette) -> bool {
    let x = ui.interact(q, ui.scope_id().with(s), Sense::click()).on_hover_cursor(CursorIcon::PointingHand);
    x.widget_info(|| egui::WidgetInfo::labeled(egui::Role::Button, true, s));
    let lit = x.hovered() || x.has_focus();
    let fill = if main { if lit { accent.gamma_multiply(1.08) } else { accent } } else if lit { pal.hover } else { pal.well };
    let border = if lit { pal.ink } else if main { accent } else { pal.line };
    ui.painter().rect(q, 8.0, fill, Stroke::new(if lit { 1.5 } else { 1.0 }, border), StrokeKind::Inside);
    ui.painter().text(q.center(), Align2::CENTER_CENTER, s, bold(12.5), if main { Color32::from_rgb(0x0f, 0x0f, 0x11) } else { pal.ink });
    x.clicked()
}

fn color(a: &App) -> Color32 { let c = unhex(&a.color).filter(|c| c.len() == 3).unwrap_or(vec![0xff, 0x95, 0x76]); Color32::from_rgb(c[0], c[1], c[2]) }
impl Launcher {
    fn go(&mut self, ctx: &egui::Context, look: bool) { work(self.app.clone(), ctx.clone(), self.s.clone(), self.leave.clone(), self.busy.clone(), look, self.agreed, !self.direct && !only()); }
    /// Aviso de que el propio launcher tiene versión nueva. Al actualizar, se cierra y vuelve a abrirse.
    fn fresh(&mut self, ui: &mut Ui, pal: &Palette) -> bool {
        let Some(f) = self.s.lock().unwrap().fresh.clone() else { return false }; let q = ui.max_rect(); let r = Rect::from_min_max(pos2(q.left() + 20.0, q.top() + 66.0), pos2(q.right() - 20.0, q.top() + 108.0)); let p = ui.painter().clone();
        p.rect(r, 10.0, pal.well, Stroke::new(1.0, pal.coral), StrokeKind::Inside); let say = if f.part.is_some() { format!("Actualizando el launcher a la {}…", f.m.version) } else if !f.why.is_empty() { f.why.clone() } else { format!("Versión nueva del launcher: {}", f.m.version) };
        let mut j = egui::text::LayoutJob::simple_singleline(say, bold(12.5), pal.ink); j.wrap = egui::text::TextWrapping::truncate_at_width(r.width() - 150.0); let g = p.layout_job(j); p.galley(pos2(r.left() + 14.0, r.center().y - g.size().y / 2.0), g, pal.ink); let b = Rect::from_min_size(pos2(r.right() - 122.0, r.top() + 6.0), vec2(108.0, 30.0));
        if let Some(k) = f.part { let b = Rect::from_center_size(b.center(), vec2(108.0, 6.0)); p.rect_filled(b, 3.0, pal.line); p.rect_filled(Rect::from_min_size(b.min, vec2((b.width() * k).max(6.0), 6.0)), 3.0, pal.coral); return true; }
        let here = can_renew(); if ui.push_id("propia", |ui| button(ui, b, if here { "Actualizar" } else { "Descargar" }, true, pal)).inner { if !here { ui.ctx().open_url(egui::OpenUrl::new_tab(format!("{}/releases/latest", myself().repo))); return true; }
            let (s, ctx) = (self.s.clone(), ui.ctx().clone()); if let Some(f) = &mut s.lock().unwrap().fresh { f.part = Some(0.0); } std::thread::spawn(move || {
                let set = |part: Option<f32>, why: String| { if let Some(f) = &mut s.lock().unwrap().fresh { f.part = part; f.why = why; } ctx.request_repaint(); };
                match Place::renew_self(&f.m, &|k| { set(Some(k), String::new()); true }).and_then(|me| std::process::Command::new(me).spawn().map_err(|e| e.to_string())) { Ok(_) => std::process::exit(0), Err(e) => set(None, if e.is_empty() { "No se pudo actualizar.".into() } else { e }) }
            }); } true
    }
    fn list(&mut self, ui: &mut Ui, pal: &Palette) {
        let q = ui.max_rect(); let p = ui.painter().clone(); let rows = self.s.lock().unwrap().rows.clone();
        // Header
        p.text(pos2(q.left() + 24.0, q.top() + 30.0), Align2::LEFT_CENTER, "HelloScript Launcher", bold(22.0), pal.ink);
        p.line_segment([pos2(q.left() + 24.0, q.top() + 56.0), pos2(q.right() - 24.0, q.top() + 56.0)], Stroke::new(1.0, pal.line.gamma_multiply(0.5)));

        let top = if self.fresh(ui, pal) { 118.0 } else { 68.0 }; let area = Rect::from_min_max(pos2(q.left() + 20.0, q.top() + top), pos2(q.right() - 20.0, q.bottom() - 38.0)); let mut pick = None;
        if rows.is_empty() {
            p.text(area.center(), Align2::CENTER_CENTER, "Buscando proyectos…", font(13.0), pal.dim);
        } else {
            ui.scope_builder(egui::UiBuilder::new().max_rect(area), |ui| egui::ScrollArea::vertical().auto_shrink(false).show(ui, |ui| {
                ui.spacing_mut().item_spacing.y = 10.0; for w in &rows {
                    let (r, card_resp) = ui.allocate_exact_size(vec2(area.width(), 76.0), Sense::hover());
                    let c = color(&w.app); let p = ui.painter().clone();
                    let hovered = card_resp.hovered();
                    p.rect(r, 10.0, if hovered { pal.hover } else { pal.well }, Stroke::new(1.0, if hovered { c.gamma_multiply(0.55) } else { pal.line }), StrokeKind::Inside);
                    let i = Rect::from_min_size(r.min + vec2(12.0, 12.0), vec2(52.0, 52.0));
                    p.rect_filled(i, 10.0, c);
                    let mark: String = w.app.name.split_whitespace().next().unwrap_or("").chars().take(3).collect();
                    p.text(i.center(), Align2::CENTER_CENTER, mark, bold(17.5), Color32::from_rgb(0x0f, 0x0f, 0x11));

                    let fresh = match (&w.new, &w.now) { (Some(Ok(v)), Some(n)) => newer(v, n), _ => false };
                    let (say, tone, dot_col) = match (&w.now, &w.new) {
                        (Some(_), Some(Ok(v))) if fresh => (format!("Versión nueva: {v}"), c, c),
                        (Some(n), _) => (format!("Instalada · v{n}"), pal.dim, pal.mint),
                        (None, Some(Ok(v))) => (format!("Disponible · v{v}"), pal.dim, pal.line),
                        (None, Some(Err(e))) => (e.trim_end_matches('.').into(), pal.dim, pal.line),
                        (None, None) => ("Buscando…".into(), pal.dim, pal.line),
                    };
                    let text_left = r.left() + 76.0;
                    let text_max_w = r.width() - 76.0 - 134.0;
                    let line = |y: f32, s: &str, f: FontId, col: Color32, x_off: f32| {
                        let mut j = egui::text::LayoutJob::simple_singleline(s.into(), f, col);
                        j.wrap = egui::text::TextWrapping::truncate_at_width(text_max_w - x_off);
                        let g = p.layout_job(j);
                        p.galley(pos2(text_left + x_off, y - g.size().y / 2.0), g, col);
                    };
                    line(r.top() + 20.0, &w.app.name, bold(15.0), pal.ink, 0.0);
                    line(r.top() + 39.0, &w.app.about, font(11.5), pal.dim, 0.0);
                    p.circle_filled(pos2(text_left + 4.0, r.top() + 57.0), 3.5, dot_col);
                    line(r.top() + 57.0, &say, font(11.0), tone, 12.0);

                    let b = Rect::from_min_size(pos2(r.right() - 122.0, r.top() + 20.0), vec2(108.0, 36.0));
                    ui.push_id(&w.app.id, |ui| if w.now.is_some() || matches!(w.new, Some(Ok(_))) {
                        let (label, is_primary) = if fresh { ("Actualizar", true) } else if w.now.is_some() { ("Abrir", false) } else { ("Instalar", true) };
                        if button_colored(ui, b, label, is_primary, c, pal) { pick = Some(w.app.clone()); }
                    });
                }
            }));
        }
        if let Some(a) = pick { self.app = a; self.direct = false; self.agreed = false; { let mut s = self.s.lock().unwrap(); (s.step, s.new, s.now) = (Step::Look, None, None); } let ctx = ui.ctx().clone(); self.go(&ctx, true); }
    }
    fn home(&mut self, ctx: &egui::Context) { self.s.lock().unwrap().step = Step::Home; look(ctx.clone(), self.s.clone()); }
}
impl eframe::App for Launcher {
    fn ui(&mut self, ui: &mut Ui, _: &mut eframe::Frame) {
        let pal = if self.dark { Palette::dark() } else { Palette::light() };
        let q = ui.max_rect(); let ctx = ui.ctx().clone(); let p = ui.painter().clone(); p.rect_filled(q, 0.0, pal.bg); let (step, new, now, can_back) = { let s = self.s.lock().unwrap(); (s.step.clone(), s.new.clone(), s.now.clone(), s.can_back) };
        let theme_btn = Rect::from_min_size(pos2(q.right() - 202.0, q.top() + 15.0), vec2(74.0, 30.0));
        if button(ui, theme_btn, if self.dark { "Claro" } else { "Oscuro" }, false, &pal) {
            self.dark = !self.dark;
            ctx.set_theme(if self.dark { egui::Theme::Dark } else { egui::Theme::Light });
        }
        let phone = Rect::from_min_size(pos2(q.right() - 120.0, q.top() + 15.0), vec2(100.0, 30.0));
        if button(ui, phone, "Android ↗", false, &pal) {
            ctx.open_url(egui::OpenUrl::new_tab(ANDROID_RELEASE));
        }
        let name = self.app.name.clone(); if step == Step::Home { self.list(ui, &pal); self.foot(ui, &step, &pal); return; } let t = ui.input(|i| i.time) as f32; let c = q.center().x; let mid = q.top() + 92.0; let moving = !matches!(step, Step::Failed { .. });
        for (k, col) in [color(&self.app), pal.mint].iter().enumerate() { let at = |i: usize| -> Pos2 { let u = i as f32 / 90.0; let env = (u * std::f32::consts::PI).sin().powi(2); pos2(q.left() + u * q.width(), mid + (u * 15.0 + t * if k == 0 { 1.4 } else { -1.4 } + k as f32 * 1.7).sin() * env * 34.0) }; for i in 0..90 { let (a, b) = (at(i), at(i + 1)); let far = (((a.x - c).abs() - 110.0) / 90.0).clamp(0.0, 1.0); if far > 0.0 { p.line_segment([a, b], Stroke::new(1.8, col.gamma_multiply(0.65 * far))); } } }
        let (one, two) = name.split_once(' ').unwrap_or((&name, "")); let size = (13.0 * 56.0 / name.chars().count().max(1) as f32).min(56.0); let a = p.layout_no_wrap(one.into(), bold(size), pal.ink); let b = p.layout_no_wrap(two.into(), bold(size), color(&self.app)); let w = a.size().x + 14.0 + b.size().x; let y = mid - a.size().y / 2.0; let bx = c - w / 2.0 + a.size().x + 14.0; p.galley(pos2(c - w / 2.0, y), a, pal.ink); p.galley(pos2(bx, y), b, pal.coral);
        let title = match &step { Step::Home => String::new(), Step::Look => "Buscando actualizaciones".into(), Step::Get(_) => match (&new, &now) { (Some(m), Some(_)) => format!("Actualizando a la versión {}", m.version), (Some(m), None) => format!("Instalando la versión {}", m.version), _ => "Descargando".into() }, Step::Opening | Step::Open => format!("Abriendo {name}"), Step::Already => format!("{name} ya está abierta"), Step::Done => format!("{name} quedó instalada"), Step::Ask(_) => format!("Hay una versión nueva: {}", new.as_ref().map_or("", |m| &m.version)), Step::Failed { why, .. } => why.clone() };
        let g = p.layout(title, bold(15.0), pal.ink, q.width() - 60.0); p.galley(pos2(c - g.size().x / 2.0, q.top() + 168.0), g, pal.ink);
        let bar = Rect::from_min_size(pos2(q.left() + 50.0, q.top() + 206.0), vec2(q.width() - 100.0, 8.0));
        match &step {
            Step::Get(k) => {
                p.rect(bar, 5.0, pal.well, Stroke::new(1.0, pal.line), StrokeKind::Inside);
                p.rect_filled(Rect::from_min_size(bar.min, vec2((bar.width() * k).max(10.0), 8.0)), 4.0, color(&self.app));
                p.text(pos2(c, bar.bottom() + 16.0), Align2::CENTER_CENTER, format!("{:.0} %", k * 100.0), bold(12.0), pal.ink);
                if let Some(m) = &new && !m.notes.is_empty() {
                    let notes_rect = Rect::from_min_max(pos2(q.left() + 44.0, bar.bottom() + 30.0), pos2(q.right() - 44.0, bar.bottom() + 104.0));
                    p.rect(notes_rect, 8.0, pal.well, Stroke::new(1.0, pal.line), StrokeKind::Inside);
                    for (i, n) in m.notes.iter().take(3).enumerate() {
                        let g = p.layout_no_wrap(n.chars().take(60).collect(), font(11.5), pal.dim);
                        p.galley(pos2(notes_rect.left() + 14.0, notes_rect.top() + 12.0 + i as f32 * 20.0), g, pal.dim);
                    }
                }
                if now.is_some() && button(ui, Rect::from_center_size(pos2(c, q.bottom() - 46.0), vec2(230.0, 34.0)), "Ahora no, abrir la mía", false, &pal) { self.leave.store(true, Relaxed); }
            }
            // Al abrir, la app puede tapar esta ventana y dejar de dibujarse: la cierra el hilo de trabajo.
            Step::Look | Step::Opening | Step::Open => { p.rect_filled(bar, 4.0, pal.well); let k = (t * 0.7).fract(); let x = bar.left() + (bar.width() + 90.0) * k - 90.0; p.with_clip_rect(bar).rect_filled(Rect::from_min_size(pos2(x, bar.top()), vec2(90.0, 8.0)), 4.0, pal.mint); }
            Step::Home | Step::Already => {}
            Step::Done => { let y = q.top() + 208.0; p.text(pos2(c, y), Align2::CENTER_CENTER, if cfg!(windows) { "Está en Inicio y en el escritorio, con su propio icono." } else if cfg!(target_os = "macos") { "Está en la carpeta Aplicaciones de tu usuario." } else { "Está en tu menú de apps, con su propio icono." }, font(12.5), pal.dim); p.text(pos2(c, y + 18.0), Align2::CENTER_CENTER, "Ábrela desde ahí cuando quieras, sin el launcher.", font(12.5), pal.dim);
                if button(ui, Rect::from_min_size(pos2(c - 186.0, y + 48.0), vec2(180.0, 36.0)), "Ver los proyectos", false, &pal) { self.home(&ctx); return; } if button(ui, Rect::from_min_size(pos2(c + 6.0, y + 48.0), vec2(180.0, 36.0)), "Abrir ahora", true, &pal) { self.go(&ctx, false); } }
            Step::Ask(state) => { let y = q.top() + 204.0; p.text(pos2(c, y), Align2::CENTER_CENTER, format!("{name} está abierta. Para actualizarla hay que cerrarla;"), font(12.5), pal.dim); p.text(pos2(c, y + 18.0), Align2::CENTER_CENTER, "después volverá a abrirse sola.", font(12.5), pal.dim); let warn = match state.as_str() { "sonando" => "Hay música sonando: se cortará.", "grabando" => "Estás grabando: la grabación se guardará y terminará ahí.", _ => "Lo que tienes guardado se queda como está." }; p.text(pos2(c, y + 42.0), Align2::CENTER_CENTER, warn, font(12.5), if state == "quieta" { pal.dim } else { pal.coral });
                if button(ui, Rect::from_min_size(pos2(c - 186.0, y + 64.0), vec2(180.0, 36.0)), "Ahora no", false, &pal) { if self.direct { std::process::exit(0); } self.home(&ctx); return; } if button(ui, Rect::from_min_size(pos2(c + 6.0, y + 64.0), vec2(180.0, 36.0)), "Actualizar", true, &pal) { self.s.lock().unwrap().step = Step::Get(0.0); self.agreed = true; self.go(&ctx, true); } }
            Step::Failed { crash, .. } => { let y = q.top() + 226.0; let back = *crash && can_back; let r1 = Rect::from_min_size(pos2(if back { c - 206.0 } else { c - 100.0 }, y), vec2(200.0, 36.0)); if button(ui, r1, "Reintentar", true, &pal) { self.go(&ctx, true); } if back && button(ui, Rect::from_min_size(pos2(c + 6.0, y), vec2(200.0, 36.0)), "Volver a la anterior", false, &pal) { match Place::new(self.app.clone()).back() { Ok(()) => { self.agreed = false; self.go(&ctx, false) } Err(e) => self.s.lock().unwrap().step = Step::Failed { why: e, crash: false } } } }
        }
        let foot = q.bottom() - 16.0; if let Some(v) = &now { p.text(pos2(q.left() + 16.0, foot), Align2::LEFT_CENTER, format!("Versión {v}"), font(11.0), pal.dim); }
        self.foot(ui, &step, &pal);
        if moving { ctx.request_repaint_after(Duration::from_millis(16)); }
    }
}
impl Launcher {
    /// Abajo a la derecha: volver a la lista, o añadir el launcher al menú de apps.
    fn foot(&mut self, ui: &mut Ui, step: &Step, pal: &Palette) {
        let q = ui.max_rect(); let foot = q.bottom() - 16.0; let p = ui.painter().clone(); if *step == Step::Home { p.text(pos2(q.left() + 26.0, foot), Align2::LEFT_CENTER, concat!("Versión ", env!("CARGO_PKG_VERSION")), font(11.0), pal.dim); }
        if matches!(step, Step::Failed { .. }) && !only() { let r = Rect::from_min_max(pos2(q.right() - 170.0, foot - 11.0), pos2(q.right() - 14.0, foot + 11.0)); let x = ui.interact(r, ui.scope_id().with("lista"), Sense::click()).on_hover_cursor(CursorIcon::PointingHand); p.text(r.right_center(), Align2::RIGHT_CENTER, "Ver los proyectos", font(11.0), if x.hovered() { pal.ink } else { pal.dim }); if x.clicked() { let c = ui.ctx().clone(); self.home(&c); } }
        if self.menu && *step == Step::Home { let r = Rect::from_min_max(pos2(q.right() - 200.0, foot - 11.0), pos2(q.right() - 14.0, foot + 11.0)); let x = ui.interact(r, ui.scope_id().with("menu"), Sense::click()).on_hover_cursor(CursorIcon::PointingHand); p.text(r.right_center(), Align2::RIGHT_CENTER, "Añadir al menú de apps", font(11.0), if x.hovered() { pal.ink } else { pal.dim }); if x.clicked() { if let Err(e) = menu::add() { eprintln!("menú: {e}"); } self.menu = menu::missing(); } }
    }
}
/// Se llama 404hz o 404Hz-Launcher: viene de «Solo 404 Hz».
fn only() -> bool { std::env::current_exe().is_ok_and(|p| p.file_name().is_some_and(|n| n.to_string_lossy().to_lowercase().starts_with("404hz"))) }
/// El proyecto que viene en la orden: `--abrir ID`, o 404 Hz si la propia 404 Hz pide actualizarse.
fn asked() -> Option<App> { let a: Vec<String> = std::env::args().collect(); match a.iter().position(|x| x == "--abrir").and_then(|i| a.get(i + 1)) { Some(id) => known().apps.into_iter().find(|x| x.id == *id), None => (only() || a.iter().any(|x| x == "--actualizar" || x == "--hay")).then(App::main) } }
fn main() -> eframe::Result {
    // La app pregunta con --hay si salió algo nuevo, y con --actualizar llega ya con el permiso de la persona.
    if std::env::args().any(|a| a == "--hay") { let p = Place::new(asked().unwrap_or_else(App::main)); if let Ok(m) = p.check() && let Ok(Some(_)) = p.pending(&m) { println!("{}", m.version); for n in m.notes.iter().take(4) { println!("{}", n.replace('\n', " ")); } } return Ok(()); }
    // Sin ventana: --instalar ID y --quitar ID.
    let a: Vec<String> = std::env::args().collect(); if let Some(i) = a.iter().position(|x| x == "--instalar" || x == "--quitar") {
        let r = known().apps.into_iter().find(|x| a.get(i + 1) == Some(&x.id)).ok_or("No conozco ese proyecto.".to_string()).and_then(|x| { let p = Place::new(x); if a[i] == "--quitar" { return p.remove(); } let m = p.check()?; if let Some(f) = p.pending(&m)? { p.install(&m, f, &|_| true)?; } p.settle() });
        if let Err(e) = r { eprintln!("{e}"); std::process::exit(1); } return Ok(());
    }
    let app = asked(); let agreed = std::env::args().any(|a| a == "--actualizar");
    let size = [560.0, 390.0]; let icon = eframe::icon_data::from_png_bytes(include_bytes!("../icono.png")).unwrap_or_default();
    let v = egui::ViewportBuilder::default().with_title(if only() { "404 Hz Launcher" } else { "HelloScript Launcher" }).with_app_id(if only() { "404hz-launcher" } else { "helloscript" }).with_inner_size(size).with_min_inner_size(size).with_max_inner_size(size).with_resizable(false).with_icon(icon);
    eframe::run_native("404hz-launcher", eframe::NativeOptions { viewport: v, centered: true, ..Default::default() }, Box::new(move |cc| {
        let dark = cc.egui_ctx.theme() == egui::Theme::Dark;
        let mut f = egui::FontDefinitions::default(); for (n, b) in [("normal", &include_bytes!("../assets/JetBrainsMono-Regular.ttf")[..]), ("negrita", &include_bytes!("../assets/JetBrainsMono-Bold.ttf")[..])] { f.font_data.insert(n.into(), Arc::new(egui::FontData::from_static(b))); } f.families.get_mut(&FontFamily::Proportional).unwrap().insert(0, "normal".into()); f.families.insert(FontFamily::Name("negrita".into()), vec!["negrita".into(), "normal".into()]); cc.egui_ctx.set_fonts(f);
        let mut l = Launcher { s: Arc::new(Mutex::new(Shared { fresh: None, rows: vec![], step: if app.is_some() { Step::Look } else { Step::Home }, new: None, now: None, can_back: false })), leave: Default::default(), busy: Default::default(), agreed, menu: menu::missing(), direct: app.is_some(), dark, app: app.clone().unwrap_or_else(App::main) }; if app.is_some() { l.go(&cc.egui_ctx, true); } else { look(cc.egui_ctx.clone(), l.s.clone()); } Ok(Box::new(l))
    }))
}
