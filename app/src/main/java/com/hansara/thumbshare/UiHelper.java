package com.hansara.thumbshare;

import android.content.Context;
import android.graphics.Color;
import android.graphics.drawable.GradientDrawable;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.TextView;

public class UiHelper {
    public static final int BG_PRIMARY = Color.parseColor("#121212");
    public static final int BG_SURFACE = Color.parseColor("#1C1C1C");
    public static final int BG_ELEVATED = Color.parseColor("#262626");
    public static final int BORDER_SUBTLE = Color.parseColor("#333333");
    public static final int TEXT_PRIMARY = Color.parseColor("#ECECEC");
    public static final int TEXT_SECONDARY = Color.parseColor("#9E9E9E");

    // Distinct visual colors for WhatsApp vs WhatsApp Business
    public static final int WA_GREEN = Color.parseColor("#25D366");
    public static final int WA_GREEN_BG = Color.parseColor("#163322");
    public static final int WA_BIZ_AMBER = Color.parseColor("#F59E0B");
    public static final int WA_BIZ_BG = Color.parseColor("#332611");

    public static final int DANGER_RED = Color.parseColor("#EF4444");

    public static final int[] ACCENT_PRESETS = new int[]{
            Color.parseColor("#0D9488"), // Teal (default)
            Color.parseColor("#10B981"), // Emerald
            Color.parseColor("#D97706"), // Amber
            Color.parseColor("#E11D48"), // Crimson
            Color.parseColor("#8B5CF6"), // Violet
            Color.parseColor("#A3A3A3")  // Neutral Silver
    };

    public static int dp(Context ctx, int dp) {
        return Math.round(TypedValue.applyDimension(
                TypedValue.COMPLEX_UNIT_DIP, dp, ctx.getResources().getDisplayMetrics()));
    }

    public static GradientDrawable roundRect(int fillColor, int radiusDp, int strokeColor, int strokeDp, Context ctx) {
        GradientDrawable d = new GradientDrawable();
        d.setShape(GradientDrawable.RECTANGLE);
        d.setColor(fillColor);
        d.setCornerRadius(dp(ctx, radiusDp));
        if (strokeDp > 0) {
            d.setStroke(dp(ctx, strokeDp), strokeColor);
        }
        return d;
    }

    public static GradientDrawable sheetBg(Context ctx, int fillColor, int radiusDp) {
        GradientDrawable d = new GradientDrawable();
        d.setShape(GradientDrawable.RECTANGLE);
        d.setColor(fillColor);
        float r = dp(ctx, radiusDp);
        d.setCornerRadii(new float[]{r, r, r, r, r, r, r, r});
        d.setStroke(dp(ctx, 1), BORDER_SUBTLE);
        return d;
    }

    public static GradientDrawable circle(int fillColor, int strokeColor, int strokeDp, Context ctx) {
        GradientDrawable d = new GradientDrawable();
        d.setShape(GradientDrawable.OVAL);
        d.setColor(fillColor);
        if (strokeDp > 0) {
            d.setStroke(dp(ctx, strokeDp), strokeColor);
        }
        return d;
    }

    public static TextView makeChipButton(Context ctx, String text, int bgColor, int textColor) {
        TextView tv = new TextView(ctx);
        tv.setText(text);
        tv.setTextColor(textColor);
        tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13);
        tv.setGravity(Gravity.CENTER);
        tv.setPadding(dp(ctx, 14), dp(ctx, 9), dp(ctx, 14), dp(ctx, 9));
        tv.setBackground(roundRect(bgColor, 18, BORDER_SUBTLE, 1, ctx));
        return tv;
    }

    public static TextView makeWaAppBadge(Context ctx, boolean isBusiness) {
        TextView badge = new TextView(ctx);
        badge.setText(isBusiness ? "WA BIZ" : "WA");
        badge.setTextColor(Color.parseColor("#121212"));
        badge.setTextSize(TypedValue.COMPLEX_UNIT_SP, 9);
        badge.setGravity(Gravity.CENTER);
        badge.setPadding(dp(ctx, 6), dp(ctx, 2), dp(ctx, 6), dp(ctx, 2));
        badge.setBackground(roundRect(isBusiness ? WA_BIZ_AMBER : WA_GREEN, 6, 0, 0, ctx));
        return badge;
    }

    public static LinearLayout makeCard(Context ctx) {
        LinearLayout card = new LinearLayout(ctx);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setBackground(roundRect(BG_SURFACE, 16, BORDER_SUBTLE, 1, ctx));
        int p = dp(ctx, 14);
        card.setPadding(p, p, p, p);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        lp.bottomMargin = dp(ctx, 12);
        card.setLayoutParams(lp);
        return card;
    }

    public static TextView makeSectionTitle(Context ctx, String title, int accentColor) {
        TextView tv = new TextView(ctx);
        tv.setText(title.toUpperCase());
        tv.setTextColor(accentColor);
        tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
        tv.setLetterSpacing(0.08f);
        tv.setPadding(0, 0, 0, dp(ctx, 8));
        return tv;
    }

    public static View makeDivider(Context ctx) {
        View v = new View(ctx);
        v.setBackgroundColor(BORDER_SUBTLE);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, dp(ctx, 1));
        lp.topMargin = dp(ctx, 8);
        lp.bottomMargin = dp(ctx, 8);
        v.setLayoutParams(lp);
        return v;
    }
}
