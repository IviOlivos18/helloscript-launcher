package app.hz404.launcher;

import android.content.pm.PackageInfo;
import android.content.pm.PackageManager;
import android.content.pm.Signature;
import android.os.Build;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import javax.net.ssl.HttpsURLConnection;

/** La última versión para Android de un proyecto y su descarga comprobada. */
final class Release {
    private static final int METADATA_LIMIT = 512 * 1024;
    private static final long APK_LIMIT = 200L * 1024 * 1024;

    interface Progress {
        void update(int percent);
    }

    final Project project;
    private final String tag;
    final String version;
    private final String name;
    private final long size;
    private final String digest;

    private Release(Project project, String tag, String version, String name, long size, String digest) {
        this.project = project;
        this.tag = tag;
        this.version = version;
        this.name = name;
        this.size = size;
        this.digest = digest;
    }

    /** Pregunta a GitHub por la versión más nueva. Usa la red. */
    static Release latest(Project project) throws IOException, JSONException {
        if (!project.onPhone()) throw new IOException(project.name + " todavía no está para teléfono.");
        Pattern pattern = Pattern.compile(Pattern.quote(project.prefix) + "(\\d{1,5}\\.\\d{1,5}\\.\\d{1,5})\\.apk");
        HttpsURLConnection connection = open(project.repo.replace("https://github.com/", "https://api.github.com/repos/")
            + (project.tag.equals("latest") ? "/releases/latest" : "/releases/tags/" + project.tag));
        connection.setRequestProperty("Accept", "application/vnd.github+json");
        try (InputStream input = response(connection)) {
            JSONObject release = new JSONObject(new String(Catalog.readAll(input, METADATA_LIMIT), StandardCharsets.UTF_8));
            String tag = release.getString("tag_name");
            if (!tag.matches("[A-Za-z0-9][A-Za-z0-9._-]{0,60}")) throw new IOException("La versión de " + project.name + " no es válida.");
            JSONArray assets = release.getJSONArray("assets");
            Release newest = null;
            for (int i = 0; i < assets.length(); i++) {
                JSONObject asset = assets.getJSONObject(i);
                String name = asset.optString("name");
                Matcher match = pattern.matcher(name);
                long size = asset.optLong("size");
                String digest = asset.optString("digest");
                if (!match.matches() || size <= 0 || size > APK_LIMIT
                        || !digest.matches("sha256:[a-f0-9]{64}")) {
                    continue;
                }
                String version = match.group(1);
                if (newest == null || compare(version, newest.version) > 0) {
                    newest = new Release(project, tag, version, name, size, digest.substring(7));
                }
            }
            if (newest == null) {
                throw new IOException("Todavía no hay una versión de " + project.name + " para Android.");
            }
            return newest;
        } finally {
            connection.disconnect();
        }
    }

    /** Si es más nueva que la instalada; también si no hay ninguna o no se entiende su número. */
    boolean newerThan(String installed) {
        return installed == null || !installed.matches("\\d{1,5}\\.\\d{1,5}\\.\\d{1,5}") || compare(version, installed) > 0;
    }

    /** Baja la app, comprueba tamaño, suma y firma, y devuelve el archivo listo para instalar. Usa la red. */
    File download(File folder, PackageManager packages, Progress progress)
            throws IOException, NoSuchAlgorithmException {
        if (!folder.isDirectory() && !folder.mkdirs()) {
            throw new IOException("No se pudo crear la carpeta de instalación.");
        }
        File partial = new File(folder, project.id + ".parte");
        File apk = new File(folder, project.id + ".apk");
        HttpsURLConnection connection = open(project.repo + "/releases/download/" + tag + "/" + name);
        try {
            MessageDigest hash = MessageDigest.getInstance("SHA-256");
            try (InputStream input = response(connection);
                 FileOutputStream output = new FileOutputStream(partial)) {
                byte[] buffer = new byte[64 * 1024];
                long received = 0;
                int percent = -1;
                int count;
                while ((count = input.read(buffer)) != -1) {
                    received += count;
                    if (received > size || Thread.currentThread().isInterrupted()) {
                        throw new IOException("La descarga se interrumpió.");
                    }
                    hash.update(buffer, 0, count);
                    output.write(buffer, 0, count);
                    int updated = (int) (received * 100 / size);
                    if (updated != percent) {
                        progress.update(updated);
                        percent = updated;
                    }
                }
                if (received != size || !digest.equals(hex(hash.digest()))) {
                    throw new IOException("La descarga no pasó la verificación de integridad.");
                }
            }
            verifyPackage(packages, partial);
            Files.move(partial.toPath(), apk.toPath(), StandardCopyOption.REPLACE_EXISTING);
            return apk;
        } finally {
            connection.disconnect();
            partial.delete();
        }
    }

    @SuppressWarnings("deprecation")
    private void verifyPackage(PackageManager packages, File apk)
            throws IOException, NoSuchAlgorithmException {
        boolean modern = Build.VERSION.SDK_INT >= 28;
        PackageInfo info = packages.getPackageArchiveInfo(apk.getAbsolutePath(),
            modern ? PackageManager.GET_SIGNING_CERTIFICATES : PackageManager.GET_SIGNATURES);
        if (info == null || !project.packageName.equals(info.packageName)
                || info.versionName == null || !version.equals(info.versionName.split("-", 2)[0])) {
            throw new IOException("El archivo no corresponde a " + project.name + " para Android.");
        }
        Signature[] signatures = modern
            ? (info.signingInfo == null ? null : info.signingInfo.getApkContentsSigners())
            : info.signatures;
        if (signatures == null || signatures.length != 1
                || !project.signer.equals(hex(MessageDigest.getInstance("SHA-256").digest(signatures[0].toByteArray())))) {
            throw new IOException("La firma de la app no coincide con la de " + project.name + ".");
        }
    }

    private static HttpsURLConnection open(String url) throws IOException {
        HttpsURLConnection connection = (HttpsURLConnection) new URL(url).openConnection();
        connection.setUseCaches(false);
        connection.setConnectTimeout(12000);
        connection.setReadTimeout(20000);
        return connection;
    }

    private static InputStream response(HttpsURLConnection connection) throws IOException {
        int code = connection.getResponseCode();
        if (code != 200) {
            throw new IOException("GitHub no pudo entregar la versión de Android (HTTP " + code + ").");
        }
        return connection.getInputStream();
    }

    private static int compare(String left, String right) {
        String[] a = left.split("\\.");
        String[] b = right.split("\\.");
        for (int i = 0; i < 3; i++) {
            int result = Integer.compare(Integer.parseInt(a[i]), Integer.parseInt(b[i]));
            if (result != 0) return result;
        }
        return 0;
    }

    private static String hex(byte[] bytes) {
        StringBuilder result = new StringBuilder(bytes.length * 2);
        for (byte value : bytes) {
            result.append(Character.forDigit((value >>> 4) & 0xf, 16));
            result.append(Character.forDigit(value & 0xf, 16));
        }
        return result.toString();
    }
}
