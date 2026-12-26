package app.hz404.launcher;

import com.google.crypto.tink.subtle.Ed25519Verify;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;
import java.security.GeneralSecurityException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

import javax.net.ssl.HttpsURLConnection;

/** La lista de proyectos: la misma, y con la misma firma, que usa helloscript en la computadora. */
final class Catalog {
    static final String KEY = "ecd41a93d65b1580a0a894af4a2f0c7bd841ab7c1c50abd14b7791f602ff7e2d";
    private static final String[] PLACES = {
        "https://raw.githubusercontent.com/IviOlivos18/helloscript-launcher/main/catalogo.json",
        "https://raw.githubusercontent.com/IviOlivos18/404hz/main/launcher/catalogo.json"
    };
    private static final int LIMIT = 1 << 20;
    private static final String SIGNER = "5a13c96dc5ae0c5a18da421e9a545382fb954b187b03b5c31ba9b66cc4905065";
    /** Lo que se sabe sin haber tenido nunca Internet. */
    private static final String BUILT_IN = "{\"serial\":0,\"apps\":[{\"id\":\"404hz\",\"name\":\"404 Hz\","
        + "\"about\":\"Tu cabina de DJ\",\"repo\":\"https://github.com/IviOlivos18/404hz\",\"color\":\"ff9576\","
        + "\"android\":{\"package\":\"app.hz404.mobile\",\"signer\":\"" + SIGNER + "\",\"tag\":\"android\",\"prefix\":\"404Hz-Android-\"}}],"
        + "\"phone\":{\"id\":\"helloscript\",\"name\":\"HelloScript Launcher\",\"about\":\"\",\"repo\":\"https://github.com/IviOlivos18/helloscript-launcher\",\"color\":\"ff9576\","
        + "\"android\":{\"package\":\"app.hz404.launcher\",\"signer\":\"" + SIGNER + "\",\"tag\":\"latest\",\"prefix\":\"helloscript-Android-\"}}}";

    final long serial;
    final List<Project> projects;
    /** El propio helloscript, para poder actualizarse. */
    final Project self;

    private Catalog(long serial, List<Project> projects, Project self) {
        this.serial = serial;
        this.projects = Collections.unmodifiableList(projects);
        this.self = self;
    }

    /** La última lista que se vio; sirve sin Internet. No usa la red. */
    static Catalog known(File folder) {
        try {
            return open(Files.readAllBytes(saved(folder).toPath()), KEY);
        } catch (IOException e) {
            return builtIn();
        }
    }

    /** La lista de ahora mismo. Usa la red. Una más vieja que la conocida se ignora. */
    static Catalog fetch(File folder) throws IOException {
        IOException trouble = null;
        for (String place : PLACES) {
            try {
                byte[] body = download(place);
                Catalog fresh = open(body, KEY);
                Catalog old = known(folder);
                if (fresh.serial < old.serial) return old;
                File part = new File(folder, "catalogo.tmp");
                Files.write(part.toPath(), body);
                Files.move(part.toPath(), saved(folder).toPath(), StandardCopyOption.REPLACE_EXISTING);
                return fresh;
            } catch (IOException e) {
                trouble = e;
            }
        }
        throw trouble;
    }

    static Catalog builtIn() {
        try {
            return read(new JSONObject(BUILT_IN), null);
        } catch (JSONException e) {
            throw new AssertionError(e);
        }
    }

    /** Solo se lee el contenido si la firma es buena. */
    static Catalog open(byte[] body, String key) throws IOException {
        try {
            JSONObject sealed = new JSONObject(new String(body, StandardCharsets.UTF_8));
            String data = sealed.getString("data");
            new Ed25519Verify(unhex(key)).verify(unhex(sealed.getString("sig")), data.getBytes(StandardCharsets.UTF_8));
            return read(new JSONObject(data), builtIn());
        } catch (JSONException | GeneralSecurityException | IllegalArgumentException e) {
            throw new IOException("La lista de proyectos no es auténtica.", e);
        }
    }

    private static Catalog read(JSONObject json, Catalog fallback) throws JSONException {
        List<Project> projects = new ArrayList<>();
        Set<String> seen = new HashSet<>();
        JSONArray apps = json.getJSONArray("apps");
        for (int i = 0; i < apps.length(); i++) {
            Project project = Project.read(apps.getJSONObject(i));
            if (project == null || !seen.add(project.id)) continue;
            // Las primeras listas no decían nada de Android.
            boolean old = fallback != null && !json.has("phone") && project.id.equals("404hz");
            projects.add(old ? fallback.projects.get(0) : project);
        }
        Project self = json.has("phone") ? Project.read(json.getJSONObject("phone")) : null;
        if (fallback != null && (self == null || !self.onPhone())) self = fallback.self;
        return new Catalog(json.getLong("serial"), projects, self);
    }

    private static File saved(File folder) {
        return new File(folder, "catalogo.json");
    }

    private static byte[] download(String place) throws IOException {
        HttpsURLConnection connection = (HttpsURLConnection) new URL(place).openConnection();
        connection.setUseCaches(false);
        connection.setConnectTimeout(8000);
        connection.setReadTimeout(12000);
        try {
            if (connection.getResponseCode() != 200) throw new IOException("La lista de proyectos no está disponible.");
            try (InputStream input = connection.getInputStream()) {
                return readAll(input, LIMIT);
            }
        } finally {
            connection.disconnect();
        }
    }

    static byte[] readAll(InputStream input, int limit) throws IOException {
        ByteArrayOutputStream body = new ByteArrayOutputStream();
        byte[] buffer = new byte[8192];
        int count;
        while ((count = input.read(buffer)) != -1) {
            if (body.size() + count > limit) throw new IOException("La respuesta es demasiado grande.");
            body.write(buffer, 0, count);
        }
        return body.toByteArray();
    }

    static byte[] unhex(String text) {
        if (!text.matches("([0-9a-fA-F]{2})*")) throw new IllegalArgumentException();
        byte[] out = new byte[text.length() / 2];
        for (int i = 0; i < out.length; i++) out[i] = (byte) Integer.parseInt(text.substring(i * 2, i * 2 + 2), 16);
        return out;
    }
}
