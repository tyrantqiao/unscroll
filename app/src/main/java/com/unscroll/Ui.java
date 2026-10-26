package com.unscroll;

import android.content.Context;
import android.content.res.ColorStateList;
import android.content.res.Configuration;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.view.View;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.TextView;

/** Small shared visual system for the native screens and accessibility overlays. */
final class Ui {
    final Context context;
    final int background, surface, ink, muted, accent, soft, outline;

    Ui(Context context) {
        this.context = context;
        boolean dark = (context.getResources().getConfiguration().uiMode
                & Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES;
        background = dark ? 0xff111b17 : 0xfff5f7f2;
        surface = dark ? 0xff1c2922 : 0xffffffff;
        ink = dark ? 0xffedf4ec : 0xff203d30;
        muted = dark ? 0xffafc2b4 : 0xff5c6e62;
        accent = dark ? 0xffa5d9b6 : 0xff285d43;
        soft = dark ? 0xff2b4334 : 0xffe7f0e5;
        outline = dark ? 0xff3b5042 : 0xffd8e1d6;
    }

    int dp(int value) { return Math.round(value * context.getResources().getDisplayMetrics().density); }

    GradientDrawable shape(int color, int radius) {
        GradientDrawable drawable = new GradientDrawable();
        drawable.setColor(color);
        drawable.setCornerRadius(dp(radius));
        return drawable;
    }

    LinearLayout column() {
        LinearLayout layout = new LinearLayout(context);
        layout.setOrientation(LinearLayout.VERTICAL);
        return layout;
    }

    LinearLayout card(LinearLayout parent) {
        LinearLayout card = column();
        card.setPadding(dp(20), dp(16), dp(20), dp(16));
        card.setBackground(shape(surface, 22));
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(-1, -2);
        params.bottomMargin = dp(14);
        parent.addView(card, params);
        return card;
    }

    TextView text(LinearLayout parent, String value, int size) {
        TextView view = new TextView(context);
        view.setText(value);
        view.setTextSize(size);
        view.setTextColor(size >= 20 ? ink : muted);
        view.setPadding(0, dp(6), 0, dp(6));
        view.setLineSpacing(dp(3), 1);
        if (size >= 20) {
            view.setTypeface(null, Typeface.BOLD);
            view.setAccessibilityHeading(true);
        }
        parent.addView(view);
        return view;
    }

    Button button(LinearLayout parent, String label, boolean primary, Runnable action) {
        Button button = new Button(context);
        button.setText(label);
        button.setTextSize(14);
        button.setAllCaps(false);
        button.setTextColor(primary ? background : accent);
        button.setMinHeight(dp(48));
        button.setMinimumHeight(dp(48));
        button.setPadding(dp(16), dp(10), dp(16), dp(10));
        button.setBackground(new RippleDrawable(ColorStateList.valueOf(outline),
                shape(primary ? accent : soft, 14), null));
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(-1, -2);
        params.topMargin = dp(8);
        params.bottomMargin = dp(4);
        parent.addView(button, params);
        button.setOnClickListener(v -> action.run());
        return button;
    }

    void tint(android.widget.ProgressBar bar) {
        bar.setProgressTintList(ColorStateList.valueOf(accent));
        bar.setProgressBackgroundTintList(ColorStateList.valueOf(soft));
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(-1, dp(8));
        params.topMargin = dp(8);
        params.bottomMargin = dp(8);
        bar.setLayoutParams(params);
        bar.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
    }
}
