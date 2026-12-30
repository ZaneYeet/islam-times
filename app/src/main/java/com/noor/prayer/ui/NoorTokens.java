package com.noor.prayer.ui;

import android.content.Context;
import android.graphics.Color;
import android.graphics.Typeface;
import android.util.TypedValue;

/**
 * Semantic design tokens for the Amulet Black & Gold palette,
 * Liquid Glass material stops, spacing, and typography.
 */
public final class NoorTokens {

    // Amulet Black / AMOLED Canvas
    public static final int AMULET_BLACK = Color.parseColor("#000000");
    public static final int OBSIDIAN = Color.parseColor("#070604");
    public static final int SURFACE_SMOKE = Color.parseColor("#E6100E0A");
    public static final int SURFACE_TONAL = Color.parseColor("#0AFFFFFF");
    public static final int SURFACE_TONAL_STRONG = Color.parseColor("#14FFFFFF");
    public static final int SURFACE_QUIET_GOLD = Color.parseColor("#10D4AF37");

    // Gold Palette
    public static final int GOLD = Color.parseColor("#D4AF37");
    public static final int GOLD_BRIGHT = Color.parseColor("#F2DC8C");
    public static final int GOLD_SOFT = Color.parseColor("#E9CF7C");
    public static final int GOLD_ANTIQUE = Color.parseColor("#A67E1E");
    public static final int GOLD_GLOW = Color.parseColor("#24D4AF37");
    public static final int GOLD_GLOW_SOFT = Color.parseColor("#14D4AF37");

    // Glass Rim & Hairlines
    public static final int BORDER_GLASS_TOP = Color.parseColor("#59FFF0C2");
    public static final int BORDER_GLASS_MID = Color.parseColor("#38D4AF37");
    public static final int BORDER_GLASS_BOTTOM = Color.parseColor("#22A67E1E");
    public static final int BORDER_SUBTLE = Color.parseColor("#33D4AF37");
    public static final int BORDER_QUIET = Color.parseColor("#1AFFFFFF");
    public static final int SPECULAR_SHEEN = Color.parseColor("#40FFF6D6");
    public static final int SPECULAR_SHEEN_SOFT = Color.parseColor("#1AFFF0C2");

    // Text Hierarchy
    public static final int TEXT_PRIMARY = Color.parseColor("#F7F4EC");
    public static final int TEXT_SECONDARY = Color.parseColor("#A6F7F4EC");
    public static final int TEXT_MUTED = Color.parseColor("#6BF7F4EC");
    public static final int SILVER_WIRE = Color.parseColor("#78E8EBF0");

    // Material 3 Expressive Radii (dp)
    public static final float RADIUS_HERO = 36f;
    public static final float RADIUS_SECOND_HERO = 26f;
    public static final float RADIUS_CARD = 24f;
    public static final float RADIUS_SHEET = 32f;
    public static final float RADIUS_PILL = 999f;
    public static final float RADIUS_FAB_REST = 18f;
    public static final float RADIUS_FAB_OPEN = 28f;

    // Typography
    public static final Typeface FONT_LIGHT = Typeface.create("sans-serif-light", Typeface.NORMAL);
    public static final Typeface FONT_REGULAR = Typeface.create("sans-serif", Typeface.NORMAL);
    public static final Typeface FONT_MEDIUM = Typeface.create("sans-serif-medium", Typeface.NORMAL);
    public static final Typeface FONT_BOLD = Typeface.create("sans-serif", Typeface.BOLD);

    private NoorTokens() {
    }

    public static int dp(Context ctx, float value) {
        return Math.round(TypedValue.applyDimension(
                TypedValue.COMPLEX_UNIT_DIP, value, ctx.getResources().getDisplayMetrics()));
    }

    public static float dpF(Context ctx, float value) {
        return TypedValue.applyDimension(
                TypedValue.COMPLEX_UNIT_DIP, value, ctx.getResources().getDisplayMetrics());
    }
}
