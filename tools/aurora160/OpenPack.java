package ru.kaistudio.aurora;

import android.app.Activity;
import android.content.Intent;
import android.os.Bundle;
import android.widget.Toast;

/** No permissions or background components. Only open a fixed preview destination. */
public final class OpenPack extends Activity {
    @Override public void onCreate(Bundle saved) {
        super.onCreate(saved);
        if (!open("com.novalauncher.THEME","com.kaiserdev.geminitrigger")
                && !open("com.bbk.launcher2.action.ICON_SETTINGS_ACTIVITY","com.bbk.launcher2")) {
            Toast.makeText(this,"Выберите "+getApplicationInfo().loadLabel(getPackageManager())+" в настройках значков рабочего стола.",Toast.LENGTH_LONG).show();
        }
        finish();
    }

    private boolean open(String action,String pkg) {
        try {
            startActivity(new Intent(action).setPackage(pkg).putExtra("studio_pack", getPackageName()));
            return true;
        } catch (RuntimeException unavailable) { return false; }
    }
}
