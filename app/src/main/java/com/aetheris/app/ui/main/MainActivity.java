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

import com.aetheris.app.R;

public class MainActivity extends AppCompatActivity {
    public static final String EXTRA_TAB = "extra_tab";
    public static final String EXTRA_PREFILL_APP = "extra_prefill_app";

    public static final int TAB_TODAY = 0;
    public static final int TAB_FOCUS = 1;
    public static final int TAB_COMPANION = 2;
    public static final int TAB_APPS = 3;

    private int activeTab = -1;
    private String pendingCompanionPrefill = null;

    private FrameLayout[] pills;
    private ImageView[] icons;
    private TextView[] labels;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_main);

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

        findViewById(R.id.navToday).setOnClickListener(v -> {
            v.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK);
            selectTab(TAB_TODAY);
        });
        findViewById(R.id.navFocus).setOnClickListener(v -> {
            v.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK);
            selectTab(TAB_FOCUS);
        });
        findViewById(R.id.navCompanion).setOnClickListener(v -> {
            v.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK);
            selectTab(TAB_COMPANION);
        });
        findViewById(R.id.navApps).setOnClickListener(v -> {
            v.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK);
            selectTab(TAB_APPS);
        });

        handleIntentExtras(getIntent());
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

    public void openCompanionForApp(String appLabel) {
        pendingCompanionPrefill = appLabel;
        selectTab(TAB_COMPANION);
    }

    public void selectTab(int tab) {
        if (tab == activeTab && pendingCompanionPrefill == null) return;
        activeTab = tab;

        Fragment target;
        switch (tab) {
            case TAB_FOCUS:
                target = new FocusFragment();
                break;
            case TAB_COMPANION:
                target = new CompanionFragment();
                break;
            case TAB_APPS:
                target = new AppsFragment();
                break;
            case TAB_TODAY:
            default:
                target = new TodayFragment();
                break;
        }

        getSupportFragmentManager()
                .beginTransaction()
                .setCustomAnimations(android.R.anim.fade_in, android.R.anim.fade_out)
                .replace(R.id.fragmentContainer, target)
                .commitAllowingStateLoss();

        int teal = ContextCompat.getColor(this, R.color.aetheris_teal);
        int muted = ContextCompat.getColor(this, R.color.aetheris_ink_tertiary);
        for (int i = 0; i < 4; i++) {
            boolean selected = (i == tab);
            pills[i].setBackgroundResource(selected ? R.drawable.bg_pill_teal_soft : R.color.transparent);
            icons[i].setColorFilter(selected ? teal : muted);
            labels[i].setTextColor(selected ? teal : muted);
        }
    }
}
