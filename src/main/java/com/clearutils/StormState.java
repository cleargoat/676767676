package com.clearutils;

public class StormState {
    public static final StormState SERVER = new StormState();
    public static final StormState CLIENT = new StormState();

    public boolean active;
    public String dim = "";
    public double cx, cz, r0, r1;
    public long start, dur = 1;

    public double radius(double now) {
        double t = Math.min(1.0, Math.max(0.0, (now - start) / (double) dur));
        return r0 + (r1 - r0) * t;
    }
}
