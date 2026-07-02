package com.zcshou.autoclick;

import java.io.Serializable;
import java.util.ArrayList;
import java.util.List;

public class ClickGroup implements Serializable {
    private String name;                    // 组名称
    private List<ClickPointData> points;    // 坐标点列表
    private int loopInterval;               // 循环间隔(秒)，默认330秒
    private int defaultPointDelay;          // 默认点间延迟(ms)，默认1000ms
    
    public ClickGroup() {
        this.name = "新组";
        this.points = new ArrayList<>();
        this.loopInterval = 330;
        this.defaultPointDelay = 1000;
    }
    
    public ClickGroup(String name) {
        this.name = name;
        this.points = new ArrayList<>();
        this.loopInterval = 330;
        this.defaultPointDelay = 1000;
    }
    
    public String getName() { return name; }
    public void setName(String name) { this.name = name; }
    
    public List<ClickPointData> getPoints() { return points; }
    public void setPoints(List<ClickPointData> points) { this.points = points; }
    
    public void addPoint(ClickPointData point) { this.points.add(point); }
    public void addPoint(int x, int y, int delayMs) { this.points.add(new ClickPointData(x, y, delayMs)); }
    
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