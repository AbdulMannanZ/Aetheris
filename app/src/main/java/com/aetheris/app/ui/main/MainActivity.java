package com.aetheris.app.ui.main;

import android.content.Intent;
import android.os.Bundle;
import android.view.HapticFeedbackConstants;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.TextView;

import androidx.appcompat.app.AppCompatActivity;
import androidx.core.content.ContextCompat;
import androidx.fragment.app.Fragment;
import androidx.fragment.app.FragmentTransaction;

import com.aetheris.app.R;
import com.aetheris.app.util.UsageTracker;

/**
 * Main shell with INSTANT zero-lag tab switching using cached show/hide fragments
 * and background pre-loaded installed app list.
 */
public class MainActivity extends AppCompatActivity {
    public static final String EXTRA_TAB = "extra_tab";
    public static final String EXTRA_PREFILL_APP = "extra_prefill_app";

    public static final int TAB_TODAY = 0;
    public static final int TAB_FOCUS = 1;
    public static final int TAB_COMPANION = 2;
    public static final int TAB_APPS = 3;

    private int activeTab = -1;
    private String pendingCompanionPrefill = null;
    private final Fragment[] fragments = new Fragment[4];

    private FrameLayout[] pills;
    private ImageView[] icons;
    private TextView[] labels;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_main);

        // Pre-warm installed apps & icons off the main thread immediately!
        UsageTracker.preloadAppsAsync(this);

        pills = new FrameLayout[]{
                findViewById(R.id.navPillToday),
                findViewById(R.id.navPillFocus),
                findViewById(R.id.navPillCompanion),
                findViewById(R.id.navPillApps)
        };
        icons = new ImageView[]{
                findViewById(R.id.navIconToday),
                findViewById(R.id.navIconFocus),
                findViewById(R.id.navIconCompanion),
                findViewById(R.id.navIconApps)
        };
        labels = new TextView[]{
                findViewById(R.id.navLabelToday),
                findViewById(R.id.navLabelFocus),
                findViewById(R.id.navLabelCompanion),
                findViewById(R.id.navLabelApps)
        };

        // Keep all 4 fragments cached & attached via show/hide for instant 0ms switching
        if (savedInstanceState == null) {
            fragments[TAB_TODAY] = new TodayFragment();
            fragments[TAB_FOCUS] = new FocusFragment();
            fragments[TAB_COMPANION] = new CompanionFragment();
            fragments[TAB_APPS] = new AppsFragment();

            getSupportFragmentManager().beginTransaction()
                    .add(R.id.fragmentContainer, fragments[TAB_TODAY], "tab0")
                    .add(R.id.fragmentContainer, fragments[TAB_FOCUS], "tab1").hide(fragments[TAB_FOCUS])
                    .add(R.id.fragmentContainer, fragments[TAB_COMPANION], "tab2").hide(fragments[TAB_COMPANION])
                    .add(R.id.fragmentContainer, fragments[TAB_APPS], "tab3").hide(fragments[TAB_APPS])
                    .commitNow();
        } else {
            for (int i = 0; i < 4; i++) {
                fragments[i] = getSupportFragmentManager().findFragmentByTag("tab" + i);
            }
        }

        findViewById(R.id.navToday).setOnClickListener(v -> onTabClick(v, TAB_TODAY));
        findViewById(R.id.navFocus).setOnClickListener(v -> onTabClick(v, TAB_FOCUS));
        findViewById(R.id.navCompanion).setOnClickListener(v -> onTabClick(v, TAB_COMPANION));
        findViewById(R.id.navApps).setOnClickListener(v -> onTabClick(v, TAB_APPS));

        handleIntentExtras(getIntent());
    }

    private void onTabClick(android.view.View v, int tab) {
        v.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK);
        selectTab(tab);
    }

    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        setIntent(intent);
        handleIntentExtras(intent);
    }

    private void handleIntentExtras(Intent intent) {
        int tab = intent != null ? intent.getIntExtra(EXTRA_TAB, TAB_TODAY) : TAB_TODAY;
        String prefill = intent != null ? intent.getStringExtra(EXTRA_PREFILL_APP) : null;
        if (prefill != null && !prefill.isEmpty()) {
            pendingCompanionPrefill = prefill;
            tab = TAB_COMPANION;
        }
        selectTab(tab);
    }

    public String consumeCompanionPrefill() {
        String p = pendingCompanionPrefill;
        pendingCompanionPrefill = null;
        return p;
    }

    public void openCompanionForApp(String label) {
        pendingCompanionPrefill = label;
        selectTab(TAB_COMPANION);
        if (fragments[TAB_COMPANION] instanceof CompanionFragment) {
            ((CompanionFragment) fragments[TAB_COMPANION]).applyPendingPrefill();
        }
    }

    public void selectTab(int tab) {
        if (tab < 0 || tab >= 4) tab = TAB_TODAY;
        FragmentTransaction tx = getSupportFragmentManager().beginTransaction();
        for (int i = 0; i < 4; i++) {
            if (fragments[i] == null) continue;
            if (i == tab) {
                tx.show(fragments[i]);
            } else {
                tx.hide(fragments[i]);
            }
        }
        tx.commitNowAllowingStateLoss();
        activeTab = tab;

        // Refresh dynamic tab state immediately when revealed
        if (tab == TAB_TODAY && fragments[TAB_TODAY] instanceof TodayFragment) {
            ((TodayFragment) fragments[TAB_TODAY]).refreshIfVisible();
        } else if (tab == TAB_COMPANION && fragments[TAB_COMPANION] instanceof CompanionFragment) {
            ((CompanionFragment) fragments[TAB_COMPANION]).refreshModeBadgeAndPrompts();
        } else if (tab == TAB_APPS && fragments[TAB_APPS] instanceof AppsFragment) {
            ((AppsFragment) fragments[TAB_APPS]).refreshGroupsUi();
        }

        int primary = ContextCompat.getColor(this, R.color.aetheris_teal);
        int muted = ContextCompat.getColor(this, R.color.aetheris_ink_tertiary);
        for (int i = 0; i < 4; i++) {
            boolean selected = (i == tab);
            pills[i].setBackgroundResource(selected ? R.drawable.bg_pill_teal_soft : R.color.transparent);
            icons[i].setColorFilter(selected ? primary : muted);
            labels[i].setTextColor(selected ? primary : muted);
            if (selected) {
                pills[i].setScaleX(0.9f);
                pills[i].setScaleY(0.9f);
                pills[i].animate().scaleX(1f).scaleY(1f).setDuration(120).start();
            }
        }
    }
}
