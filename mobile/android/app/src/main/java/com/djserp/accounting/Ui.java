package com.djserp.accounting;

import android.content.Context;
import android.os.Build;
import android.view.View;
import android.view.WindowInsets;

final class Ui {
    static final int CANVAS = 0xFF09090B;
    static final int GOLD = 0xFFFACC15;
    static final int INK = 0xFFF4F4F5;
    static final int MUTED = 0xFFA1A1AA;

    private Ui() {}

    static int dp(Context context, int value) {
        return Math.round(value * context.getResources().getDisplayMetrics().density);
    }

    /** Android 15 draws apps edge to edge; pad the root so content stays clear of the status bar and keyboard. */
    static void padForSystemBars(View root) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) {
            root.setFitsSystemWindows(true);
            return;
        }
        root.setOnApplyWindowInsetsListener((view, insets) -> {
            android.graphics.Insets bars = insets.getInsets(WindowInsets.Type.systemBars() | WindowInsets.Type.ime());
            view.setPadding(bars.left, bars.top, bars.right, bars.bottom);
            return WindowInsets.CONSUMED;
        });
    }
}
