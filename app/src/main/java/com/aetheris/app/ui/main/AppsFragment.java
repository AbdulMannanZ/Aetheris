package com.aetheris.app.ui.main;

import android.app.AlertDialog;
import android.content.Intent;
import android.graphics.Typeface;
import android.os.Bundle;
import android.text.Editable;
import android.text.TextWatcher;
import android.view.HapticFeedbackConstants;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.EditText;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.SeekBar;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.content.ContextCompat;
import androidx.fragment.app.Fragment;

import com.aetheris.app.R;
import com.aetheris.app.data.AetherisStore;
import com.aetheris.app.model.GuardedApp;
import com.aetheris.app.ui.onboarding.OnboardingActivity;
import com.aetheris.app.ui.recap.WeeklyRecapActivity;
import com.aetheris.app.util.FormatUtil;
import com.aetheris.app.util.PermissionHelper;
import com.aetheris.app.util.UsageTracker;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

public class AppsFragment extends Fragment {
    private AetherisStore store;
    private List<UsageTracker.InstalledApp> allInstalled = new ArrayList<>();

    private TextView tvPermUsage, tvPermAccess, tvPermNotif;
    private TextView btnGentle, btnBalanced, btnFirm;
    private EditText etGeminiKey, etSearchApps;
    private LinearLayout allAppsContainer;

