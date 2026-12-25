package com.aetheris.app.ui.guard;

import android.content.Intent;
import android.os.Bundle;
import android.view.HapticFeedbackConstants;
import android.widget.ImageView;
import android.widget.TextView;

import androidx.appcompat.app.AppCompatActivity;

import com.aetheris.app.R;
import com.aetheris.app.ai.AetherisAiEngine;
import com.aetheris.app.data.AetherisStore;
import com.aetheris.app.ui.main.MainActivity;
import com.aetheris.app.util.FormatUtil;
import com.aetheris.app.util.NotificationHelper;
import com.aetheris.app.util.UsageTracker;

public class BlockOverlayActivity extends AppCompatActivity {
    public static final String EXTRA_PACKAGE_NAME = "pkg";
    public static final String EXTRA_APP_LABEL = "label";
    public static final String EXTRA_GROUP_NAME = "group_name";
    public static final String EXTRA_THRESHOLD_MINS = "threshold";
    public static final String EXTRA_USED_MINS = "used";
    public static final String EXTRA_FOCUS_LOCK = "focus_lock";

    private String pkg;
    private String appLabel;
    private String groupName;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_block_overlay);

        pkg = getIntent().getStringExtra(EXTRA_PACKAGE_NAME);
        appLabel = getIntent().getStringExtra(EXTRA_APP_LABEL);
        groupName = getIntent().getStringExtra(EXTRA_GROUP_NAME);
        int threshold = getIntent().getIntExtra(EXTRA_THRESHOLD_MINS, 30);
        int used = getIntent().getIntExtra(EXTRA_USED_MINS, 0);
        boolean focusLock = getIntent().getBooleanExtra(EXTRA_FOCUS_LOCK, false);

        if (appLabel == null || appLabel.isEmpty()) appLabel = "this app";

        ImageView ivIcon = findViewById(R.id.ivBlockedAppIcon);
        TextView tvBadge = findViewById(R.id.tvShieldBadge);
        TextView tvTitle = findViewById(R.id.tvBlockedTitle);
        TextView tvSubtitle = findViewById(R.id.tvBlockedSubtitle);
        TextView tvOffline = findViewById(R.id.tvOfflineSuggestion);

        ivIcon.setImageDrawable(UsageTracker.loadAppIcon(this, pkg));

        if (focusLock) {
            long rem = Math.max(0, AetherisStore.get(this).getFocusEndMillis() - System.currentTimeMillis());
            tvBadge.setText("FOCUS SESSION ACTIVE");
            tvTitle.setText("Stay with your block");
            tvSubtitle.setText(appLabel + " is resting until your focus timer ends ("
                    + FormatUtil.formatCountdown(rem) + " left).");
        } else {
            String badgeLabel = (groupName != null && !groupName.isEmpty())
                    ? groupName.toUpperCase() + " LIMIT REACHED"
                    : "THRESHOLD REACHED";
            tvBadge.setText(badgeLabel);
            tvTitle.setText("Pause for a breath");
            String scope = (groupName != null && !groupName.isEmpty())
                    ? "your " + groupName + " group"
                    : appLabel;
            tvSubtitle.setText("You've spent " + FormatUtil.formatMinutesLong(used)
                    + " in " + scope + " today (limit: " + FormatUtil.formatMinutesLong(threshold) + ").");
        }

        AetherisAiEngine helper = new AetherisAiEngine(this);
        tvOffline.setText(helper.randomOfflineIdea());
        helper.shutdown();

        findViewById(R.id.btnStepAway).setOnClickListener(v -> {
            v.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK);
            AetherisStore.get(this).recordHold(pkg, 15);
            NotificationHelper.maybeShowMilestoneNotification(this);
            goHome();
        });

        findViewById(R.id.btnAskAetherisPass).setOnClickListener(v -> {
            Intent main = new Intent(this, MainActivity.class);
            main.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP);
            main.putExtra(MainActivity.EXTRA_TAB, MainActivity.TAB_COMPANION);
            main.putExtra(MainActivity.EXTRA_PREFILL_APP, appLabel);
            startActivity(main);
            finish();
        });
    }

    @Override
    public void onBackPressed() {
        goHome();
    }

    private void goHome() {
        Intent home = new Intent(Intent.ACTION_MAIN);
        home.addCategory(Intent.CATEGORY_HOME);
        home.setFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        startActivity(home);
        finish();
    }
}
