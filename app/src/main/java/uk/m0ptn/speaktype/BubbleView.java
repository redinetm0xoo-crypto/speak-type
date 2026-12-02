package uk.m0ptn.speaktype;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.view.View;

/** The round mic bubble. Amber = ready, red with a level ring = listening, grey with a spinner = working. */
public class BubbleView extends View {

    static final int IDLE = 0, REC = 1, BUSY = 2;

    static final int AMBER = 0xFFF5A524, RED = 0xFFE5484D, GREY = 0xFF2A3550, DARK = 0xFF1A1206, WHITE = 0xFFFFFFFF;

    int state = IDLE;
    float level = 0;      // 0..1 while recording
    float spin = 0;       // degrees while busy
    final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG);
    final Paint stroke = new Paint(Paint.ANTI_ALIAS_FLAG);
    final RectF r = new RectF();
    final float d;

    public BubbleView(Context c) {
        super(c);
        d = c.getResources().getDisplayMetrics().density;
        stroke.setStyle(Paint.Style.STROKE);
        stroke.setStrokeCap(Paint.Cap.ROUND);
    }

    void setState(int s) { state = s; if (s != REC) level = 0; invalidate(); }
    void setLevel(float l) { level = l; invalidate(); }
    void tick() { spin = (spin + 12) % 360; invalidate(); }

    @Override
    protected void onDraw(Canvas c) {
        float cx = getWidth() / 2f, cy = getHeight() / 2f;
        float rad = Math.min(cx, cy) - 8 * d;

        // Soft shadow
        fill.setColor(0x40000000);
        c.drawCircle(cx, cy + 2 * d, rad + 1 * d, fill);

        if (state == REC) {
            // Level ring grows with your voice
            fill.setColor((RED & 0x00FFFFFF) | 0x55000000);
            c.drawCircle(cx, cy, rad + (2 + 6 * level) * d, fill);
        }

        fill.setColor(state == REC ? RED : state == BUSY ? GREY : AMBER);
        c.drawCircle(cx, cy, rad, fill);

        if (state == BUSY) {
            stroke.setColor(AMBER);
            stroke.setStrokeWidth(3 * d);
            r.set(cx - rad * 0.55f, cy - rad * 0.55f, cx + rad * 0.55f, cy + rad * 0.55f);
            c.drawArc(r, spin, 270, false, stroke);
            return;
        }

        int ink = state == REC ? WHITE : DARK;
        if (state == REC) {
            // Stop square
            fill.setColor(ink);
            float s = rad * 0.32f;
            r.set(cx - s, cy - s, cx + s, cy + s);
            c.drawRoundRect(r, 3 * d, 3 * d, fill);
            return;
        }

        // Mic icon
        float u = rad / 22f;
        fill.setColor(ink);
        r.set(cx - 4.5f * u, cy - 11 * u, cx + 4.5f * u, cy + 3 * u);
        c.drawRoundRect(r, 4.5f * u, 4.5f * u, fill);
        stroke.setColor(ink);
        stroke.setStrokeWidth(2.4f * u);
        r.set(cx - 8.5f * u, cy - 7 * u, cx + 8.5f * u, cy + 7 * u);
        c.drawArc(r, 0, 180, false, stroke);
        c.drawLine(cx, cy + 7 * u, cx, cy + 11 * u, stroke);
        c.drawLine(cx - 5 * u, cy + 11.5f * u, cx + 5 * u, cy + 11.5f * u, stroke);
    }
}
