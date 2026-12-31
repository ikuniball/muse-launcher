package com.seekstars.muselauncher;

import android.text.TextUtils;
import android.view.Gravity;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.util.List;

/** One line of projects or editable tags. Reserve room for the exact hidden count. */
final class DrawerLabels extends LinearLayout {
    private static final int LIMIT = 3;
    private final DrawerStyle ui;
    private final TextView more;
    private final int gap;
    private int total;
    private boolean editable;

    DrawerLabels(DrawerStyle ui) {
        super(ui.context);
        this.ui = ui;
        gap = ui.dp(5);
        more = ui.label("", 11.5f, ui.sub, true);
        more.setFontFeatureSettings("tnum");
        more.setMaxLines(1);
        setGravity(Gravity.CENTER_VERTICAL);
        setBaselineAligned(false);
        LayoutParams lp = new LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT);
        lp.topMargin = gap;
        setLayoutParams(lp);
    }

    void bind(List<String> names, AccountTags tags, OnClickListener open) {
        removeAllViews();
        total = names.size();
        editable = tags != null;
        setVisibility(total == 0 ? GONE : VISIBLE);
        setOnClickListener(total == 0 ? null : open);
        if (total == 0) return;
        for (int i = 0; i < Math.min(LIMIT, total); i++) {
            String name = names.get(i);
            TextView item;
            if (editable) {
                item = ui.tag(name, ui.accent(tags.color(name)));
            } else {
                item = ui.label(i == 0 ? name : "·  " + name, 12, ui.sub, false);
                if (i == 0) ui.leading(item, R.drawable.ic_drawer_folder, ui.sub, 14);
            }
            item.setMaxLines(1);
            item.setEllipsize(TextUtils.TruncateAt.END);
            addLabel(item, i == 0 ? 0 : gap);
        }
        addLabel(more, gap);
    }

    private void addLabel(TextView item, int margin) {
        LayoutParams lp = new LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT);
        lp.setMarginStart(margin);
        addView(item, lp);
    }

    @Override protected void onMeasure(int widthSpec, int heightSpec) {
        int width = MeasureSpec.getMode(widthSpec) == MeasureSpec.UNSPECIFIED
                ? Integer.MAX_VALUE : MeasureSpec.getSize(widthSpec);
        int count = Math.min(total, LIMIT);
        int natural = 0;
        int free = MeasureSpec.makeMeasureSpec(0, MeasureSpec.UNSPECIFIED);
        for (int i = 0; i < count; i++) {
            getChildAt(i).measure(free, free);
            natural += getChildAt(i).getMeasuredWidth() + (i == 0 ? 0 : gap);
        }
        int shown = count;
        int reserved = 0;
        while (shown > 0) {
            reserved = shown == total ? 0 : gap + (int) Math.ceil(
                    more.getPaint().measureText("+" + (total - shown)));
            if (shown == 1 || natural + reserved <= width) break;
            natural -= gap + getChildAt(--shown).getMeasuredWidth();
        }
        boolean truncated = natural + reserved > width;
        for (int i = 0; i < count; i++) {
            getChildAt(i).setVisibility(i < shown ? VISIBLE : GONE);
            getChildAt(i).getLayoutParams().width = i == 0 && truncated
                    ? Math.max(0, width - reserved) : LayoutParams.WRAP_CONTENT;
        }
        String suffix = shown < total ? "+" + (total - shown) : "";
        if (!TextUtils.equals(more.getText(), suffix)) more.setText(suffix);
        more.setVisibility(suffix.isEmpty() ? GONE : VISIBLE);
        // A fully visible project list should still behave like the rest of the account row.
        setClickable(editable || truncated || shown < total);
        super.onMeasure(widthSpec, heightSpec);
    }
}
