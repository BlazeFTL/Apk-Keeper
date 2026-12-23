package app.ftl.apkkeeper;

import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.*;
import android.os.SystemClock;
import android.view.View;

/* Loading bar; f < 0 means indeterminate. */
class Progress extends View {
    static final String[] STYLES = {"Wavy", "Line", "Blocks", "Dots"};
    static final String[] COLORS = {"Accent", "Gradient", "Rainbow"};
    static final String[] SPEEDS = {"Slow", "Normal", "Fast"};
    float f = -1;
    private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path path = new Path();
    private final int style, color, thick;
    private final float speed;

    Progress(Context c) {
        super(c);
        SharedPreferences s = Updater.prefs(c);
        style = s.getInt("pstyle", 0);
        color = s.getInt("pcolor", 0);
        thick = s.getInt("pthick", 6);
        speed = new float[]{.5f, 1f, 1.8f}[s.getInt("pspeed", 1)];
        p.setStrokeCap(Paint.Cap.ROUND);
    }

    @Override protected void onMeasure(int ws, int hs) {
        setMeasuredDimension(MeasureSpec.getSize(ws), Ui.dp(getContext(), thick + 14));
    }

    @Override protected void onDraw(Canvas c) {
        float d = getResources().getDisplayMetrics().density;
        float x0 = 18 * d, w = getWidth() - 2 * x0, y = getHeight() / 2f, h = thick * d;
        double t = SystemClock.uptimeMillis() * (double) speed;
        float from = f < 0 ? (float) (t % 1400) / 1400f * w * 1.4f - w * .4f : 0;
        float to = f < 0 ? from + w * .4f : w * f;
        float a = Math.max(0, from), b = Math.min(w, to);

        p.setShader(null);
        p.setStrokeWidth(h);
        p.setStyle(Paint.Style.STROKE);
        p.setColor(Ui.alpha(Ui.PRI, 0x33));
        if (style < 2) c.drawLine(x0, y, x0 + w, y, p);

        Shader shader = null;
        if (color == 1) shader = new LinearGradient(x0, 0, x0 + w, 0, Ui.PRI, Ui.SEC, Shader.TileMode.CLAMP);
        if (color == 2) shader = new LinearGradient(x0, 0, x0 + w, 0,
            new int[]{0xFFE53935, 0xFFFB8C00, 0xFF43A047, 0xFF1E88E5, 0xFF8E24AA}, null, Shader.TileMode.CLAMP);
        int fill = Ui.PRI | 0xFF000000;

        if (style == 2 || style == 3) {
            int n = style == 2 ? 18 : 14;
            float step = w / n;
            p.setStyle(Paint.Style.FILL);
            for (int i = 0; i < n; i++) {
                float mid = (i + .5f) * step;
                boolean on = mid >= a && mid <= b;
                p.setShader(on ? shader : null);
                p.setColor(on ? fill : Ui.alpha(Ui.PRI, 0x33));
                if (style == 2) c.drawRoundRect(x0 + i * step + d, y - h / 2, x0 + (i + 1) * step - d, y + h / 2, 3 * d, 3 * d, p);
                else c.drawCircle(x0 + mid, y, Math.min(step / 2 - d, h / 2 + (on ? d : -d)), p);
            }
        } else if (b > a) {
            p.setColor(fill);
            p.setShader(shader);
            if (style == 1) c.drawLine(x0 + a, y, x0 + b, y, p);
            else {
                path.reset();
                for (float x = a; x <= b; x += 4) {
                    float yy = y + (float) Math.sin(x / (6 * d) - t / 120) * 3 * d;
                    if (path.isEmpty()) path.moveTo(x0 + x, yy); else path.lineTo(x0 + x, yy);
                }
                c.drawPath(path, p);
            }
        }
        postInvalidateOnAnimation();
    }
}
