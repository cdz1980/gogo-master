package com.shangban.gogogo.autoclick;

import java.io.Serializable;
import java.util.ArrayList;
import java.util.List;

public class ClickGroup implements Serializable {
    public static final int DEFAULT_LOOP_INTERVAL = 330;   // 循环间隔(秒)
    public static final int DEFAULT_POINT_DELAY = 1000;    // 默认点间延迟(ms)

    private String name;                    // 组名称
    private List<ClickPoint> points;    // 坐标点列表
    private int loopInterval;               // 循环间隔(秒)
    private int defaultPointDelay;          // 默认点间延迟(ms)

    public ClickGroup() {
        this.name = "新组";
        this.points = new ArrayList<>();
        this.loopInterval = DEFAULT_LOOP_INTERVAL;
        this.defaultPointDelay = DEFAULT_POINT_DELAY;
    }

    public ClickGroup(String name) {
        this.name = name;
        this.points = new ArrayList<>();
        this.loopInterval = DEFAULT_LOOP_INTERVAL;
        this.defaultPointDelay = DEFAULT_POINT_DELAY;
    }
    
    public String getName() { return name; }
    public void setName(String name) { this.name = name; }
    
    public List<ClickPoint> getPoints() { return points; }
    public void setPoints(List<ClickPoint> points) { this.points = points; }
    
    public void addPoint(ClickPoint point) { this.points.add(point); }
    public void addPoint(int x, int y, int delayMs) { this.points.add(new ClickPoint(x, y, delayMs)); }
    
    public void removePoint(int index) {
        if (index >= 0 && index < points.size()) {
            points.remove(index);
        }
    }
    
    public int getLoopInterval() { return loopInterval; }
    public void setLoopInterval(int loopInterval) { this.loopInterval = loopInterval; }
    
    public int getDefaultPointDelay() { return defaultPointDelay; }
    public void setDefaultPointDelay(int defaultPointDelay) { this.defaultPointDelay = defaultPointDelay; }
    
    public int getPointCount() { return points.size(); }
    public boolean isEmpty() { return points.isEmpty(); }
}