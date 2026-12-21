package fr.famille.cadre;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.DialogInterface;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.ResolveInfo;
import android.graphics.Bitmap;
import android.graphics.Color;
import android.os.Bundle;
import android.os.Handler;
import android.os.HandlerThread;
import android.provider.Settings;
import android.text.InputType;
import android.util.Log;
import android.view.GestureDetector;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowManager;
import android.widget.Button;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;
import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.security.KeyStore;
import java.security.cert.Certificate;
import java.security.cert.CertificateFactory;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.Collections;
import java.util.LinkedList;
import java.util.List;
import javax.net.ssl.SSLContext;
import javax.net.ssl.SSLSocketFactory;
import javax.net.ssl.TrustManagerFactory;

public class Diaporama extends Activity {
    private static final String SCRIPT =
        "https://script.google.com/macros/s/AKfycbzTHteUt-ySMeFfF6cSjtezsFGRLL74vPK69zPfIJMLGY28WP-L6TJqHoEcjVtW7gdcSQ/exec";
    private static final long RELEVE = 15 * 60000, REESSAI = 60000;
    private static final int[] DUREES = { 5, 10, 20, 30, 60, 300 };

    private final Handler ecran = new Handler();
    private Handler dessin, reseau;
    private SharedPreferences reglages;
    private Album album;
    private SSLSocketFactory tls;
    private FrameLayout racine;
    private Toile toile;
    private TextView message;
    private View saisie, nuit;
    private boolean visible, releveEnCours;
    private String etat = "Pas encore de mise à jour";

    // Les nouvelles photos passent devant, puis tout l'album défile dans le désordre.
    private final LinkedList<String> file = new LinkedList<String>();
    private final ArrayList<String> passees = new ArrayList<String>();
    private int position = -1;
    private int demande;

