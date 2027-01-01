package local.deskclock;

import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.view.Gravity;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.TextView;

final class DeskStyle {
    static final int BACKGROUND = 0xff101412;
    static final int SURFACE = 0xff1d2520;
    static final int TEXT = 0xffeef2e8;
    static final int MUTED = 0xffbac8ba;
    static final int ACCENT = 0xffeac992;

    static int dp(Context context, int value) {
        return Math.round(value * context.getResources().getDisplayMetrics().density);
    }

    static LinearLayout column(Context context) {
        LinearLayout column = new LinearLayout(context);
        column.setOrientation(LinearLayout.VERTICAL);
        return column;
    }

    static LinearLayout section(LinearLayout parent, String title, boolean filled) {
        Context context = parent.getContext();
        LinearLayout section = column(context);
        int inset = dp(context, filled ? 20 : 8);
        section.setPaddingRelative(inset, dp(context, 14), inset, dp(context, 12));
        if (filled) {
            section.setBackground(shape(context, SURFACE, 20));
        }
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(-1, -2);
        params.topMargin = dp(context, 8);
        parent.addView(section, params);
        TextView heading = text(section, 13, filled ? ACCENT : MUTED);
        heading.setText(title);
        heading.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        heading.setLetterSpacing(0.08f);
        heading.setAccessibilityHeading(true);
        return section;
    }

    static TextView text(LinearLayout parent, int size, int color) {
        TextView text = new TextView(parent.getContext());
        text.setTextSize(size);
        text.setTextColor(color);
        text.setGravity(Gravity.START);
        parent.addView(text, new LinearLayout.LayoutParams(-1, -2));
        return text;
    }

    static Button button(Context context, String label, Runnable action) {
        return button(context, label, SURFACE, action);
    }

    static Button button(Context context, String label, int background, Runnable action) {
        Button button = new Button(context);
        button.setText(label);
        button.setAllCaps(false);
        button.setTextColor(new ColorStateList(new int[][]{{-android.R.attr.state_enabled}, {}},
                new int[]{0xff8c968d, TEXT}));
        button.setMinHeight(dp(context, 48));
        button.setPaddingRelative(dp(context, 16), dp(context, 8), dp(context, 16), dp(context, 8));
        button.setBackground(new RippleDrawable(ColorStateList.valueOf(0x33ffffff),
                shape(context, background, 12), null));
        button.setOnClickListener(view -> action.run());
        return button;
    }

    private static GradientDrawable shape(Context context, int color, int radius) {
        GradientDrawable shape = new GradientDrawable();
        shape.setColor(color);
        shape.setCornerRadius(dp(context, radius));
        return shape;
    }
}
