package com.aetheris.app.ui.main;

import android.app.Dialog;
import android.content.Context;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.ColorDrawable;
import android.text.Editable;
import android.text.TextWatcher;
import android.view.HapticFeedbackConstants;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.widget.EditText;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.SeekBar;
import android.widget.TextView;
import android.widget.Toast;

import androidx.core.content.ContextCompat;

import com.aetheris.app.R;
import com.aetheris.app.data.AetherisStore;
import com.aetheris.app.model.AppGroup;
import com.aetheris.app.util.FormatUtil;
import com.aetheris.app.util.UsageTracker;
import com.google.android.material.button.MaterialButton;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Clean, reusable dialog for creating or editing a custom named AppGroup
 * (name + shared daily limit + searchable installed apps picker).
 */
public class GroupEditorDialog {
    public interface OnSavedListener {
        void onSaved();
    }

    private static final String[] NAME_SUGGESTIONS = {
            "Social", "Games", "Video", "Browsers", "Study", "Shopping"
    };
    private static final int[] LIMIT_PRESETS = {15, 30, 45, 60, 90};

    public static void show(Context context, AppGroup existing, OnSavedListener listener) {
        AetherisStore store = AetherisStore.get(context);
        boolean isEdit = (existing != null);
        AppGroup working = isEdit ? existing : new AppGroup("", 45);

        Dialog dialog = new Dialog(context);
        dialog.requestWindowFeature(Window.FEATURE_NO_TITLE);
        View view = LayoutInflater.from(context).inflate(R.layout.dialog_group_editor, null);
        dialog.setContentView(view);
        if (dialog.getWindow() != null) {
            dialog.getWindow().setLayout(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            dialog.getWindow().setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
        }

        TextView tvTitle = view.findViewById(R.id.tvDialogGroupTitle);
        EditText etName = view.findViewById(R.id.etGroupName);
        LinearLayout suggestionRow = view.findViewById(R.id.groupNameSuggestions);
        TextView tvLimit = view.findViewById(R.id.tvGroupLimitReadout);
        SeekBar seekLimit = view.findViewById(R.id.seekGroupLimit);
        LinearLayout presetRow = view.findViewById(R.id.groupPresetRow);
        TextView tvCount = view.findViewById(R.id.tvSelectedAppsCount);
        EditText etSearch = view.findViewById(R.id.etGroupSearchApps);
        LinearLayout appList = view.findViewById(R.id.groupAppPickerList);
        TextView btnDelete = view.findViewById(R.id.btnDeleteGroup);
        MaterialButton btnSave = view.findViewById(R.id.btnSaveGroup);

        tvTitle.setText(isEdit ? "Edit group" : "New app group");
        etName.setText(working.name);
        btnDelete.setVisibility(isEdit ? View.VISIBLE : View.GONE);

        final Map<String, String> selected = new LinkedHashMap<>();
        if (working.packageNames != null) {
            for (String pkg : working.packageNames) {
                selected.put(pkg, working.getLabelFor(pkg));
            }
        }
        final int[] limitMins = {Math.max(5, working.thresholdMinutes)};

        // Name quick suggestion pills
        for (String sug : NAME_SUGGESTIONS) {
            TextView pill = makeMiniPill(context, sug, false);
            pill.setOnClickListener(v -> {
                etName.setText(sug);
                etName.setSelection(sug.length());
            });
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            lp.setMarginEnd(dp(context, 6));
            pill.setLayoutParams(lp);
            suggestionRow.addView(pill);
        }

        // Slider (5m -> 240m in 5m increments)
        seekLimit.setMax(47);
        seekLimit.setProgress(Math.max(0, Math.min(47, (limitMins[0] - 5) / 5)));
        tvLimit.setText(FormatUtil.formatMinutesLong(limitMins[0]));

        List<TextView> presetPills = new ArrayList<>();
        for (int p : LIMIT_PRESETS) {
            TextView pill = makeMiniPill(context, p + "m", p == limitMins[0]);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
            lp.setMarginEnd(p == 90 ? 0 : dp(context, 6));
            pill.setLayoutParams(lp);
            pill.setGravity(android.view.Gravity.CENTER);
            pill.setOnClickListener(v -> {
                limitMins[0] = p;
                seekLimit.setProgress((p - 5) / 5);
                tvLimit.setText(FormatUtil.formatMinutesLong(p));
                for (int i = 0; i < presetPills.size(); i++) {
                    styleMiniPill(context, presetPills.get(i), LIMIT_PRESETS[i] == p);
                }
            });
            presetPills.add(pill);
            presetRow.addView(pill);
        }

        seekLimit.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override
            public void onProgressChanged(SeekBar sb, int progress, boolean fromUser) {
                limitMins[0] = 5 + (progress * 5);
                tvLimit.setText(FormatUtil.formatMinutesLong(limitMins[0]));
                for (int i = 0; i < presetPills.size(); i++) {
                    styleMiniPill(context, presetPills.get(i), LIMIT_PRESETS[i] == limitMins[0]);
                }
            }
            @Override public void onStartTrackingTouch(SeekBar sb) {}
            @Override public void onStopTrackingTouch(SeekBar sb) {}
        });

