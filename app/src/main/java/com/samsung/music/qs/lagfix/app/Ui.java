package com.samsung.music.qs.lagfix.app;

import android.content.Context;
import android.graphics.Typeface;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.SeekBar;
import android.widget.Switch;
import android.widget.TextView;
import com.samsung.music.qs.lagfix.R;

/** Small programmatic view builders so the two panes stay readable. */
final class Ui {
    private final Context context;
    private final float density;

    Ui(Context context) {
        this.context = context;
        this.density = context.getResources().getDisplayMetrics().density;
    }

    int dp(int value) {
        return Math.round(value * density);
    }

    LinearLayout column() {
        LinearLayout layout = new LinearLayout(context);
        layout.setOrientation(LinearLayout.VERTICAL);
        layout.setLayoutParams(new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        return layout;
    }

    LinearLayout row() {
        LinearLayout layout = new LinearLayout(context);
        layout.setOrientation(LinearLayout.HORIZONTAL);
        layout.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        params.topMargin = dp(6);
        layout.setLayoutParams(params);
        return layout;
    }

    /** Rounded card with an optional title. */
    LinearLayout card(ViewGroup parent, String title) {
        LinearLayout card = column();
        card.setBackgroundResource(R.drawable.card_background);
        card.setPadding(dp(18), dp(16), dp(18), dp(16));
        ((LinearLayout.LayoutParams) card.getLayoutParams()).topMargin = dp(12);
        if (title != null) card.addView(title(title));
        parent.addView(card);
        return card;
    }

    TextView title(String text) {
        TextView view = text(text, 17);
        view.setTypeface(Typeface.DEFAULT_BOLD);
        ((LinearLayout.LayoutParams) view.getLayoutParams()).bottomMargin = dp(6);
        return view;
    }

    TextView text(String text, int sp) {
        TextView view = new TextView(context);
        view.setText(text);
        view.setTextSize(sp);
        view.setLineSpacing(0, 1.15f);
        view.setLayoutParams(new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        return view;
    }

    TextView body(String text) {
        return text(text, 14);
    }

    TextView muted(String text) {
        TextView view = text(text, 13);
        view.setTextColor(context.getColor(R.color.muted));
        return view;
    }

    TextView mono(String text) {
        TextView view = text(text, 12);
        view.setTypeface(Typeface.MONOSPACE);
        view.setTextIsSelectable(true);
        return view;
    }

    Button button(String label, View.OnClickListener listener) {
        Button button = new Button(context, null, android.R.attr.borderlessButtonStyle);
        button.setText(label);
        button.setAllCaps(false);
        button.setTextColor(context.getColor(R.color.accent));
        button.setOnClickListener(listener);
        button.setSingleLine(false);
        button.setEllipsize(TextUtils.TruncateAt.END);
        button.setLayoutParams(new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        return button;
    }

    /** Filled primary button, full width. */
    Button primary(String label, View.OnClickListener listener) {
        Button button = new Button(context);
        button.setText(label);
        button.setAllCaps(false);
        button.setOnClickListener(listener);
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        params.topMargin = dp(8);
        button.setLayoutParams(params);
        return button;
    }

    LinearLayout buttons(ViewGroup parent, Button... buttons) {
        LinearLayout row = row();
        for (Button button : buttons) row.addView(button);
        parent.addView(row);
        return row;
    }

    /** Switch with a title and a one-line explanation below it. */
    Switch toggle(ViewGroup parent, String title, String description) {
        Switch view = new Switch(context);
        view.setText(title);
        view.setTextSize(15);
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        params.topMargin = dp(8);
        view.setLayoutParams(params);
        parent.addView(view);
        if (description != null) parent.addView(muted(description));
        return view;
    }

    SeekBar seek(ViewGroup parent, int max) {
        SeekBar bar = new SeekBar(context);
        bar.setMax(max);
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        params.topMargin = dp(4);
        bar.setLayoutParams(params);
        parent.addView(bar);
        return bar;
    }

    View spacer(int heightDp) {
        View view = new View(context);
        view.setLayoutParams(new LinearLayout.LayoutParams(1, dp(heightDp)));
        return view;
    }
}
