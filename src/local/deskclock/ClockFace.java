package local.deskclock;

import android.content.Context;
import android.graphics.Typeface;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextClock;

final class ClockFace extends LinearLayout {
    final LinearLayout information;
    private final Button update;

    ClockFace(Context context, Runnable settings, Runnable updates) {
        super(context);
        setOrientation(VERTICAL);
        setBackgroundColor(DeskStyle.BACKGROUND);
        boolean wide = getResources().getConfiguration().screenWidthDp >= 720
                && getResources().getConfiguration().fontScale <= 1.35f;
        int edge = dp(wide ? 32 : 16);
        setPaddingRelative(edge, dp(8), edge, dp(12));
        setOnLongClickListener(view -> {
            settings.run();
            return true;
        });

        ScrollView scroll = new ScrollView(context);
        scroll.setFillViewport(true);
        scroll.setVerticalScrollBarEnabled(false);
        addView(scroll, new LayoutParams(-1, 0, 1));
        LinearLayout body = new LinearLayout(context);
        body.setOrientation(wide ? HORIZONTAL : VERTICAL);
        body.setGravity(wide ? Gravity.CENTER_VERTICAL : Gravity.TOP);
        scroll.addView(body, new ScrollView.LayoutParams(-1, -2));
        body.setOnLongClickListener(view -> performLongClick());

        LinearLayout clock = DeskStyle.column(context);
        clock.setGravity(Gravity.CENTER_VERTICAL);
        clock.setOnLongClickListener(view -> performLongClick());
        body.addView(clock, wide ? new LayoutParams(0, -2, 54) : new LayoutParams(-1, -2));

        TextClock time = clock("HH:mm", DeskStyle.ACCENT, wide ? 154 : 100);
        time.setTypeface(Typeface.create("sans-serif-light", Typeface.NORMAL));
        time.setFontFeatureSettings("tnum");
        time.setLetterSpacing(-0.06f);
        time.setAutoSizeTextTypeUniformWithConfiguration(26, wide ? 154 : 100, 2, TypedValue.COMPLEX_UNIT_SP);
        clock.addView(time, new LayoutParams(-1, dp(wide ? 164 : 116)));

        View rule = new View(context);
        rule.setBackgroundColor(DeskStyle.ACCENT);
        LayoutParams ruleSize = new LayoutParams(dp(48), dp(2));
        ruleSize.topMargin = dp(8);
        ruleSize.bottomMargin = dp(16);
        clock.addView(rule, ruleSize);
        TextClock date = clock("M月d日  EEEE", DeskStyle.TEXT, 24);
        clock.addView(date, new LayoutParams(-1, -2));

        information = DeskStyle.column(context);
        information.setOnLongClickListener(view -> performLongClick());
        LayoutParams infoSize = wide ? new LayoutParams(0, -2, 46) : new LayoutParams(-1, -2);
        if (wide) {
            infoSize.setMarginStart(dp(24));
        } else {
            infoSize.topMargin = dp(12);
        }
        body.addView(information, infoSize);

        LinearLayout footer = new LinearLayout(context);
        footer.setGravity(Gravity.END | Gravity.CENTER_VERTICAL);
        addView(footer, new LayoutParams(-1, -2));
        update = DeskStyle.button(context, "更新あり", updates);
        update.setVisibility(GONE);
        LayoutParams updateSize = new LayoutParams(-2, -2);
        updateSize.setMarginEnd(dp(8));
        footer.addView(update, updateSize);
        footer.addView(DeskStyle.button(context, "設定", settings), new LayoutParams(-2, -2));
    }

    void showUpdate(boolean available) {
        update.setVisibility(available ? VISIBLE : GONE);
    }

    private TextClock clock(String format, int color, int size) {
        TextClock clock = new TextClock(getContext());
        clock.setFormat12Hour(format);
        clock.setFormat24Hour(format);
        clock.setGravity(Gravity.START | Gravity.CENTER_VERTICAL);
        clock.setTextColor(color);
        clock.setTextSize(size);
        clock.setIncludeFontPadding(false);
        return clock;
    }

    private int dp(int value) {
        return DeskStyle.dp(getContext(), value);
    }
}
