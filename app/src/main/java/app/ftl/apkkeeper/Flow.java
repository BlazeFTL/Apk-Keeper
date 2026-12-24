package app.ftl.apkkeeper;

import android.content.Context;
import android.view.View;
import android.view.ViewGroup;

/* Left to right layout that wraps to new lines. */
class Flow extends ViewGroup {
    /* Gaps in dp. */
    int gapX = 6, gapY = 6;

    Flow(Context c) { super(c); }

    private int arrange(int width, boolean place) {
        int gx = Ui.dp(getContext(), gapX), gy = Ui.dp(getContext(), gapY), x = 0, y = 0, high = 0;
        for (int i = 0; i < getChildCount(); i++) {
            View v = getChildAt(i);
            int w = v.getMeasuredWidth(), h = v.getMeasuredHeight();
            if (x > 0 && x + w > width) { x = 0; y += high + gy; high = 0; }
            if (place) v.layout(x, y, x + w, y + h);
            x += w + gx;
            high = Math.max(high, h);
        }
        return y + high;
    }

    @Override protected void onMeasure(int ws, int hs) {
        int width = MeasureSpec.getSize(ws);
        for (int i = 0; i < getChildCount(); i++)
            getChildAt(i).measure(MeasureSpec.makeMeasureSpec(width, MeasureSpec.AT_MOST), MeasureSpec.makeMeasureSpec(0, MeasureSpec.UNSPECIFIED));
        setMeasuredDimension(width, arrange(width, false));
    }

    @Override protected void onLayout(boolean changed, int l, int t, int r, int b) { arrange(r - l, true); }
}
