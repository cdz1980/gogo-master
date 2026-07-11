package com.shangban.gogogo.autoclick;

import java.io.Serializable;

/**
 * 点击坐标点（合并了原 ClickPointData）
 */
public class ClickPoint implements Serializable {
    private int id;
    private int x;
    private int y;
    private int delayMs;        // 执行到此点的延迟/到下一个点的间隔(ms)
    private int touchDuration;  // 触摸时长(ms)，0表示使用全局设置

    public ClickPoint() {}

    public ClickPoint(int x, int y, int delayMs) {
        this.x = x;
        this.y = y;
        this.delayMs = delayMs;
        this.touchDuration = 0;
    }

    public ClickPoint(int x, int y, int delayMs, int touchDuration) {
        this.x = x;
        this.y = y;
        this.delayMs = delayMs;
        this.touchDuration = touchDuration;
    }

    public int getId() { return id; }
    public void setId(int id) { this.id = id; }
    public int getX() { return x; }
    public void setX(int x) { this.x = x; }
    public int getY() { return y; }
    public void setY(int y) { this.y = y; }
    public int getDelayMs() { return delayMs; }
    public void setDelayMs(int delayMs) { this.delayMs = delayMs; }
    public int getTouchDuration() { return touchDuration; }
    public void setTouchDuration(int touchDuration) { this.touchDuration = touchDuration; }

    @Override
    public String toString() {
        return "ClickPoint{" +
                "id=" + id +
                ", x=" + x +
                ", y=" + y +
                ", delayMs=" + delayMs +
                ", touchDuration=" + touchDuration +
                '}';
    }
}
