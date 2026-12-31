package com.seekstars.muselauncher;

import android.content.Context;
import android.content.res.Configuration;
import android.graphics.ColorMatrix;
import android.graphics.ColorMatrixColorFilter;
import android.graphics.Paint;
import android.graphics.Typeface;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.core.graphics.ColorUtils;

import static android.view.ViewGroup.LayoutParams.MATCH_PARENT;
import static android.view.ViewGroup.LayoutParams.WRAP_CONTENT;

/** Drawer-only palette and compact metadata views. */
final class DrawerStyle {
    final Context context;
    final int bg, card, text, sub, edge, chip, ink, blue, bright, selected, danger;
    private final int[] accents;

    DrawerStyle(Context context) {
        this.context = context;
        boolean night = (context.getResources().getConfiguration().uiMode
                & Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES;
        bg = night ? 0xff101217 : 0xfff4f6fa;
        card = night ? 0xff1a1d24 : 0xffffffff;
        text = night ? 0xfff0f3fb : 0xff192235;
        sub = night ? 0xffa5aebf : 0xff596880;
        edge = night ? 0xff303642 : 0xffdfe6f0;
        chip = night ? 0xff272c36 : 0xffeff3f8;
        ink = night ? 0xffcbd3e2 : 0xff394963;
        blue = night ? 0xff91baff : 0xff235fcd;
        bright = night ? 0xff548efe : 0xff2861db;
        selected = night ? 0xff203252 : 0xffe8f0ff;
        danger = night ? 0xffff999c : 0xffb94350;
        accents = night
                ? new int[]{0xff8db4ff,0xffc1a6ff,0xff6ed3bf,0xffffbc75,0xffff9bbf,0xffb1baca}
                : new int[]{0xff326bd9,0xff8454cf,0xff098875,0xffbe6515,0xffc64e80,0xff64748b};
    }

    int accent(int i) { return accents[i]; }
    int dp(int d) { return Math.round(d * context.getResources().getDisplayMetrics().density); }

    GradientDrawable round(int color, int radius, int border) {
        GradientDrawable shape = new GradientDrawable();
        shape.setColor(color);
        shape.setCornerRadius(dp(radius));
        if (border != 0) shape.setStroke(Math.max(1, dp(1)), border);
        return shape;
    }

    Drawable icon(int resource, int color, int size) {
        Drawable image = context.getDrawable(resource).mutate();
        image.setTint(color);
        image.setBounds(0, 0, dp(size), dp(size));
        return image;
    }

    void leading(TextView v, int resource, int color, int size) {
        v.setCompoundDrawables(icon(resource, color, size), null, null, null);
        v.setCompoundDrawablePadding(dp(3));
    }

    TextView label(CharSequence value, float size, int color, boolean bold) {
        TextView v = new TextView(context);
        v.setText(value);
        v.setTextColor(color);
        v.setTextSize(size);
        v.setGravity(Gravity.CENTER_VERTICAL);
        if (bold) v.setTypeface(Typeface.DEFAULT_BOLD);
        return v;
    }

    void styleChip(TextView v, int resource, int color) {
        v.setGravity(Gravity.CENTER_VERTICAL);
        v.setBackground(round(chip, 6, 0));
        v.setTextColor(ink);
        v.setIncludeFontPadding(false);
        v.setMinHeight(dp(19));
        v.setPadding(dp(5), dp(2), dp(5), dp(2));
        leading(v, resource, color, 12);
    }

    TextView chip(CharSequence value, int resource, int color) {
        TextView v = label(value, 11, ink, false);
        styleChip(v, resource, color);
        return v;
    }

    TextView tag(String value, int accent) {
        TextView v = label(value, 11.5f, ColorUtils.blendARGB(accent, text, 0.38f), false);
        v.setBackground(round(ColorUtils.blendARGB(card, accent, 0.13f), 6, 0));
        v.setIncludeFontPadding(false);
        v.setMinHeight(dp(21));
        v.setPadding(dp(7), dp(2), dp(7), dp(2));
        return v;
    }

    View tile(View avatar, boolean active) {
        if (avatar instanceof TextView) {
            avatar.setBackground(round(active ? 0xfff5f8ff : 0xff14243d, 8, 0));
            ((TextView) avatar).setTextColor(active ? 0xff2461df : 0xff76a8ff);
        }
        return avatar;
    }

    static void dim(View view) {
        ColorMatrix gray = new ColorMatrix();
        gray.setSaturation(0);
        Paint paint = new Paint();
        paint.setColorFilter(new ColorMatrixColorFilter(gray));
        paint.setAlpha(145);
        view.setLayerType(View.LAYER_TYPE_HARDWARE, paint);
    }

    LinearLayout column() {
        LinearLayout v = new LinearLayout(context);
        v.setOrientation(LinearLayout.VERTICAL);
        return v;
    }

    LinearLayout row() {
        LinearLayout v = new LinearLayout(context);
        v.setGravity(Gravity.CENTER_VERTICAL);
        return v;
    }

    LinearLayout.LayoutParams weight() { return new LinearLayout.LayoutParams(0, WRAP_CONTENT, 1); }

    void divider(LinearLayout parent) {
        View line = new View(context);
        line.setBackgroundColor(edge);
        parent.addView(line, MATCH_PARENT, Math.max(1, dp(1) / 2));
    }

    /** A separate flow per field. A long name wraps inside its own chip. */
    static final class Flow extends ViewGroup {
        private final int gap;
        Flow(Context context) {
            super(context);
            gap = Math.round(4 * context.getResources().getDisplayMetrics().density);
            LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT);
            params.topMargin = gap;
            setLayoutParams(params);
        }

        @Override protected void onMeasure(int widthSpec, int heightSpec) {
            int width = MeasureSpec.getSize(widthSpec);
            for (int i = 0; i < getChildCount(); i++)
                getChildAt(i).measure(MeasureSpec.makeMeasureSpec(width, MeasureSpec.AT_MOST),
                        MeasureSpec.makeMeasureSpec(0, MeasureSpec.UNSPECIFIED));
            setMeasuredDimension(width, resolveSize(arrange(width, false), heightSpec));
        }

        @Override protected void onLayout(boolean changed, int l, int t, int r, int b) {
            arrange(r - l, true);
        }

        private int arrange(int width, boolean layout) {
            int x = 0, y = 0, height = 0, count = 0;
            for (int i = 0; i < getChildCount(); i++) {
                View v = getChildAt(i);
                int w = v.getMeasuredWidth(), h = v.getMeasuredHeight();
                if (count == 3 || (count > 0 && x + w > width)) {
                    y += height + gap;
                    x = height = count = 0;
                }
                if (layout) v.layout(x, y, x + w, y + h);
                x += w + gap;
                height = Math.max(height, h);
                count++;
            }
            return y + height;
        }
    }
}
