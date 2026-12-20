package tv.zenhome.ui;

import android.graphics.drawable.GradientDrawable;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.List;

/** Stack of menus and lists shown over the home screen. */
public final class Overlays {

    private final Ui ui;
    private final FrameLayout root;
    private final Runnable focusDock;
    private final List<View> stack = new ArrayList<>();

    /** {@code focusDock}: gives focus back to the dock when the last screen closes. */
    public Overlays(Ui ui, FrameLayout root, Runnable focusDock) {
        this.ui = ui;
        this.root = root;
        this.focusDock = focusDock;
    }

    public boolean isEmpty() { return stack.isEmpty(); }

    public void open(View ov, View focus) {
        root.addView(ov, new FrameLayout.LayoutParams(-1, -1));
        stack.add(ov);
        ov.setAlpha(0f);
        ov.animate().alpha(1f).setDuration(160).start();
        if (focus != null) focus.requestFocus();
    }

    public void close(View ov, boolean refocus) {
        root.removeView(ov);
        stack.remove(ov);
        if (!refocus) return;
        if (!stack.isEmpty()) stack.get(stack.size() - 1).requestFocus();
        else focusDock.run();
    }

    public void closeTop() {
        if (stack.isEmpty()) return;
        close(stack.get(stack.size() - 1), true);
    }

    /** Closes everything without touching focus (Home key). */
    public void closeAll() {
        while (!stack.isEmpty()) close(stack.get(stack.size() - 1), false);
    }

    /** Centered menu: a header and one row per action. */
    public void showMenu(String header, List<String> labels, final List<Runnable> actions) {
        final FrameLayout ov = new FrameLayout(ui.ctx);
        ov.setBackgroundColor(0x99000000);
        ov.setClickable(true);
        LinearLayout panel = new LinearLayout(ui.ctx);
        panel.setOrientation(LinearLayout.VERTICAL);
        GradientDrawable pb = ui.rounded(22, 0xF21C1E24);
        pb.setStroke(Math.max(1, ui.dp(0.75f)), 0x33FFFFFF);
        panel.setBackground(pb);
        panel.setPadding(ui.dp(14), ui.dp(18), ui.dp(14), ui.dp(14));
        panel.setClipChildren(false);
        panel.setClipToPadding(false);
        TextView hd = ui.text(header, 16, ui.med, 0xFFFFFFFF);
        hd.setShadowLayer(0, 0, 0, 0);
        hd.setPadding(ui.dp(12), 0, ui.dp(12), ui.dp(10));
        hd.setSingleLine(true);
        hd.setEllipsize(TextUtils.TruncateAt.END);
        panel.addView(hd);
        View first = null;
        for (int i = 0; i < labels.size(); i++) {
            final Runnable a = actions.get(i);
            TextView row = ui.text(labels.get(i), 13, ui.reg, 0xFFFFFFFF);
            row.setShadowLayer(0, 0, 0, 0);
            row.setPadding(ui.dp(14), ui.dp(10), ui.dp(14), ui.dp(10));
            row.setSingleLine(true);
            final GradientDrawable rb = ui.rounded(12, 0x00FFFFFF);
            row.setBackground(rb);
            row.setFocusable(true);
            row.setClickable(true);
            row.setOnFocusChangeListener(new View.OnFocusChangeListener() {
                @Override public void onFocusChange(View v, boolean has) {
                    rb.setColor(has ? 0xFFFFFFFF : 0x00FFFFFF);
                    ((TextView) v).setTextColor(has ? 0xFF111111 : 0xFFFFFFFF);
                }
            });
            row.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) {
                    close(ov, false);
                    a.run();
                }
            });
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
            lp.setMargins(0, ui.dp(2), 0, ui.dp(2));
            panel.addView(row, lp);
            if (first == null) first = row;
        }
        ov.addView(panel, new FrameLayout.LayoutParams(ui.dp(360), -2, Gravity.CENTER));
        open(ov, first);
    }
}
