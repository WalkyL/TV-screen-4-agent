package com.agent.screensaver;

import android.content.Context;
import android.util.AttributeSet;
import android.view.KeyEvent;
import android.view.View;
import android.widget.FrameLayout;

/**
 * 根布局：在 dispatchKeyEvent 层拦截按键。
 *
 * 普通 View 的 OnKeyListener 只在「焦点视图」的 dispatchKeyEvent 中被调用；
 * 若焦点在一个可获焦子视图（或按键被 ScrollView 等先消费），根视图的
 * OnKeyListener 可能永远不触发。本类覆写 dispatchKeyEvent，在派发给任何
 * 子视图之前先询问按键处理器，从而保证遥控器上/下/OK/删除键可靠触发。
 */
public class KeyRoot extends FrameLayout {
    private OnKeyListener agentKeyListener;

    public KeyRoot(Context c) { super(c); }
    public KeyRoot(Context c, AttributeSet a) { super(c, a); }
    public KeyRoot(Context c, AttributeSet a, int s) { super(c, a, s); }

    /** 设置按键处理器（在派发给子视图之前询问）。 */
    public void setAgentKeyListener(OnKeyListener l) { this.agentKeyListener = l; }

    @Override
    public boolean dispatchKeyEvent(KeyEvent event) {
        if (agentKeyListener != null
                && agentKeyListener.onKey(this, event.getKeyCode(), event)) {
            return true;
        }
        return super.dispatchKeyEvent(event);
    }
}
