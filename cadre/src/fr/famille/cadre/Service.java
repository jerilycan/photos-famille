package fr.famille.cadre;

import android.util.Base64;
import org.json.JSONArray;
import org.json.JSONObject;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.util.LinkedHashMap;
import java.util.Map;
import javax.net.ssl.HttpsURLConnection;
import javax.net.ssl.SSLSocketFactory;

/** Parle au script Google qui garde l'album. */
class Service {
    static class Refus extends IOException { Refus(String m) { super(m); } }

    private final String adresse, cle;
    private final SSLSocketFactory tls;

    Service(String adresse, String cle, SSLSocketFactory tls) {
        this.adresse = adresse; this.cle = cle; this.tls = tls;
    }

    /** Identifiant -> nom de fichier. */
    Map<String, String> lister() throws Exception {
        JSONArray t = (JSONArray) appeler("listerPhotos", new JSONObject().put("cle", cle));
        Map<String, String> r = new LinkedHashMap<String, String>();
        for (int i = 0; i < t.length(); i++) {
            JSONObject o = t.getJSONObject(i);
            r.put(o.getString("id"), o.getString("nom"));
        }
        return r;
    }

    byte[] lire(String id) throws Exception {
        return Base64.decode((String) appeler("lirePhoto", new JSONObject().put("cle", cle).put("id", id)), Base64.DEFAULT);
    }

    private Object appeler(String fonction, JSONObject argument) throws Exception {
        byte[] corps = new JSONObject().put("fonction", fonction).put("argument", argument).toString().getBytes("UTF-8");
        HttpURLConnection c = ouvrir(adresse);
        try {
            c.setRequestMethod("POST");
            c.setDoOutput(true);
            c.setRequestProperty("Content-Type", "text/plain;charset=utf-8");
            c.setFixedLengthStreamingMode(corps.length);
            OutputStream s = c.getOutputStream();
            s.write(corps); s.close();
            // Apps Script répond par une redirection, à lire avec GET.
            for (int i = 0; i < 5 && c.getResponseCode() / 100 == 3; i++) {
                URL suite = new URL(c.getURL(), c.getHeaderField("Location"));
                c.disconnect();
                c = ouvrir(suite.toString());
            }
            if (c.getResponseCode() != 200) throw new IOException("Réponse " + c.getResponseCode());
            String texte = new String(tout(c.getInputStream()), "UTF-8");
            if (!texte.startsWith("{")) throw new IOException("Réponse inattendue");
            JSONObject r = new JSONObject(texte);
            if (r.has("erreur")) throw new Refus(r.getString("erreur"));
            return r.get("valeur");
        } finally { c.disconnect(); }
    }

    private HttpURLConnection ouvrir(String url) throws IOException {
        HttpURLConnection c = (HttpURLConnection) new URL(url).openConnection();
        if (tls != null && c instanceof HttpsURLConnection) ((HttpsURLConnection) c).setSSLSocketFactory(tls);
        c.setInstanceFollowRedirects(false);
        c.setConnectTimeout(20000);
        c.setReadTimeout(90000);
        return c;
    }

    private static byte[] tout(InputStream s) throws IOException {
        ByteArrayOutputStream o = new ByteArrayOutputStream();
        byte[] b = new byte[32768];
        for (int n; (n = s.read(b)) > 0; ) o.write(b, 0, n);
        return o.toByteArray();
    }
}
