package app.hz404.launcher;

import static org.junit.Assert.*;

import com.google.crypto.tink.subtle.Ed25519Sign;

import org.json.JSONObject;
import org.junit.Test;

import java.io.IOException;
import java.nio.charset.StandardCharsets;

public class CatalogTest {
    private final Ed25519Sign.KeyPair pair;
    public CatalogTest() throws Exception { pair = Ed25519Sign.KeyPair.newKeyPair(); }
    private String key() { return hex(pair.getPublicKey()); }
    private static String hex(byte[] b) { StringBuilder s = new StringBuilder(); for (byte x : b) s.append(String.format("%02x", x)); return s.toString(); }
    private byte[] seal(String data, String shown) throws Exception {
        byte[] sig = new Ed25519Sign(pair.getPrivateKey()).sign(data.getBytes(StandardCharsets.UTF_8));
        return new JSONObject().put("data", shown).put("sig", hex(sig)).toString().getBytes(StandardCharsets.UTF_8);
    }
    private static String app(String id, String repo, String signer) {
        return "{\"id\":\"" + id + "\",\"name\":\"Otra App\",\"about\":\"x\",\"repo\":\"" + repo + "\",\"color\":\"8fb8f0\",\"android\":{\"package\":\"app.otra\",\"signer\":\"" + signer + "\",\"tag\":\"android\",\"prefix\":\"otra-\"}}";
    }

    @Test public void readsOnlyGoodProjects() throws Exception {
        String repo = "https://github.com/IviOlivos18/otra"; String good = "ab".repeat(32);
        String data = "{\"serial\":7,\"apps\":[" + app("otra", repo, good) + "," + app("otra", repo, good) + "," + app("../x", repo, good) + "," + app("mala", "http://malo", good) + "," + app("sinfirma", repo, "zz") + "]}";
        Catalog c = Catalog.open(seal(data, data), key());
        assertEquals(7, c.serial); assertEquals(2, c.projects.size()); assertTrue(c.projects.get(0).onPhone()); assertFalse(c.projects.get(1).onPhone());
        assertEquals("Otr", c.projects.get(0).mark()); assertEquals("app.hz404.launcher", c.self.packageName);
        assertThrows(IOException.class, () -> Catalog.open(seal(data, data.replace("Otra", "Mala")), key()));
        assertThrows(IOException.class, () -> Catalog.open(seal(data, data), Catalog.KEY));
        assertThrows(IOException.class, () -> Catalog.open("hola".getBytes(), key()));
    }
    /** La lista publicada de verdad, firmada por helloscript de escritorio. */
    @Test public void opensThePublishedList() throws Exception {
        Catalog c = Catalog.open(getClass().getResourceAsStream("/catalogo.json").readAllBytes(), Catalog.KEY);
        assertEquals("404hz", c.projects.get(0).id); assertEquals("app.hz404.mobile", c.projects.get(0).packageName); assertEquals("404", c.projects.get(0).mark());
    }
    @Test public void searchesByNameAndAbout() throws Exception {
        Project p = Project.read(new JSONObject("{\"id\":\"a\",\"name\":\"404 Hz\",\"about\":\"Tu cabina de Música\",\"repo\":\"https://github.com/IviOlivos18/a\",\"color\":\"8fb8f0\"}"));
        for (String q : new String[] {"", "  ", "404", " HZ ", "musica", "MÚSICA", "cabina 404"}) assertTrue(q, p.matches(q));
        for (String q : new String[] {"otra", "404 otra"}) assertFalse(q, p.matches(q));
    }
}
