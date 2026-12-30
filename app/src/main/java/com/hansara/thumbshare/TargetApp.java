package com.hansara.thumbshare;

import android.graphics.drawable.Drawable;

public class TargetApp {
    public final String packageName;
    public final String activityName;
    public final String label;
    public Drawable icon;
    public boolean pinned;
    public boolean hidden;

    public TargetApp(String packageName, String activityName, String label, Drawable icon) {
        this.packageName = packageName;
        this.activityName = activityName;
        this.label = label;
        this.icon = icon;
    }

    public String getKey() {
        return packageName + "/" + activityName;
    }
}
