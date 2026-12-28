package com.agent.screensaver;

import android.content.Context;
import android.util.AttributeSet;
import android.view.View;
import android.widget.GridView;

/** GridView 子类：选中磁贴最后绘制（最上层），浮出放大边缘 + 阴影不被相邻磁贴遮盖。
 *  API 18 没有 setChildDrawingOrderCallback，故覆盖 protected getChildDrawingOrder。 */
public class TileGridView extends GridView {
    private View topChild;

    public TileGridView(Context c) { super(c); }
    public TileGridView(Context c, AttributeSet a) { super(c, a); setChildrenDrawingOrderEnabled(true); }
    public TileGridView(Context c, AttributeSet a, int d) { super(c, a, d); setChildrenDrawingOrderEnabled(true); }

    public void setTopChild(View v) { topChild = v; invalidate(); }

    @Override protected int getChildDrawingOrder(int childCount, int i) {
        if (topChild != null && topChild.getParent() == this) {
            int sel = indexOfChild(topChild);
            if (sel >= 0) {
                if (i == childCount - 1) return sel;   // 最后画选中磁贴（最上层）
                if (i == sel) return childCount - 1;   // 原最后画到选中位置
            }
        }
        return super.getChildDrawingOrder(childCount, i);
    }
}