    private final Runnable avancer = new Runnable() { @Override public void run() { aller(1); } };
    private final Runnable relever = new Runnable() { @Override public void run() { releve(); } };
    private final Runnable horloge = new Runnable() { @Override public void run() {
        appliquerNuit(); ecran.postDelayed(this, 60000);
    } };

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON
            | WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED
            | WindowManager.LayoutParams.FLAG_DISMISS_KEYGUARD
            | WindowManager.LayoutParams.FLAG_TURN_SCREEN_ON);
        reglages = getSharedPreferences("cadre", MODE_PRIVATE);
        album = new Album(new File(getFilesDir(), "album"), new Images());
        HandlerThread d = new HandlerThread("dessin"); d.start(); dessin = new Handler(d.getLooper());
        HandlerThread r = new HandlerThread("reseau"); r.start(); reseau = new Handler(r.getLooper());

        racine = new FrameLayout(this);
        toile = new Toile(this);
        toile.tailleChangee = new Runnable() { @Override public void run() { if (saisie == null) aller(position < 0 ? 1 : 0); } };
        racine.addView(toile);
        message = new TextView(this);
        message.setTextColor(Color.WHITE);
        message.setTextSize(24);
        message.setGravity(Gravity.CENTER);
        message.setPadding(dp(32), dp(32), dp(32), dp(32));
        racine.addView(message);
        nuit = new View(this);
        nuit.setBackgroundColor(Color.BLACK);
        nuit.setVisibility(View.GONE);
        racine.addView(nuit);
        setContentView(racine);

        final GestureDetector gestes = new GestureDetector(this, new GestureDetector.SimpleOnGestureListener() {
            @Override public boolean onDown(MotionEvent e) { return true; }
            @Override public boolean onSingleTapUp(MotionEvent e) { menu(); return true; }
            @Override public boolean onFling(MotionEvent a, MotionEvent z, float vx, float vy) {
                if (Math.abs(vx) > Math.abs(vy)) aller(vx < 0 ? 1 : -1);
                return true;
            }
        });
        toile.setOnTouchListener(new View.OnTouchListener() {
            @Override public boolean onTouch(View v, MotionEvent e) { return gestes.onTouchEvent(e); }
        });
        nuit.setOnClickListener(new View.OnClickListener() { @Override public void onClick(View v) { menu(); } });
        if (cle().length() == 0) demanderCode("");
    }

    @Override protected void onResume() {
        super.onResume();
        visible = true;
        horloge.run();
        if (cle().length() > 0) { programmer(); releve(); }
    }

    @Override protected void onPause() {
        super.onPause();
        visible = false;
        ecran.removeCallbacks(avancer); ecran.removeCallbacks(relever); ecran.removeCallbacks(horloge);
    }

    @Override protected void onDestroy() {
        super.onDestroy();
        dessin.getLooper().quit(); reseau.getLooper().quit();
    }

    @Override public void onBackPressed() { if (saisie == null) menu(); }

    @Override public void onWindowFocusChanged(boolean f) {
        if (f) racine.setSystemUiVisibility(View.SYSTEM_UI_FLAG_LAYOUT_STABLE | View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION
            | View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN | View.SYSTEM_UI_FLAG_HIDE_NAVIGATION
            | View.SYSTEM_UI_FLAG_FULLSCREEN | View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY);
    }

    // ---- Défilement

    private void programmer() {
        ecran.removeCallbacks(avancer);
        if (visible) ecran.postDelayed(avancer, reglages.getInt("duree", 10) * 1000L);
    }

    /** 1 : suivante, -1 : précédente, 0 : redessiner la même. */
    private void aller(int sens) {
        programmer();
        final int l = toile.getWidth(), h = toile.getHeight();
        if (l == 0 || h == 0) return;
        List<String> toutes = album.photos();
        message.setText(toutes.isEmpty() && saisie == null ? "En attente des premières photos\n\n" + etat : "");
        if (toutes.isEmpty()) return;
        if (sens < 0 && position > 0) position--;
        else if (sens > 0) {
            if (position < passees.size() - 1) position++;
            else {
                String id = null;
                while (id == null) {
                    if (file.isEmpty()) {
                        file.addAll(toutes);
                        Collections.shuffle(file);
                        if (file.size() > 1 && position >= 0 && file.getFirst().equals(passees.get(position)))
                            file.addLast(file.removeFirst());
                    }
                    id = file.removeFirst();
                    if (!toutes.contains(id)) id = null;
                }
                passees.add(id);
                if (passees.size() > 50) passees.remove(0);
                position = passees.size() - 1;
            }
        }
        if (position < 0) return;
        final String id = passees.get(position);
        final int numero = ++demande;
        dessin.post(new Runnable() { @Override public void run() {
            Bitmap b = null;
            try {
                b = Images.composer(album.fichier(id), l, h, Album.legende(album.nom(id)), getResources().getDisplayMetrics().density);
            } catch (Throwable e) { Log.w("Cadre", "Photo ignorée", e); }
            final Bitmap image = b;
            if (image != null) ecran.post(new Runnable() { @Override public void run() {
                if (numero == demande) toile.montrer(image);
            } });
        } });
    }

    // ---- Mise à jour depuis l'album

    private void releve() {
        ecran.removeCallbacks(relever);
        if (releveEnCours || cle().length() == 0) return;
        releveEnCours = true;
        final String cle = cle();
        reseau.post(new Runnable() { @Override public void run() {
            boolean refuse = false, reussi = false;
            String e;
            try {
                if (tls == null) tls = tls();
                int rates = album.synchroniser(new Service(SCRIPT, cle, tls), new Album.Suivi() {
                    @Override public void nouvelle(final String id) {
                        ecran.post(new Runnable() { @Override public void run() {
                            file.remove(id); file.addFirst(id);
                            if (position < 0) aller(1);
                        } });
                    }
                });
                reussi = true;
                e = "À jour à " + android.text.format.DateFormat.format("HH:mm", new java.util.Date())
                    + (rates > 0 ? ", " + rates + " photo(s) non récupérée(s)" : "");
            } catch (Service.Refus x) {
                refuse = "CODE_INVALIDE".equals(x.getMessage());
                e = "L'album a refusé : " + x.getMessage();
            } catch (javax.net.ssl.SSLException x) {
                e = "Connexion refusée : vérifiez la date et l'heure du cadre";
            } catch (IOException x) {
                e = "Album injoignable : vérifiez le Wi-Fi";
            } catch (Throwable x) {
                e = "Mise à jour impossible (" + x.getClass().getSimpleName() + ")";
            }
            Log.i("Cadre", e);
            final String fin = e; final boolean code = refuse, ok = reussi;
            ecran.post(new Runnable() { @Override public void run() {
                releveEnCours = false;
                etat = fin;
                if (code && cle.equals(cle())) { demanderCode("Ce code n'est pas le bon."); return; }
                if (album.photos().isEmpty()) aller(1);
                if (visible) ecran.postDelayed(relever, ok ? RELEVE : REESSAI);
            } });
        } });
    }

    /** Racines du cadre + celles de Google, absentes d'Android 8 et nécessaires après janvier 2028. */
    private SSLSocketFactory tls() throws Exception {
        KeyStore k = KeyStore.getInstance(KeyStore.getDefaultType());
        k.load(null, null);
        int n = 0;
        KeyStore systeme = KeyStore.getInstance("AndroidCAStore");
        systeme.load(null, null);
        for (String a : Collections.list(systeme.aliases())) k.setCertificateEntry("s" + n++, systeme.getCertificate(a));
        InputStream s = getAssets().open("racines.pem");
        try {
            for (Certificate c : CertificateFactory.getInstance("X.509").generateCertificates(s)) k.setCertificateEntry("g" + n++, c);
        } finally { s.close(); }
        TrustManagerFactory t = TrustManagerFactory.getInstance(TrustManagerFactory.getDefaultAlgorithm());
        t.init(k);
        SSLContext x = SSLContext.getInstance("TLS");
        x.init(null, t.getTrustManagers(), null);
        return x.getSocketFactory();
    }

    // ---- Code du cadre

    private String cle() { return reglages.getString("cle", ""); }

    private void demanderCode(String erreur) {
        if (saisie != null) racine.removeView(saisie);
        ecran.removeCallbacks(avancer);
        message.setText("");
        LinearLayout f = new LinearLayout(this);
        f.setOrientation(LinearLayout.VERTICAL);
        f.setGravity(Gravity.CENTER_HORIZONTAL);
        f.setBackgroundColor(0xFF1D5C6B);
        f.setClickable(true);
        f.setPadding(dp(32), dp(40), dp(32), dp(16));
        f.addView(texte("Photos de famille", 34));
        f.addView(texte("Entrez le code du cadre.", 20));
        final EditText code = new EditText(this);
        code.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_CAP_CHARACTERS | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
        code.setImeOptions(android.view.inputmethod.EditorInfo.IME_FLAG_NO_EXTRACT_UI | android.view.inputmethod.EditorInfo.IME_ACTION_DONE);
        code.setSingleLine(true);
        code.setTextSize(28);
        code.setTextColor(Color.WHITE);
        code.setGravity(Gravity.CENTER);
        code.setContentDescription("Code du cadre");
        f.addView(code, new LinearLayout.LayoutParams(dp(360), ViewGroup.LayoutParams.WRAP_CONTENT));
        if (erreur.length() > 0) f.addView(texte(erreur, 18));
        LinearLayout boutons = new LinearLayout(this);
        boutons.setGravity(Gravity.CENTER);
        f.addView(boutons);
        Button wifi = new Button(this);
        wifi.setText("Régler le Wi-Fi"); wifi.setAllCaps(false); wifi.setTextSize(18);
        wifi.setOnClickListener(new View.OnClickListener() { @Override public void onClick(View v) {
            startActivity(new Intent(Settings.ACTION_WIFI_SETTINGS));
        } });
        boutons.addView(wifi);
        Button ok = new Button(this);
        ok.setText("Afficher les photos"); ok.setAllCaps(false); ok.setTextSize(18);
        ok.setOnClickListener(new View.OnClickListener() { @Override public void onClick(View v) {
            String c = code.getText().toString().toUpperCase().replaceAll("[^A-Z0-9]", "");
            if (c.length() == 0) return;
            reglages.edit().putString("cle", c).apply();
            ((android.view.inputmethod.InputMethodManager) getSystemService(INPUT_METHOD_SERVICE))
                .hideSoftInputFromWindow(code.getWindowToken(), 0);
            racine.removeView(saisie);
            saisie = null;
            etat = "Connexion à l'album…";
            aller(1);
            releve();
        } });
        boutons.addView(ok);
        saisie = f;
        racine.addView(f);
    }

    private TextView texte(String t, int taille) {
        TextView v = new TextView(this);
        v.setText(t); v.setTextSize(taille); v.setTextColor(Color.WHITE);
        v.setGravity(Gravity.CENTER);
        v.setPadding(0, 0, 0, dp(12));
        return v;
    }

    // ---- Menu et réglages

    private void menu() {
        final boolean n = reglages.getBoolean("nuit", false);
        final String[] choix = { "Mettre à jour maintenant", "Durée de chaque photo : " + duree(reglages.getInt("duree", 10)),
            "Écran noir de 22 h à 7 h : " + (n ? "oui" : "non"), "Changer le code du cadre", "Wi-Fi",
            "Paramètres d'Android", "Bureau d'Android" };
        new AlertDialog.Builder(this).setTitle(album.photos().size() + " photos. " + etat)
            .setItems(choix, new DialogInterface.OnClickListener() { @Override public void onClick(DialogInterface d, int i) {
                switch (i) {
                    case 0: etat = "Mise à jour en cours…"; releve(); break;
                    case 1: choisirDuree(); break;
                    case 2: reglages.edit().putBoolean("nuit", !n).apply(); appliquerNuit(); break;
                    case 3: demanderCode(""); break;
                    case 4: startActivity(new Intent(Settings.ACTION_WIFI_SETTINGS)); break;
                    case 5: startActivity(new Intent(Settings.ACTION_SETTINGS)); break;
                    case 6: bureau(); break;
                }
            } }).setNegativeButton("Fermer", null).show();
    }

    private static String duree(int s) { return s < 60 ? s + " secondes" : s == 60 ? "1 minute" : s / 60 + " minutes"; }

    private void choisirDuree() {
        String[] t = new String[DUREES.length];
        for (int i = 0; i < t.length; i++) t[i] = duree(DUREES[i]);
        new AlertDialog.Builder(this).setTitle("Durée de chaque photo")
            .setItems(t, new DialogInterface.OnClickListener() { @Override public void onClick(DialogInterface d, int i) {
                reglages.edit().putInt("duree", DUREES[i]).apply();
                programmer();
            } }).show();
    }

    private void bureau() {
        Intent accueil = new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME);
        final List<ResolveInfo> autres = new ArrayList<ResolveInfo>();
        for (ResolveInfo r : getPackageManager().queryIntentActivities(accueil, 0))
            if (!r.activityInfo.packageName.equals(getPackageName())) autres.add(r);
        String[] noms = new String[autres.size()];
        for (int i = 0; i < noms.length; i++) noms[i] = autres.get(i).loadLabel(getPackageManager()).toString();
        new AlertDialog.Builder(this).setTitle("Ouvrir le bureau")
            .setItems(noms, new DialogInterface.OnClickListener() { @Override public void onClick(DialogInterface d, int i) {
                android.content.pm.ActivityInfo a = autres.get(i).activityInfo;
                try {
                    startActivity(new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME)
                        .setClassName(a.packageName, a.name).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
                } catch (RuntimeException e) { startActivity(new Intent(Settings.ACTION_SETTINGS)); }
            } }).show();
    }

    private void appliquerNuit() {
        int h = Calendar.getInstance().get(Calendar.HOUR_OF_DAY);
        boolean noir = reglages.getBoolean("nuit", false) && (h >= 22 || h < 7);
        nuit.setVisibility(noir ? View.VISIBLE : View.GONE);
        WindowManager.LayoutParams p = getWindow().getAttributes();
        p.screenBrightness = noir ? 0.01f : WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_NONE;
        getWindow().setAttributes(p);
    }

    private int dp(int v) { return Math.round(v * getResources().getDisplayMetrics().density); }
}
