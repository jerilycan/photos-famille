package fr.famille.cadre;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;

/** Relance le diaporama quand on rebranche le cadre. */
public class Demarrage extends BroadcastReceiver {
    @Override public void onReceive(Context c, Intent i) {
        if (!Intent.ACTION_BOOT_COMPLETED.equals(i.getAction())) return;
        c.startActivity(new Intent(c, Diaporama.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
    }
}
