package com.hansara.thumbshare;

import android.app.Activity;
import android.graphics.Color;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.ViewGroup;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public class ArrangeAppsActivity extends Activity {
    private Prefs prefs;
    private boolean isShareMode = true;
    private List<TargetApp> apps = new ArrayList<>();
    private LinearLayout listContainer;
    private TextView tabShare;
    private TextView tabOpen;
    private ExecutorService executor;
    private Handler mainHandler;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        prefs = new Prefs(this);
        executor = Executors.newSingleThreadExecutor();
        mainHandler = new Handler(Looper.getMainLooper());
        buildUi();
        loadApps();
    }

    private void buildUi() {
        int accent = prefs.getAccentColor();
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(UiHelper.BG_PRIMARY);
        int p = UiHelper.dp(this, 16);
        root.setPadding(p, p, p, p);

        // Top bar
        LinearLayout topBar = new LinearLayout(this);
        topBar.setOrientation(LinearLayout.HORIZONTAL);
        topBar.setGravity(Gravity.CENTER_VERTICAL);
        topBar.setPadding(0, 0, 0, UiHelper.dp(this, 12));

        TextView backBtn = UiHelper.makeChipButton(this, "Back", UiHelper.BG_ELEVATED, UiHelper.TEXT_PRIMARY);
        backBtn.setOnClickListener(v -> finish());
        topBar.addView(backBtn);

        TextView title = new TextView(this);
        title.setText("Arrange & Hide Apps");
        title.setTextColor(UiHelper.TEXT_PRIMARY);
        title.setTextSize(TypedValue.COMPLEX_UNIT_SP, 18);
        LinearLayout.LayoutParams tLp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        tLp.leftMargin = UiHelper.dp(this, 12);
        title.setLayoutParams(tLp);
        topBar.addView(title);

        TextView resetBtn = UiHelper.makeChipButton(this, "Reset", UiHelper.BG_ELEVATED, UiHelper.TEXT_SECONDARY);
        resetBtn.setOnClickListener(v -> {
            prefs.setAppOrder(isShareMode, new ArrayList<>());
            prefs.setPinnedApps(isShareMode, Collections.emptySet());
            prefs.setHiddenApps(isShareMode, Collections.emptySet());
            Toast.makeText(this, "Order & hidden apps reset", Toast.LENGTH_SHORT).show();
            loadApps();
        });
        topBar.addView(resetBtn);
        root.addView(topBar);

        // Share / Open With tabs
        LinearLayout tabs = new LinearLayout(this);
        tabs.setOrientation(LinearLayout.HORIZONTAL);
        tabs.setPadding(0, 0, 0, UiHelper.dp(this, 12));

        tabShare = UiHelper.makeChipButton(this, "Share Menu", accent, Color.WHITE);
        tabOpen = UiHelper.makeChipButton(this, "Open With Menu", UiHelper.BG_SURFACE, UiHelper.TEXT_SECONDARY);

        LinearLayout.LayoutParams lp1 = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        lp1.rightMargin = UiHelper.dp(this, 6);
        tabShare.setLayoutParams(lp1);

        LinearLayout.LayoutParams lp2 = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        lp2.leftMargin = UiHelper.dp(this, 6);
        tabOpen.setLayoutParams(lp2);

        tabShare.setOnClickListener(v -> {
            isShareMode = true;
            updateTabStyle();
            loadApps();
        });
        tabOpen.setOnClickListener(v -> {
            isShareMode = false;
            updateTabStyle();
            loadApps();
        });

        tabs.addView(tabShare);
        tabs.addView(tabOpen);
        root.addView(tabs);

        ScrollView sv = new ScrollView(this);
        listContainer = new LinearLayout(this);
        listContainer.setOrientation(LinearLayout.VERTICAL);
        sv.addView(listContainer);
        root.addView(sv, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));

        setContentView(root);
    }

    private void updateTabStyle() {
        int accent = prefs.getAccentColor();
        if (isShareMode) {
            tabShare.setBackground(UiHelper.roundRect(accent, 18, accent, 1, this));
            tabShare.setTextColor(Color.WHITE);
            tabOpen.setBackground(UiHelper.roundRect(UiHelper.BG_SURFACE, 18, UiHelper.BORDER_SUBTLE, 1, this));
            tabOpen.setTextColor(UiHelper.TEXT_SECONDARY);
        } else {
            tabOpen.setBackground(UiHelper.roundRect(accent, 18, accent, 1, this));
            tabOpen.setTextColor(Color.WHITE);
            tabShare.setBackground(UiHelper.roundRect(UiHelper.BG_SURFACE, 18, UiHelper.BORDER_SUBTLE, 1, this));
            tabShare.setTextColor(UiHelper.TEXT_SECONDARY);
        }
    }

    private void loadApps() {
        listContainer.removeAllViews();
        TextView loading = new TextView(this);
        loading.setText("Loading installed targets…");
        loading.setTextColor(UiHelper.TEXT_SECONDARY);
        loading.setPadding(0, UiHelper.dp(this, 24), 0, 0);
        loading.setGravity(Gravity.CENTER);
        listContainer.addView(loading);

        executor.execute(() -> {
            List<TargetApp> resolved = IntentForwarder.resolveTargets(this, null, isShareMode, true);
            mainHandler.post(() -> {
                if (isFinishing() || isDestroyed()) return;
                apps = resolved;
                renderList();
            });
        });
    }

    private void renderList() {
        listContainer.removeAllViews();
        int accent = prefs.getAccentColor();

        for (int i = 0; i < apps.size(); i++) {
            final int idx = i;
            final TargetApp app = apps.get(i);

            LinearLayout row = new LinearLayout(this);
            row.setOrientation(LinearLayout.HORIZONTAL);
            row.setGravity(Gravity.CENTER_VERTICAL);
            row.setBackground(UiHelper.roundRect(
                    app.hidden ? Color.parseColor("#161616") : UiHelper.BG_SURFACE,
                    12, UiHelper.BORDER_SUBTLE, 1, this));
            int pad = UiHelper.dp(this, 10);
            row.setPadding(pad, pad, pad, pad);
            LinearLayout.LayoutParams rLp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            rLp.bottomMargin = UiHelper.dp(this, 8);
            row.setLayoutParams(rLp);

            ImageView iv = new ImageView(this);
            iv.setImageDrawable(app.icon);
            iv.setAlpha(app.hidden ? 0.35f : 1f);
            LinearLayout.LayoutParams ivLp = new LinearLayout.LayoutParams(UiHelper.dp(this, 36), UiHelper.dp(this, 36));
            ivLp.rightMargin = UiHelper.dp(this, 10);
            iv.setLayoutParams(ivLp);
            row.addView(iv);

            TextView label = new TextView(this);
            label.setText(app.label + (app.pinned ? " ★" : "") + (app.hidden ? " (Hidden)" : ""));
            label.setTextColor(app.hidden ? UiHelper.TEXT_SECONDARY : UiHelper.TEXT_PRIMARY);
            label.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14);
            label.setLayoutParams(new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
            row.addView(label);

            TextView upBtn = makeMiniBtn("▲", UiHelper.BG_ELEVATED, UiHelper.TEXT_PRIMARY);
            upBtn.setOnClickListener(v -> {
                if (idx > 0) {
                    Collections.swap(apps, idx, idx - 1);
                    persistOrder();
                    renderList();
                }
            });
            row.addView(upBtn);

            TextView dnBtn = makeMiniBtn("▼", UiHelper.BG_ELEVATED, UiHelper.TEXT_PRIMARY);
            dnBtn.setOnClickListener(v -> {
                if (idx < apps.size() - 1) {
                    Collections.swap(apps, idx, idx + 1);
                    persistOrder();
                    renderList();
                }
            });
            row.addView(dnBtn);

            TextView pinBtn = makeMiniBtn("★",
                    app.pinned ? accent : UiHelper.BG_ELEVATED,
                    app.pinned ? Color.WHITE : UiHelper.TEXT_SECONDARY);
            pinBtn.setOnClickListener(v -> {
                app.pinned = !app.pinned;
                Set<String> pinned = prefs.getPinnedApps(isShareMode);
                if (app.pinned) pinned.add(app.getKey());
                else pinned.remove(app.getKey());
                prefs.setPinnedApps(isShareMode, pinned);
                renderList();
            });
            row.addView(pinBtn);

            TextView hideBtn = makeMiniBtn(app.hidden ? "Show" : "Hide",
                    UiHelper.BG_ELEVATED,
                    app.hidden ? accent : UiHelper.TEXT_SECONDARY);
            hideBtn.setOnClickListener(v -> {
                app.hidden = !app.hidden;
                Set<String> hidden = prefs.getHiddenApps(isShareMode);
                if (app.hidden) hidden.add(app.getKey());
                else hidden.remove(app.getKey());
                prefs.setHiddenApps(isShareMode, hidden);
                renderList();
            });
            row.addView(hideBtn);

            listContainer.addView(row);
        }
    }

    private TextView makeMiniBtn(String text, int bg, int fg) {
        TextView tv = new TextView(this);
        tv.setText(text);
        tv.setTextColor(fg);
        tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
        tv.setGravity(Gravity.CENTER);
        tv.setPadding(UiHelper.dp(this, 8), UiHelper.dp(this, 6), UiHelper.dp(this, 8), UiHelper.dp(this, 6));
        tv.setBackground(UiHelper.roundRect(bg, 8, UiHelper.BORDER_SUBTLE, 1, this));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.leftMargin = UiHelper.dp(this, 4);
        tv.setLayoutParams(lp);
        return tv;
    }

    private void persistOrder() {
        List<String> keys = new ArrayList<>();
        for (TargetApp a : apps) keys.add(a.getKey());
        prefs.setAppOrder(isShareMode, keys);
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        if (executor != null) executor.shutdownNow();
    }
}
