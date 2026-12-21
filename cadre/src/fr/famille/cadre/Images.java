package fr.famille.cadre;

import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.media.ExifInterface;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;

class Images implements Album.Reducteur {
    private static final int COTE = 1280; // taille de l'écran : le cadre est lent, inutile de garder plus
    private static final Paint LISSE = new Paint(Paint.FILTER_BITMAP_FLAG | Paint.DITHER_FLAG);

    /** Redresse et réduit la photo avant de la garder. */
    @Override public void enregistrer(byte[] octets, File cible) throws Exception {
        ecrire(cible, octets);
        int tourne = 0;
        try {
            switch (new ExifInterface(cible.getPath()).getAttributeInt(ExifInterface.TAG_ORIENTATION, 1)) {
                case 3: tourne = 180; break;
                case 6: tourne = 90; break;
                case 8: tourne = 270; break;
            }
        } catch (IOException e) { /* pas d'EXIF */ }
        BitmapFactory.Options o = new BitmapFactory.Options();
        o.inJustDecodeBounds = true;
        BitmapFactory.decodeByteArray(octets, 0, octets.length, o);
        int grand = Math.max(o.outWidth, o.outHeight);
        if (grand <= 0) throw new IllegalArgumentException("illisible");
        if (tourne == 0 && grand <= COTE) return;
        o.inJustDecodeBounds = false;
        o.inSampleSize = 1;
        while (grand / (o.inSampleSize * 2) >= COTE) o.inSampleSize *= 2;
        Bitmap b = BitmapFactory.decodeByteArray(octets, 0, octets.length, o);
        if (b == null) throw new IllegalArgumentException("illisible");
        Matrix m = new Matrix();
        float e = Math.min(1f, (float) COTE / Math.max(b.getWidth(), b.getHeight()));
        m.postScale(e, e);
        m.postRotate(tourne);
        Bitmap r = Bitmap.createBitmap(b, 0, 0, b.getWidth(), b.getHeight(), m, true);
        FileOutputStream s = new FileOutputStream(cible);
        try { if (!r.compress(Bitmap.CompressFormat.JPEG, 90, s)) throw new IOException("Mémoire pleine ?"); }
        finally { s.close(); if (r != b) r.recycle(); b.recycle(); }
    }

    private static void ecrire(File f, byte[] octets) throws IOException {
        FileOutputStream s = new FileOutputStream(f);
        try { s.write(octets); } finally { s.close(); }
    }

    /** Compose l'image plein écran : la photo entière, sur un fond flou tiré d'elle-même. */
    static Bitmap composer(File f, int l, int h, String legende, float densite) {
        BitmapFactory.Options o = new BitmapFactory.Options();
        o.inJustDecodeBounds = true;
        BitmapFactory.decodeFile(f.getPath(), o);
        if (o.outWidth <= 0) return null;
        o.inJustDecodeBounds = false;
        o.inSampleSize = 1;
        while (o.outWidth / (o.inSampleSize * 2) >= l && o.outHeight / (o.inSampleSize * 2) >= h) o.inSampleSize *= 2;
        Bitmap p = BitmapFactory.decodeFile(f.getPath(), o);
        if (p == null) return null;

        Bitmap r = Bitmap.createBitmap(l, h, Bitmap.Config.ARGB_8888);
        Canvas c = new Canvas(r);
        c.drawColor(Color.BLACK);
        float remplir = Math.max((float) l / p.getWidth(), (float) h / p.getHeight());
        float entier = Math.min((float) l / p.getWidth(), (float) h / p.getHeight());
        if (remplir / entier <= 1.1f) {
            poser(c, p, remplir, l, h); // presque le format de l'écran : on remplit
        } else {
            Bitmap petit = Bitmap.createBitmap(Math.max(1, l / 40), Math.max(1, h / 40), Bitmap.Config.ARGB_8888);
            Bitmap mini = Bitmap.createScaledBitmap(p, Math.max(1, p.getWidth() / 16), Math.max(1, p.getHeight() / 16), true);
            float e = Math.max((float) petit.getWidth() / mini.getWidth(), (float) petit.getHeight() / mini.getHeight());
            poser(new Canvas(petit), mini, e, petit.getWidth(), petit.getHeight());
            Bitmap moyen = Bitmap.createScaledBitmap(petit, l / 8, h / 8, true);
            c.drawBitmap(moyen, null, new RectF(0, 0, l, h), LISSE);
            c.drawColor(0x73000000);
            poser(c, p, entier, l, h);
        }
        p.recycle();
        if (legende.length() > 0) {
            Paint t = new Paint(Paint.ANTI_ALIAS_FLAG);
            t.setColor(Color.WHITE);
            t.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
            t.setTextSize(Math.min(l, h) / 32f);
            t.setShadowLayer(6 * densite, 0, densite, 0xE6000000);
            float marge = Math.min(l, h) / 28f;
            c.drawText(legende, marge, h - marge, t);
        }
        return r;
    }

    private static void poser(Canvas c, Bitmap b, float e, int l, int h) {
        float w = b.getWidth() * e, v = b.getHeight() * e;
        c.drawBitmap(b, null, new RectF((l - w) / 2, (h - v) / 2, (l + w) / 2, (h + v) / 2), LISSE);
    }
}
