package com.aetheris.app.ui.main;

import android.app.AlertDialog;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.os.Build;
import android.os.Bundle;
import android.view.HapticFeedbackConstants;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.SeekBar;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.content.ContextCompat;
import androidx.fragment.app.Fragment;

import com.aetheris.app.R;
import com.aetheris.app.data.AetherisStore;
import com.aetheris.app.service.FocusTimerService;
import com.aetheris.app.ui.views.PomodoroRingView;
import com.aetheris.app.util.FormatUtil;
import com.google.android.material.button.MaterialButton;
import com.google.android.material.switchmaterial.SwitchMaterial;

public class FocusFragment extends Fragment {
    private static final String[] PROMPTS = {
            "Leave your phone face-down. When the ring closes, step away for a real break.",
            "Single-task gently. One steady block beats three distracted hours.",
            "Notice any urge to check a feed — let it pass like a cloud.",
            "Deep breath in, slow breath out. Begin with just the first two minutes."
    };

    private AetherisStore store;
    private TextView tabFocus, tabShort, tabLong;
    private PomodoroRingView ring;
    private TextView tvTimer, tvTimerSub, tvPhaseLabel, tvTodaySessions, tvPrompt;
    private EditText etIntention;
    private MaterialButton btnStartPause, btnReset;
    private SwitchMaterial switchStrictFocus;

    private final BroadcastReceiver tickReceiver = new BroadcastReceiver() {
        @Override
        public void onReceive(Context context, Intent intent) {
            renderState();
        }
    };

