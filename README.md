# Aetheris

A calm, minimalist Android focus companion and threshold app blocker.

> *"Let's make room for the things you love."*

## Highlights

- **Warm Minimalist 3-Color Design** — Deep Pine Teal (`#1B4D4E`), Warm Alabaster Cream (`#F7F5F0`), and Terracotta Coral (`#D96B4F`). Zero cyberpunk clutter.
- **Conversational Onboarding** — Chat-style setup for name, up to 3 focus goals, daily screen-time baseline slider (with *Not sure* option), starter guarded apps, and notification permissions.
- **Threshold App Blocking** — Real Android app launch detection via `AccessibilityService` (`GuardAccessibilityService`) paired with `UsageStatsManager` daily usage tracking and a serene full-screen pause shield (`BlockOverlayActivity`).
- **AI Companion & Pass Gatekeeper** —
  - Instant built-in smart coach out of the box (offline, zero API key required).
  - Gently **holds** scrolling/boredom requests and suggests offline breaks (walk, clouds, water, breathing).
  - Grants timed **passes** (5–20 min) for genuinely urgent or work/study needs.
  - Optional **Gemini API** upgrade right in *Apps & Settings* (stored locally on device).
- **Minimalist Pomodoro Focus Timer** — Custom smooth circular progress ring (`PomodoroRingView`), customizable Focus / Short Break / Long Break durations, session intentions, strict shield lock during focus blocks, and live foreground service alerts.
- **Weekly Recap & Milestones** — 7-day reclaimed time bar chart (`WeeklyBarChartView`), hold rate %, streak tracking, milestone alerts, and scheduled weekly recap / evening check-in notifications.

## Project Structure

- `app/src/main/java/com/aetheris/app/ui/onboarding/` — Conversational onboarding flow
- `app/src/main/java/com/aetheris/app/ui/main/` — Today dashboard, Focus Pomodoro timer, AI Companion chat, Apps & Settings
- `app/src/main/java/com/aetheris/app/ui/guard/` — Full-screen pause shield overlay
- `app/src/main/java/com/aetheris/app/ui/recap/` — Weekly recap analytics screen
- `app/src/main/java/com/aetheris/app/ui/views/` — Custom `PomodoroRingView` and `WeeklyBarChartView`
- `app/src/main/java/com/aetheris/app/ai/` — Hybrid `AetherisAiEngine` (local gatekeeper + optional Gemini API)
- `app/src/main/java/com/aetheris/app/service/` — `GuardAccessibilityService`, `FocusTimerService`, `WeeklyRecapReceiver`
- `app/src/main/java/com/aetheris/app/data/` — Local JSON-backed `AetherisStore`

## Build & Run

Requirements: JDK 17, Android SDK 34 (`compileSdk 34`, `minSdk 26`).

```bash
./gradlew assembleDebug
```

The debug APK is generated at `app/build/outputs/apk/debug/app-debug.apk`.

## Roadmap

- iOS companion port (Screen Time / Family Controls API)
