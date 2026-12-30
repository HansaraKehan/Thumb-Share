package com.hansara.thumbshare;

import android.content.pm.ResolveInfo;
import android.graphics.drawable.Drawable;

public class TargetApp {
    public final String packageName;
    public final String activityName;
    public String label;
    public Drawable icon;
    public boolean pinned;
    public boolean hidden;
    public boolean labelNeedsResolve;
    public transient ResolveInfo resolveInfo;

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
