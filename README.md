# Uphill

An Android live wallpaper that turns today's to-do list into a climb. Each finished task pushes a
boulder up the hill on your home screen. Finish everything and the climber sits on the summit and
watches the sky. At midnight the boulder is back in the valley, and each completed day leaves a
small cairn on the far ridge.

![The wallpaper at dawn, noon, sunset and dusk](docs/times-of-day.png)

## Install

Download `uphill-v1.0.0.apk` from the [latest release](https://github.com/Ahmed-Farook/live-walpaper/releases/latest)
and open it on an Android 8.0+ phone (allow installing from your browser or file manager when asked).
Then open Uphill and tap **Set as wallpaper**.

## What it does

- **Live wallpaper**: the boulder's height is your weighted progress for today. The sky follows the
  real clock: dawn, noon, golden hour, then moon and stars.
- **Task weight**: Light, Medium or Heavy (1, 2 or 3 units). A heavy task throws up a burst of dust.
- **Daily cap**: up to 5 rocks a day. Unfinished tasks from earlier days can be carried over or let go.
- **Focus mode**: a 25-minute timer on one task. The climber pushes slowly while it runs, and the task
  completes when it ends.
- **Gentle nudge**: if nothing is done by mid-afternoon, mist and then drizzle roll in, instead of red badges.
- **Streak horizon**: one cairn per fully finished day in the last 30 days.
- **Home-screen widget**: check off tasks without opening the app. The wallpaper reacts straight away.

## Build

Requires JDK 17+ and the Android SDK (platform 37.2).

```bash
./gradlew assembleDebug
```

The APK is written to `app/build/outputs/apk/debug/app-debug.apk`. Install it with
`adb install -r <apk>`, open Uphill, and tap **Set as wallpaper**.

## Code map

| Path | Role |
|---|---|
| `data/TaskStore.kt` | Single source of truth: tasks, summits and focus, saved as JSON; observed by app, wallpaper and widget |
| `scene/SceneModel.kt` | Tasks + clock → what the scene should show (progress, mist, cairns) |
| `scene/SceneAnimator.kt` | Eases the boulder toward its target; says when drawing can stop |
| `scene/SceneRenderer.kt` | Draws everything on a `Canvas`; shared by the wallpaper and the in-app preview |
| `wallpaper/UphillWallpaperService.kt` | The live wallpaper; draws only while visible, about 30 fps while moving, otherwise once a minute |
| `ui/MainActivity.kt` | Compose companion app |
| `widget/TaskWidget.kt` | Glance home-screen widget |

## Battery

The wallpaper never draws while hidden. Once the boulder settles it redraws only once a minute, so
the sky keeps up with the clock and the day resets at midnight. No alarms or background jobs.
