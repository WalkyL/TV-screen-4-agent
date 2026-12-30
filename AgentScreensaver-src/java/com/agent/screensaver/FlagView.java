package com.agent.screensaver;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.util.AttributeSet;
import android.view.View;

/** 简易国旗视图：按语言索引绘制六面国旗（中/英/俄/塞/西/德）。
 *  Android 4.3 系统 emoji 不含国旗（区域指示符会显示为字母/方框），故程序化绘制。 */
public class FlagView extends View {
    private int idx = 0;
    private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);

    public FlagView(Context c) { super(c); }
    public FlagView(Context c, AttributeSet a) { super(c, a); }

    public void setLang(String lang) { idx = Lang.idx(lang); invalidate(); }

    @Override protected void onDraw(Canvas canvas) {
        float w = getWidth(), h = getHeight();
        if (w <= 0 || h <= 0) return;
        switch (idx) {
            case 1: drawUK(canvas, w, h); break;
            case 2: drawTricolor(canvas, w, h, 0xFFFFFFFF, 0xFF0039A6, 0xFFD52B1E, 1, 1, 1); break; // 俄
            case 3: drawTricolor(canvas, w, h, 0xFFC6363C, 0xFF0C4076, 0xFFFFFFFF, 1, 1, 1); break; // 塞尔维亚
            case 4: drawTricolor(canvas, w, h, 0xFFAA151B, 0xFFF1BF00, 0xFFAA151B, 1, 2, 1); break; // 西班牙
            case 5: drawTricolor(canvas, w, h, 0xFF000000, 0xFFDD0000, 0xFFFFCE00, 1, 1, 1); break; // 德国
            default: drawCN(canvas, w, h); break; // 中国
        }
    }

    /** 三色横条纹（t:m:b 为高度比例） */
    private void drawTricolor(Canvas c, float w, float h, int top, int mid, int bot, int t, int m, int b) {
        float total = t + m + b;
        p.setColor(top); c.drawRect(0, 0, w, h * t / total, p);
        p.setColor(mid); c.drawRect(0, h * t / total, w, h * (t + m) / total, p);
        p.setColor(bot); c.drawRect(0, h * (t + m) / total, w, h, p);
    }

    /** 中国五星红旗：红底 + 1 大黄星（一角朝上）+ 4 小星（各一角指向大星中心）。
     *  按国旗法标准 30×20 网格：大星(5,5)R=3，小星(10,2)(12,4)(12,7)(10,9)R=1。 */
    private void drawCN(Canvas c, float w, float h) {
        p.setColor(0xFFDE2910); c.drawRect(0, 0, w, h, p);
        p.setColor(0xFFFFDE00);
        float ux = w / 30f, uy = h / 20f;      // 网格格宽/格高
        float u = Math.min(ux, uy);            // 星用正方形格，保证正圆星形
        float bx = 5f * ux, by = 5f * uy;      // 大星中心 (5,5)
        drawStar(c, bx, by, 3f * u, -1.5707963f);   // 大星：外接半径 3 格，一角朝上
        float[][] small = {
            {10f * ux, 2f * uy},
            {12f * ux, 4f * uy},
            {12f * ux, 7f * uy},
            {10f * ux, 9f * uy}
        };
        for (float[] s : small) {
            // 小星：一角指向大星中心（标准数学角，屏幕 y 向下）
            float ang = (float) Math.atan2(by - s[1], bx - s[0]);
            drawStar(c, s[0], s[1], u, ang);
        }
    }

    /** 五角星：中心 (cx,cy)，外接半径 R，第一角指向 ang（弧度）；内接半径 = R*0.382（正五角星） */
    private void drawStar(Canvas c, float cx, float cy, float R, float ang) {
        Path star = new Path();
        for (int i = 0; i < 10; i++) {
            double a = ang + i * Math.PI / 5;
            double r = (i % 2 == 0) ? R : R * 0.382;
            float x = cx + (float) (r * Math.cos(a));
            float y = cy + (float) (r * Math.sin(a));
            if (i == 0) star.moveTo(x, y); else star.lineTo(x, y);
        }
        star.close();
        c.drawPath(star, p);
    }

    /** 英国：深蓝底 + 白对角 X + 白十字 + 红十字 */
    private void drawUK(Canvas c, float w, float h) {
        p.setColor(0xFF012169); c.drawRect(0, 0, w, h, p);
        p.setColor(0xFFFFFFFF);
        p.setStrokeWidth(Math.max(1f, Math.min(w, h) * 0.11f));
        c.drawLine(0, 0, w, h, p);
        c.drawLine(w, 0, 0, h, p);
        float cw = Math.min(w, h) * 0.20f;
        c.drawRect(w / 2 - cw, 0, w / 2 + cw, h, p);
        c.drawRect(0, h / 2 - cw, w, h / 2 + cw, p);
        p.setColor(0xFFC8102E);
        c.drawRect(w / 2 - cw * 0.52f, 0, w / 2 + cw * 0.52f, h, p);
        c.drawRect(0, h / 2 - cw * 0.52f, w, h / 2 + cw * 0.52f, p);
    }
}