        Runnable updateCount = () -> tvCount.setText(selected.size() + " selected");
        updateCount.run();

        final List<UsageTracker.InstalledApp> loadedApps = new ArrayList<>();
        Runnable renderApps = () -> {
            appList.removeAllViews();
            String q = etSearch.getText().toString().trim().toLowerCase(Locale.US);
            if (loadedApps.isEmpty()) {
                TextView loading = new TextView(context);
                loading.setText("Loading your installed apps…");
                loading.setTextColor(ContextCompat.getColor(context, R.color.aetheris_ink_secondary));
                loading.setPadding(dp(context, 8), dp(context, 14), dp(context, 8), dp(context, 14));
                appList.addView(loading);
                return;
            }
            for (UsageTracker.InstalledApp app : loadedApps) {
                if (!q.isEmpty() && !app.label.toLowerCase(Locale.US).contains(q)
                        && !app.packageName.toLowerCase(Locale.US).contains(q)) {
                    continue;
                }
                boolean isSel = selected.containsKey(app.packageName);
                LinearLayout row = new LinearLayout(context);
                row.setOrientation(LinearLayout.HORIZONTAL);
                row.setGravity(android.view.Gravity.CENTER_VERTICAL);
                row.setBackgroundResource(R.drawable.bg_card);
                row.setPadding(dp(context, 11), dp(context, 9), dp(context, 11), dp(context, 9));
                LinearLayout.LayoutParams rlp = new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                rlp.bottomMargin = dp(context, 6);
                row.setLayoutParams(rlp);

                ImageView icon = new ImageView(context);
                icon.setLayoutParams(new LinearLayout.LayoutParams(dp(context, 30), dp(context, 30)));
                icon.setImageDrawable(UsageTracker.loadAppIcon(context, app.packageName));
                row.addView(icon);

                TextView label = new TextView(context);
                LinearLayout.LayoutParams llp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
                llp.setMarginStart(dp(context, 10));
                label.setLayoutParams(llp);
                label.setText(app.label);
                label.setTextSize(14f);
                label.setTextColor(ContextCompat.getColor(context, R.color.aetheris_ink));
                row.addView(label);

                TextView badge = makeMiniPill(context, isSel ? "Added" : "Add", isSel);
                row.addView(badge);

                row.setOnClickListener(v -> {
                    v.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK);
                    if (selected.containsKey(app.packageName)) {
                        selected.remove(app.packageName);
                        badge.setText("Add");
                        styleMiniPill(context, badge, false);
                    } else {
                        selected.put(app.packageName, app.label);
                        badge.setText("Added");
                        styleMiniPill(context, badge, true);
                    }
                    updateCount.run();
                });

                appList.addView(row);
            }
        };

        renderApps.run();
        UsageTracker.loadLaunchableAppsAsync(context, apps -> {
            loadedApps.clear();
            loadedApps.addAll(apps);
            if (dialog.isShowing()) renderApps.run();
        });

        etSearch.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int start, int count, int after) {}
            @Override public void afterTextChanged(Editable s) {}
            @Override
            public void onTextChanged(CharSequence s, int start, int before, int count) {
                renderApps.run();
            }
        });

        btnDelete.setOnClickListener(v -> {
            store.deleteAppGroup(working.id);
            dialog.dismiss();
            if (listener != null) listener.onSaved();
        });

        btnSave.setOnClickListener(v -> {
            String name = etName.getText().toString().trim();
            if (name.isEmpty()) {
                Toast.makeText(context, "Give this group a name first", Toast.LENGTH_SHORT).show();
                etName.requestFocus();
                return;
            }
            if (selected.isEmpty()) {
                Toast.makeText(context, "Pick at least one app for " + name, Toast.LENGTH_SHORT).show();
                return;
            }
            working.name = name;
            working.thresholdMinutes = limitMins[0];
            working.enabled = true;
            working.packageNames = new ArrayList<>(selected.keySet());
            working.appLabels = new LinkedHashMap<>(selected);
            store.upsertAppGroup(working);
            dialog.dismiss();
            if (listener != null) listener.onSaved();
        });

        dialog.show();
    }

    private static TextView makeMiniPill(Context ctx, String text, boolean selected) {
        TextView tv = new TextView(ctx);
        tv.setText(text);
        tv.setTextSize(12f);
        tv.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        tv.setPadding(dp(ctx, 12), dp(ctx, 6), dp(ctx, 12), dp(ctx, 6));
        styleMiniPill(ctx, tv, selected);
        return tv;
    }

    private static void styleMiniPill(Context ctx, TextView tv, boolean selected) {
        tv.setBackgroundResource(selected ? R.drawable.bg_chip_selected : R.drawable.bg_pill_neutral);
        tv.setTextColor(ContextCompat.getColor(ctx, selected ? R.color.white : R.color.aetheris_ink_secondary));
    }

    private static int dp(Context ctx, int v) {
        return Math.round(v * ctx.getResources().getDisplayMetrics().density);
    }
}
