package fr.famille.cadre;

import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.view.View;

/** Affiche une image plein écran et fond vers la suivante. */
class Toile extends View {
    private Bitmap avant, apres;
    private float fondu = 1;
    private ValueAnimator animation;
    private final Paint peinture = new Paint();
    Runnable tailleChangee;

    Toile(Context c) { super(c); setBackgroundColor(Color.BLACK); }

    void montrer(Bitmap b) {
        if (animation != null) animation.cancel();
        avant = apres; apres = b; fondu = 0;
        animation = ValueAnimator.ofFloat(0, 1).setDuration(900);
        animation.addUpdateListener(new ValueAnimator.AnimatorUpdateListener() {
            @Override public void onAnimationUpdate(ValueAnimator a) {
                fondu = (Float) a.getAnimatedValue();
                if (fondu >= 1) avant = null;
                invalidate();
            }
        });
        animation.start();
    }

    @Override protected void onDraw(Canvas c) {
        dessiner(c, avant, 255);
        dessiner(c, apres, Math.round(255 * fondu));
    }

    private void dessiner(Canvas c, Bitmap b, int alpha) {
        if (b == null) return;
        peinture.setAlpha(alpha);
        c.drawBitmap(b, 0, 0, peinture);
    }

    @Override protected void onSizeChanged(int l, int h, int al, int ah) {
        if (tailleChangee != null && l > 0 && h > 0) post(tailleChangee);
    }
}
