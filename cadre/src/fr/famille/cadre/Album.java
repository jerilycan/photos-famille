package fr.famille.cadre;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Properties;
import java.util.Set;

/** Copie de l'album gardée sur le cadre : les photos défilent même sans Wi-Fi. */
class Album {
    interface Reducteur { void enregistrer(byte[] photo, File cible) throws Exception; }
    interface Suivi { void nouvelle(String id); }

    private final File dossier;
    private final Reducteur reducteur;
    private final Map<String, String> noms = new HashMap<String, String>();
    private final Set<String> illisibles = new HashSet<String>();

    Album(File dossier, Reducteur reducteur) {
        this.dossier = dossier; this.reducteur = reducteur;
        dossier.mkdirs();
        try {
            Properties p = new Properties();
            FileInputStream s = new FileInputStream(new File(dossier, "noms"));
            try { p.load(s); } finally { s.close(); }
            for (String id : p.stringPropertyNames()) noms.put(id, p.getProperty(id));
        } catch (IOException e) { /* premier démarrage */ }
    }

    File fichier(String id) { return new File(dossier, id + ".jpg"); }
    synchronized String nom(String id) { return noms.get(id); }

    synchronized List<String> photos() {
        List<String> r = new ArrayList<String>();
        for (String id : noms.keySet()) if (fichier(id).isFile()) r.add(id);
        Collections.sort(r);
        return r;
    }

    /** Rend le nombre de photos qui n'ont pas pu être récupérées. */
    int synchroniser(Service service, Suivi suivi) throws Exception {
        Map<String, String> distantes = service.lister();
        for (String id : photos()) if (!distantes.containsKey(id)) {
            fichier(id).delete();
            synchronized (this) { noms.remove(id); }
        }
        int rates = 0;
        for (Map.Entry<String, String> p : distantes.entrySet()) {
            String id = p.getKey();
            if (!id.matches("[A-Za-z0-9_-]+") || illisibles.contains(id)) continue;
            if (!fichier(id).isFile()) {
                File tmp = new File(dossier, "en-cours");
                byte[] octets;
                try { octets = service.lire(id); }
                catch (Service.Refus e) {
                    if ("CODE_INVALIDE".equals(e.getMessage())) throw e;
                    rates++; continue;
                }
                try {
                    reducteur.enregistrer(octets, tmp);
                    if (!tmp.renameTo(fichier(id))) throw new IOException("Mémoire pleine ?");
                } catch (IOException e) { tmp.delete(); throw e; }
                catch (Throwable e) { tmp.delete(); illisibles.add(id); rates++; continue; }
                synchronized (this) { noms.put(id, p.getValue()); }
                garderNoms();
                suivi.nouvelle(id);
            } else synchronized (this) { noms.put(id, p.getValue()); }
        }
        garderNoms();
        return rates;
    }

    private synchronized void garderNoms() throws IOException {
        Properties p = new Properties();
        p.putAll(noms);
        File tmp = new File(dossier, "noms.tmp");
        FileOutputStream s = new FileOutputStream(tmp);
        try { p.store(s, null); } finally { s.close(); }
        if (!tmp.renameTo(new File(dossier, "noms"))) throw new IOException("Mémoire pleine ?");
    }

    private static final String[] MOIS = { "janvier", "février", "mars", "avril", "mai", "juin", "juillet",
        "août", "septembre", "octobre", "novembre", "décembre" };

    /** "2026-12-09_18-44-37_Jeremy_7833b6.jpg" -> "Jeremy, 9 décembre 2026". */
    static String legende(String nom) {
        if (nom == null) return "";
        java.util.regex.Matcher m = java.util.regex.Pattern.compile(
            "(\\d{4})-(\\d\\d)-(\\d\\d)_[\\d-]+_(.+)_[0-9a-f]{6}\\.jpg").matcher(nom);
        if (!m.matches()) return "";
        int mois = Integer.parseInt(m.group(2)), jour = Integer.parseInt(m.group(3));
        if (mois < 1 || mois > 12) return "";
        return m.group(4) + ", " + (jour == 1 ? "1er" : "" + jour) + " " + MOIS[mois - 1] + " " + m.group(1);
    }
}
