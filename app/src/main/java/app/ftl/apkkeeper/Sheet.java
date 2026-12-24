package app.ftl.apkkeeper;

import android.app.Dialog;
import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.drawable.*;
import android.view.*;
import android.widget.*;
import java.util.ArrayList;
import java.util.List;

/* Dialog in the app's style: tinted head, colored cards, pill buttons. */
class Sheet extends Dialog {
    static final int PLAIN = 0, MAIN = 1, DANGER = 2;
    private final LinearLayout list, bar;
    private final boolean neat;
    private final List<TextView> buttons = new ArrayList<>();

    /* Runs after a check box is toggled. */
    Runnable ticked;

    TextView lastButton() { return buttons.get(buttons.size() - 1); }

    Sheet(Context c, int icon, String title) {
        super(c, android.R.style.Theme_Material_Light_Dialog);
        requestWindowFeature(Window.FEATURE_NO_TITLE);
        neat = c instanceof MainActivity;
        LinearLayout root = column();
        root.setBackground(Ui.shape(getContext(), neat ? MainActivity.PAGE : Ui.BG, 32, 0));
        root.setClipToOutline(true);

        LinearLayout head = column();
        head.setPadding(dp(20), dp(20), dp(20), dp(8));
        if (!neat) head.setBackground(new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM, new int[]{Ui.alpha(Ui.PRI, 0x30), Ui.BG}));
        ImageView image = Ui.image(getContext(), icon, Ui.PRI);
        image.setBackground(neat ? Ui.shape(getContext(), Ui.alpha(Ui.PRI, 0x1F), 18, 0) : new Ui.Blob(Ui.alpha(Ui.PRI, 0x26), 8));
        image.setPadding(dp(14), dp(14), dp(14), dp(14));
        head.addView(image, dp(54), dp(54));
        head.addView(Ui.text(getContext(), title, 20, Ui.INK, true), at(0, 12));
        root.addView(head);

        ScrollView scroll = new ScrollView(getContext());
        list = column();
        list.setPadding(dp(14), 0, dp(14), dp(6));
        scroll.addView(list);
        root.addView(scroll, new LinearLayout.LayoutParams(-1, -2, 1));

        bar = new LinearLayout(getContext());
        bar.setPadding(dp(10), dp(4), dp(10), dp(12));
        root.addView(bar);

        setContentView(root, new ViewGroup.LayoutParams(-1, -2));
        getWindow().setBackgroundDrawable(new ColorDrawable(0));
    }

    private int dp(int v) { return Ui.dp(getContext(), v); }

    private LinearLayout column() {
        LinearLayout l = new LinearLayout(getContext());
        l.setOrientation(LinearLayout.VERTICAL);
        return l;
    }

    private LinearLayout.LayoutParams at(int side, int top) {
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(-1, -2);
        p.setMargins(dp(side), dp(top), dp(side), 0);
        return p;
    }

    private LinearLayout card(int tone, String title, String sub) {
        int[] col = Ui.PAL[tone % Ui.PAL.length];
        LinearLayout card = new LinearLayout(getContext());
        card.setGravity(Gravity.CENTER_VERTICAL);
        card.setPadding(dp(14), dp(13), dp(12), dp(13));
        card.setBackground(Ui.ripple(Ui.shape(getContext(), neat ? Ui.WHITE : col[0], 20, 0)));
        LinearLayout texts = column();
        texts.addView(Ui.text(getContext(), title, 15, Ui.INK, true));
        if (sub != null) texts.addView(Ui.text(getContext(), sub, 12.5f, neat ? Ui.SUB : col[1], false), at(0, 3));
        card.addView(texts, new LinearLayout.LayoutParams(0, -2, 1));
        list.addView(card, at(0, 8));
        return card;
    }

    Sheet message(String s) {
        list.addView(Ui.text(getContext(), s, 14.5f, Ui.SUB, false), at(6, 4));
        return this;
    }

    /* Info card; tappable and self-closing when tap is set. */
    Sheet item(int tone, int icon, String title, String sub, Runnable tap) {
        LinearLayout card = card(tone, title, sub);
        if (icon != 0) {
            LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(dp(22), dp(22));
            p.setMarginEnd(dp(12));
            card.addView(Ui.image(getContext(), icon, neat ? Ui.PRI : Ui.PAL[tone % Ui.PAL.length][1]), 0, p);
        }
        if (tap != null) card.setOnClickListener(v -> { dismiss(); tap.run(); });
        return this;
    }

    Sheet choice(int tone, String title, boolean selected, Runnable tap) {
        item(tone, 0, title, null, tap);
        if (selected) {
            int[] col = Ui.PAL[tone % Ui.PAL.length];
            GradientDrawable g = Ui.shape(getContext(), col[0], 20, 0);
            g.setStroke(dp(3), col[1]);
            list.getChildAt(list.getChildCount() - 1).setBackground(Ui.ripple(g));
        }
        return this;
    }

    Sheet check(int tone, String title, String sub, boolean[] on, int k) {
        LinearLayout card = card(tone, title, sub);
        CheckBox box = new CheckBox(getContext());
        box.setChecked(on[k]);
        box.setClickable(false);
        box.setFocusable(false);
        box.setButtonTintList(ColorStateList.valueOf(Ui.PAL[tone % Ui.PAL.length][1]));
        card.addView(box);
        card.setOnClickListener(v -> {
            box.setChecked(on[k] = !on[k]);
            if (ticked != null) ticked.run();
        });
        return this;
    }

    Sheet button(String label, int kind, Runnable tap) {
        TextView b = Ui.button(getContext(), 0, label, kind == MAIN ? 0 : 2, v -> {
            dismiss();
            if (tap != null) tap.run();
        });
        if (kind == DANGER) {
            b.setTextColor(Ui.WHITE);
            b.setBackground(Ui.ripple(Ui.shape(getContext(), Ui.RED, 26, 0)));
        }
        buttons.add(b);
        return this;
    }

    /* Two buttons sit side by side; more are stacked. */
    void open() {
        boolean stack = buttons.size() > 2;
        bar.setOrientation(stack ? LinearLayout.VERTICAL : LinearLayout.HORIZONTAL);
        for (TextView b : buttons) {
            LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(stack ? -1 : 0, -2, stack ? 0 : 1);
            p.setMargins(dp(4), dp(4), dp(4), dp(4));
            bar.addView(b, p);
        }
        show();
        int screen = getContext().getResources().getDisplayMetrics().widthPixels;
        getWindow().setLayout(Math.min(screen - dp(28), dp(480)), -2);
    }
}
