package com.handheld.reader;

import android.os.Build;
import android.util.DisplayMetrics;
import android.view.View;
import java.util.Locale;

/** Lower pixels per upper pixel for the same physical length. */
final class PanelScale {
    static float ratio(MainActivity owner,View lower) {
        DisplayMetrics top=owner.getResources().getDisplayMetrics();
        DisplayMetrics bottom=lower.getResources().getDisplayMetrics();
        String model=(Build.MODEL+" "+Build.DEVICE).toLowerCase(Locale.ROOT).replace(" ","");
        // Firmware may report the logical density on both panels. Use diagonal
        // measurements only for the corresponding pair of native resolutions.
        if (matches(top,1920,1080)) {
            if (model.contains("pocketduo") && matches(bottom,1280,960)) return relativePpi(5.5,4.5,1280,960);
            if (model.contains("thor") && matches(bottom,1240,1080)) return relativePpi(6,3.92,1240,1080);
            if (model.contains("pocketds") && matches(bottom,1024,768)) return relativePpi(7,5,1024,768);
        }
        float ratio=ppi(bottom)/ppi(top);
        return ratio>=.5f && ratio<=2 ? ratio : 1f;
    }

    private static boolean matches(DisplayMetrics metrics,int w,int h) {
        return (metrics.widthPixels==w && metrics.heightPixels==h)
                || (metrics.heightPixels==w && metrics.widthPixels==h);
    }

    private static float relativePpi(double top,double bottom,int w,int h) {
        return (float)(Math.hypot(w,h)*top/(Math.hypot(1920,1080)*bottom));
    }

    private static float ppi(DisplayMetrics metrics) {
        float physical=(metrics.xdpi+metrics.ydpi)/2;
        return physical>=100 && physical<=800 ? physical : metrics.densityDpi;
    }
}