    @Nullable
    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container,
                             @Nullable Bundle savedInstanceState) {
        return inflater.inflate(R.layout.fragment_focus, container, false);
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        store = AetherisStore.get(requireContext());

        tabFocus = view.findViewById(R.id.tabPhaseFocus);
        tabShort = view.findViewById(R.id.tabPhaseShort);
        tabLong = view.findViewById(R.id.tabPhaseLong);
        ring = view.findViewById(R.id.pomodoroRing);
        tvTimer = view.findViewById(R.id.tvTimerDisplay);
        tvTimerSub = view.findViewById(R.id.tvTimerSub);
        tvPhaseLabel = view.findViewById(R.id.tvFocusPhaseLabel);
        tvTodaySessions = view.findViewById(R.id.tvTodaySessions);
        tvPrompt = view.findViewById(R.id.tvFocusPrompt);
        etIntention = view.findViewById(R.id.etIntention);
        btnStartPause = view.findViewById(R.id.btnStartPauseTimer);
        btnReset = view.findViewById(R.id.btnResetTimer);
        switchStrictFocus = view.findViewById(R.id.switchStrictFocus);

        if (!FocusTimerService.isRunning) {
            FocusTimerService.totalDurationMs = FocusTimerService.durationForPhase(store, FocusTimerService.currentPhase);
            if (FocusTimerService.remainingMs <= 0 || FocusTimerService.remainingMs > FocusTimerService.totalDurationMs) {
                FocusTimerService.remainingMs = FocusTimerService.totalDurationMs;
            }
        }
        etIntention.setText(FocusTimerService.currentIntention);
        tvPrompt.setText(PROMPTS[store.getTodayStats().focusSessions % PROMPTS.length]);

        tabFocus.setOnClickListener(v -> {
            FocusTimerService.switchPhase(requireContext(), "focus");
            renderState();
        });
        tabShort.setOnClickListener(v -> {
            FocusTimerService.switchPhase(requireContext(), "short");
            renderState();
        });
        tabLong.setOnClickListener(v -> {
            FocusTimerService.switchPhase(requireContext(), "long");
            renderState();
        });

        btnStartPause.setOnClickListener(v -> {
            v.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK);
            if (FocusTimerService.isRunning) {
                FocusTimerService.pause(requireContext());
            } else {
                String intention = etIntention.getText().toString().trim();
                FocusTimerService.startOrResume(requireContext(), FocusTimerService.currentPhase, intention);
            }
            renderState();
        });

        btnReset.setOnClickListener(v -> {
            v.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK);
            FocusTimerService.reset(requireContext(), FocusTimerService.currentPhase);
            renderState();
        });

        switchStrictFocus.setChecked(store.isStrictFocusLockEnabled());
        switchStrictFocus.setOnCheckedChangeListener((b, checked) -> {
            if (b.isPressed()) store.setStrictFocusLockEnabled(checked);
        });

        view.findViewById(R.id.btnCustomizeTimer).setOnClickListener(v -> showCustomizeDialog());

        renderState();
    }

    @Override
    public void onResume() {
        super.onResume();
        IntentFilter filter = new IntentFilter(FocusTimerService.ACTION_BROADCAST_TICK);
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            requireContext().registerReceiver(tickReceiver, filter, Context.RECEIVER_NOT_EXPORTED);
        } else {
            requireContext().registerReceiver(tickReceiver, filter);
        }
        renderState();
    }

    @Override
    public void onPause() {
        try {
            requireContext().unregisterReceiver(tickReceiver);
        } catch (Exception ignored) {
        }
        super.onPause();
    }

    private void renderState() {
        if (getContext() == null) return;
        String phase = FocusTimerService.currentPhase;
        boolean running = FocusTimerService.isRunning;
        long total = Math.max(1000L, FocusTimerService.totalDurationMs);
        long rem = Math.max(0L, Math.min(total, FocusTimerService.remainingMs));
        boolean isBreak = !"focus".equals(phase);

        stylePhaseTab(tabFocus, "focus".equals(phase), false);
        stylePhaseTab(tabShort, "short".equals(phase), true);
        stylePhaseTab(tabLong, "long".equals(phase), true);

        tvTimer.setText(FormatUtil.formatCountdown(rem));
        float progress = rem / (float) total;
        ring.setProgress(progress, isBreak);

        if ("short".equals(phase)) {
            tvPhaseLabel.setText("Screen-free rest — stretch or look outside");
        } else if ("long".equals(phase)) {
            tvPhaseLabel.setText("Deep reset — step away from every device");
        } else {
            tvPhaseLabel.setText("Quiet, single-tasked attention");
        }

        if (running) {
            tvTimerSub.setText(isBreak ? "ON BREAK" : "FOCUSING");
            btnStartPause.setText("Pause");
            btnStartPause.setBackgroundTintList(ContextCompat.getColorStateList(requireContext(),
                    isBreak ? R.color.aetheris_coral : R.color.aetheris_teal_dark));
        } else {
            tvTimerSub.setText(rem < total ? "PAUSED" : "READY");
            btnStartPause.setText(rem < total ? "Resume" : (isBreak ? "Start break" : "Start session"));
            btnStartPause.setBackgroundTintList(ContextCompat.getColorStateList(requireContext(),
                    isBreak ? R.color.aetheris_coral : R.color.aetheris_teal));
        }

        int count = store.getTodayStats().focusSessions;
        tvTodaySessions.setText(count + (count == 1 ? " session today" : " sessions today"));
    }

    private void stylePhaseTab(TextView tab, boolean selected, boolean breakStyle) {
        if (selected) {
            tab.setBackgroundResource(R.drawable.bg_card);
            tab.setTextColor(ContextCompat.getColor(requireContext(),
                    breakStyle ? R.color.aetheris_coral_dark : R.color.aetheris_teal));
        } else {
            tab.setBackground(null);
            tab.setTextColor(ContextCompat.getColor(requireContext(), R.color.aetheris_ink_secondary));
        }
    }

    private void showCustomizeDialog() {
        LinearLayout layout = new LinearLayout(requireContext());
        layout.setOrientation(LinearLayout.VERTICAL);
        int pad = Math.round(20 * getResources().getDisplayMetrics().density);
        layout.setPadding(pad, pad, pad, pad / 2);

        final int[] fVal = {store.getFocusDurationMins()};
        final int[] sVal = {store.getShortBreakMins()};
        final int[] lVal = {store.getLongBreakMins()};

        addSliderRow(layout, "Focus duration", 10, 90, fVal, " min");
        addSliderRow(layout, "Short break", 3, 20, sVal, " min");
        addSliderRow(layout, "Long break", 10, 40, lVal, " min");

        new AlertDialog.Builder(requireContext())
                .setTitle("Customize Pomodoro")
                .setView(layout)
                .setPositiveButton("Save", (d, w) -> {
                    store.setFocusDurationMins(fVal[0]);
                    store.setShortBreakMins(sVal[0]);
                    store.setLongBreakMins(lVal[0]);
                    if (!FocusTimerService.isRunning) {
                        FocusTimerService.totalDurationMs = FocusTimerService.durationForPhase(store, FocusTimerService.currentPhase);
                        FocusTimerService.remainingMs = FocusTimerService.totalDurationMs;
                    }
                    renderState();
                })
                .setNegativeButton("Cancel", null)
                .show();
    }

    private void addSliderRow(LinearLayout parent, String title, int min, int max, int[] holder, String suffix) {
        TextView tv = new TextView(requireContext());
        tv.setText(title + ": " + holder[0] + suffix);
        tv.setTextSize(14f);
        tv.setTextColor(ContextCompat.getColor(requireContext(), R.color.aetheris_ink));
        parent.addView(tv);

        SeekBar sb = new SeekBar(requireContext());
        sb.setMax(max - min);
        sb.setProgress(Math.max(0, holder[0] - min));
        sb.setPadding(0, 8, 0, 28);
        sb.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override
            public void onProgressChanged(SeekBar seekBar, int progress, boolean fromUser) {
                holder[0] = min + progress;
                tv.setText(title + ": " + holder[0] + suffix);
            }
            @Override public void onStartTrackingTouch(SeekBar seekBar) {}
            @Override public void onStopTrackingTouch(SeekBar seekBar) {}
        });
        parent.addView(sb);
    }
}
