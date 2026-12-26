package app.hz404.launcher;

import android.content.Intent;
import android.content.pm.PackageManager;

import org.json.JSONObject;

import java.text.Normalizer;
import java.util.Locale;

/** Un proyecto de la lista firmada y, si lo tiene, dónde está su app para Android. */
final class Project {
    final String id;
    final String name;
    final String about;
    /** Color del proyecto, opaco (0xffRRGGBB). */
    final int color;
    final String repo;
    /** Todo lo de Android es null si el proyecto todavía no está para teléfono. */
    final String packageName;
    final String signer;
    final String tag;
    final String prefix;

    private Project(String id, String name, String about, int color, String repo, JSONObject android) {
        this.id = id;
        this.name = name;
        this.about = about;
        this.color = color;
        this.repo = repo;
        packageName = android == null ? null : android.optString("package");
        signer = android == null ? null : android.optString("signer");
        tag = android == null ? null : android.optString("tag");
        prefix = android == null ? null : android.optString("prefix");
    }

    boolean onPhone() {
        return packageName != null;
    }

    /** Hasta tres letras para el cuadro de color: «404» en 404 Hz. */
    String mark() {
        String word = name.trim().split("\\s+")[0];
        return word.substring(0, word.offsetByCodePoints(0, Math.min(3, word.codePointCount(0, word.length()))));
    }

    /** Si el nombre o la descripción contienen todas las palabras, sin mirar mayúsculas ni acentos. */
    boolean matches(String query) {
        String text = plain(name + " " + about);
        for (String word : plain(query).trim().split("\\s+")) {
            if (!text.contains(word)) return false;
        }
        return true;
    }

    private static String plain(String text) {
        return Normalizer.normalize(text, Normalizer.Form.NFD).replaceAll("\\p{M}+", "").toLowerCase(Locale.ROOT);
    }

    /** La versión instalada en este teléfono, o null. */
    String installed(PackageManager packages) {
        if (!onPhone()) return null;
        try {
            String version = packages.getPackageInfo(packageName, 0).versionName;
            return version == null ? "" : version.split("-", 2)[0];
        } catch (PackageManager.NameNotFoundException e) {
            return null;
        }
    }

    /** Lo que abre la app, o null si no está instalada. */
    Intent opener(PackageManager packages) {
        return onPhone() ? packages.getLaunchIntentForPackage(packageName) : null;
    }

    /** null si algún dato no es válido. Un bloque de Android incorrecto solo quita la app del teléfono. */
    static Project read(JSONObject json) {
        String id = json.optString("id");
        String name = json.optString("name").trim();
        String repo = json.optString("repo");
        String color = json.optString("color");
        if (!id.matches("[a-z0-9][a-z0-9-]{0,39}") || name.isEmpty() || name.length() > 40
                || !repo.matches("https://github\\.com/[A-Za-z0-9-]+/[A-Za-z0-9._-]+")
                || !color.matches("[0-9a-fA-F]{6}")) {
            return null;
        }
        JSONObject android = json.optJSONObject("android");
        if (android != null && !(android.optString("package").matches("[A-Za-z]\\w*(\\.[A-Za-z]\\w*)+")
                && android.optString("signer").matches("[a-f0-9]{64}")
                && android.optString("tag").matches("[A-Za-z0-9][A-Za-z0-9._-]{0,60}")
                && android.optString("prefix").matches("[A-Za-z0-9][A-Za-z0-9._-]{0,60}"))) {
            android = null;
        }
        return new Project(id, name, json.optString("about"), 0xff000000 | Integer.parseInt(color, 16), repo, android);
    }
}
