package com.zcshou.autoclick;

import java.io.Serializable;

public class ClickPointData implements Serializable {
    private int x;
    private int y;
    private int delayMs;  // 当前点到下一个点的延迟(ms)
    
    public ClickPointData() {}
    
    public ClickPointData(int x, int y, int delayMs) {
        this.x = x;
        this.y = y;
        this.delayMs = delayMs;
    }
    
    public int getX() { return x; }
    public void setX(int x) { this.x = x; }
    public int getY() { return y; }
    public void setY(int y) { this.y = y; }
    public int getDelayMs() { return delayMs; }
    public void setDelayMs(int delayMs) { this.delayMs = delayMs; }
}