    @Nullable
    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container,
                             @Nullable Bundle savedInstanceState) {
        return inflater.inflate(R.layout.fragment_apps, container, false);
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        store = AetherisStore.get(requireContext());

        tvPermUsage = view.findViewById(R.id.tvPermUsageStatus);
        tvPermAccess = view.findViewById(R.id.tvPermAccessStatus);
        tvPermNotif = view.findViewById(R.id.tvPermNotifStatus);
        btnGentle = view.findViewById(R.id.btnStrictGentle);
        btnBalanced = view.findViewById(R.id.btnStrictBalanced);
        btnFirm = view.findViewById(R.id.btnStrictFirm);
        etGeminiKey = view.findViewById(R.id.etGeminiKey);
        etSearchApps = view.findViewById(R.id.etSearchApps);
        allAppsContainer = view.findViewById(R.id.allAppsContainer);

        view.findViewById(R.id.btnRecapFromApps).setOnClickListener(v ->
                startActivity(new Intent(requireContext(), WeeklyRecapActivity.class)));

        view.findViewById(R.id.rowPermUsage).setOnClickListener(v ->
                PermissionHelper.openUsageAccessSettings(requireContext()));
        view.findViewById(R.id.rowPermAccessibility).setOnClickListener(v ->
                PermissionHelper.openAccessibilitySettings(requireContext()));
        view.findViewById(R.id.rowPermNotifications).setOnClickListener(v ->
                PermissionHelper.openAppNotificationSettings(requireContext()));

        btnGentle.setOnClickListener(v -> {
            store.setStrictness(AetherisStore.STRICTNESS_GENTLE);
            updateStrictnessUi();
        });
        btnBalanced.setOnClickListener(v -> {
            store.setStrictness(AetherisStore.STRICTNESS_BALANCED);
            updateStrictnessUi();
        });
        btnFirm.setOnClickListener(v -> {
            store.setStrictness(AetherisStore.STRICTNESS_FIRM);
            updateStrictnessUi();
        });

        etGeminiKey.setText(store.getGeminiApiKey());
        view.findViewById(R.id.btnSaveKey).setOnClickListener(v -> {
            String key = etGeminiKey.getText().toString().trim();
            store.setGeminiApiKey(key);
            Toast.makeText(requireContext(),
                    key.isEmpty() ? "Switched to built-in offline AI" : "Gemini API key saved locally",
                    Toast.LENGTH_SHORT).show();
        });

        view.findViewById(R.id.btnReplayOnboarding).setOnClickListener(v -> {
            Intent i = new Intent(requireContext(), OnboardingActivity.class);
            i.putExtra(OnboardingActivity.EXTRA_REPLAY, true);
            startActivity(i);
        });

        allInstalled = UsageTracker.getLaunchableApps(requireContext());
        etSearchApps.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int start, int count, int after) {}
            @Override public void afterTextChanged(Editable s) {}
            @Override
            public void onTextChanged(CharSequence s, int start, int before, int count) {
                renderAppsList(s.toString());
            }
        });
    }

    @Override
    public void onResume() {
        super.onResume();
        updatePermissionBadges();
        updateStrictnessUi();
        renderAppsList(etSearchApps.getText().toString());
    }

    private void updatePermissionBadges() {
        stylePermBadge(tvPermUsage, PermissionHelper.hasUsageAccess(requireContext()));
        stylePermBadge(tvPermAccess, PermissionHelper.isAccessibilityEnabled(requireContext()));
        stylePermBadge(tvPermNotif, PermissionHelper.hasNotificationPermission(requireContext()));
    }

    private void stylePermBadge(TextView badge, boolean granted) {
        badge.setText(granted ? "Active" : "Enable");
        badge.setBackgroundResource(granted ? R.drawable.bg_pill_teal_soft : R.drawable.bg_pill_coral_soft);
        badge.setTextColor(ContextCompat.getColor(requireContext(),
                granted ? R.color.aetheris_teal : R.color.aetheris_coral_dark));
    }

    private void updateStrictnessUi() {
        String s = store.getStrictness();
        styleStrictBtn(btnGentle, AetherisStore.STRICTNESS_GENTLE.equals(s));
        styleStrictBtn(btnBalanced, AetherisStore.STRICTNESS_BALANCED.equals(s));
        styleStrictBtn(btnFirm, AetherisStore.STRICTNESS_FIRM.equals(s));
    }

    private void styleStrictBtn(TextView btn, boolean selected) {
        btn.setBackgroundResource(selected ? R.drawable.bg_chip_selected : R.drawable.bg_chip_unselected);
        btn.setTextColor(ContextCompat.getColor(requireContext(), selected ? R.color.white : R.color.aetheris_ink));
    }

    private void renderAppsList(String query) {
        allAppsContainer.removeAllViews();
        String q = query == null ? "" : query.trim().toLowerCase(Locale.US);

        for (UsageTracker.InstalledApp app : allInstalled) {
            if (!q.isEmpty() && !app.label.toLowerCase(Locale.US).contains(q)
                    && !app.packageName.toLowerCase(Locale.US).contains(q)) {
                continue;
            }
            GuardedApp guarded = store.getGuardedApp(app.packageName);
            boolean isGuarded = guarded != null;

            LinearLayout row = new LinearLayout(requireContext());
            row.setOrientation(LinearLayout.HORIZONTAL);
            row.setGravity(android.view.Gravity.CENTER_VERTICAL);
            row.setBackgroundResource(R.drawable.bg_card);
            row.setPadding(dp(14), dp(12), dp(14), dp(12));
            LinearLayout.LayoutParams rlp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            rlp.bottomMargin = dp(8);
            row.setLayoutParams(rlp);

            ImageView icon = new ImageView(requireContext());
            icon.setLayoutParams(new LinearLayout.LayoutParams(dp(36), dp(36)));
            icon.setImageDrawable(UsageTracker.loadAppIcon(requireContext(), app.packageName));
            row.addView(icon);

            LinearLayout textCol = new LinearLayout(requireContext());
            textCol.setOrientation(LinearLayout.VERTICAL);
            LinearLayout.LayoutParams tclp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
            tclp.setMarginStart(dp(12));
            textCol.setLayoutParams(tclp);

            TextView tvName = new TextView(requireContext());
            tvName.setText(app.label);
            tvName.setTextSize(14.5f);
            tvName.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
            tvName.setTextColor(ContextCompat.getColor(requireContext(), R.color.aetheris_ink));
            textCol.addView(tvName);

            TextView tvSub = new TextView(requireContext());
            tvSub.setText(isGuarded ? (FormatUtil.formatMinutesCompact(guarded.thresholdMinutes) + " daily limit") : "Tap to guard");
            tvSub.setTextSize(12f);
            tvSub.setTextColor(ContextCompat.getColor(requireContext(),
                    isGuarded ? R.color.aetheris_teal : R.color.aetheris_ink_tertiary));
            textCol.addView(tvSub);
            row.addView(textCol);

            TextView togglePill = new TextView(requireContext());
            togglePill.setText(isGuarded ? "Guarded" : "Add");
            togglePill.setTextSize(12f);
            togglePill.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
            togglePill.setPadding(dp(13), dp(6), dp(13), dp(6));
            togglePill.setBackgroundResource(isGuarded ? R.drawable.bg_chip_selected : R.drawable.bg_pill_neutral);
            togglePill.setTextColor(ContextCompat.getColor(requireContext(),
                    isGuarded ? R.color.white : R.color.aetheris_ink_secondary));
            row.addView(togglePill);

            row.setOnClickListener(v -> {
                v.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK);
                if (isGuarded) {
                    showEditOrRemoveDialog(guarded);
                } else {
                    showAddWithLimitDialog(app);
                }
            });

            allAppsContainer.addView(row);
        }
    }

    private void showAddWithLimitDialog(UsageTracker.InstalledApp app) {
        final int[] limit = {45};
        View content = buildThresholdPicker(limit);
        new AlertDialog.Builder(requireContext())
                .setTitle("Guard " + app.label)
                .setView(content)
                .setPositiveButton("Guard app", (d, w) -> {
                    store.upsertGuardedApp(new GuardedApp(app.packageName, app.label, limit[0], true));
                    renderAppsList(etSearchApps.getText().toString());
                })
                .setNegativeButton("Cancel", null)
                .show();
    }

    private void showEditOrRemoveDialog(GuardedApp app) {
        final int[] limit = {app.thresholdMinutes};
        View content = buildThresholdPicker(limit);
        new AlertDialog.Builder(requireContext())
                .setTitle(app.label + " limit")
                .setView(content)
                .setPositiveButton("Update", (d, w) -> {
                    app.thresholdMinutes = limit[0];
                    store.upsertGuardedApp(app);
                    renderAppsList(etSearchApps.getText().toString());
                })
                .setNeutralButton("Unguard", (d, w) -> {
                    store.removeGuardedApp(app.packageName);
                    renderAppsList(etSearchApps.getText().toString());
                })
                .setNegativeButton("Cancel", null)
                .show();
    }

    private View buildThresholdPicker(int[] holder) {
        LinearLayout box = new LinearLayout(requireContext());
        box.setOrientation(LinearLayout.VERTICAL);
        int pad = dp(20);
        box.setPadding(pad, pad, pad, pad / 2);

        TextView tv = new TextView(requireContext());
        tv.setText(FormatUtil.formatMinutesLong(holder[0]) + " per day");
        tv.setTextSize(17f);
        tv.setTextColor(ContextCompat.getColor(requireContext(), R.color.aetheris_teal));
        box.addView(tv);

        SeekBar sb = new SeekBar(requireContext());
        sb.setMax(35); // 5 to 180m in 5m increments
        sb.setProgress(Math.max(0, (holder[0] - 5) / 5));
        sb.setPadding(0, dp(12), 0, dp(8));
        sb.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override
            public void onProgressChanged(SeekBar seekBar, int progress, boolean fromUser) {
                holder[0] = 5 + (progress * 5);
                tv.setText(FormatUtil.formatMinutesLong(holder[0]) + " per day");
            }
            @Override public void onStartTrackingTouch(SeekBar seekBar) {}
            @Override public void onStopTrackingTouch(SeekBar seekBar) {}
        });
        box.addView(sb);
        return box;
    }

    private int dp(int v) {
        return Math.round(v * getResources().getDisplayMetrics().density);
    }
}
