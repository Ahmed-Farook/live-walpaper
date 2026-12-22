# Uphill

An Android live wallpaper that turns today's to-do list into a climb. Each finished task pushes a
boulder up the hill on your home screen. Finish everything and the climber sits on the summit and
watches the sky. At midnight the boulder is back in the valley, and each completed day leaves a
small cairn on the far ridge.

![The app in light and dark mode: Home, Focus and Settings](docs/app.png)

![The live wallpaper with the warm lamp, and following the clock at night](docs/wallpaper.png)

The look is a backlit paper-cut lightbox: a warm glow behind the climber, a dark slope, and stacked
paper layers with contour lines in the foreground.

## Install

Everything is on the [latest release](https://github.com/Ahmed-Farook/live-walpaper/releases/latest).

- **Android 8.0+**: download the `.apk` and open it (allow installing from your browser or file manager
  when asked). Then open Uphill, go to **Settings** and tap **Set as wallpaper**.
- **Mac**: open the `.dmg` and drag Uphill to Applications. It isn't notarized by Apple, so the first
  time macOS blocks it: open **System Settings > Privacy & Security** and click **Open Anyway**.
- **Windows**: run the `.exe` installer. It isn't signed, so SmartScreen warns: click **More info**, then
  **Run anyway**.

Each device keeps its own tasks; nothing is sent anywhere, and nothing syncs between them.

## What it does

- **Home**: the lightbox scene on top and today's tasks below. Tick a task and the climber pushes
  the boulder up in front of you.
- **Focus**: pick a task and a length (15 to 60 minutes); the climber pushes slowly while the ring
  timer runs, and the task completes when it ends.
- **Settings**: warm lamp or light that follows the clock, focus length, tasks per day, live wallpaper.
- **Live wallpaper**: the same scene on your home screen. The boulder's height is your weighted progress
  for today. (Some phones, Samsung among them, only allow still pictures on the lock screen.)
- **Task weight**: Light, Medium or Heavy (1, 2 or 3 units). A heavy task throws up a burst of dust.
- **Daily cap**: up to 5 rocks a day. Unfinished tasks from earlier days can be carried over or let go.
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
| `shared: data/TaskStore.kt` | Single source of truth: tasks, summits and focus, saved as JSON; observed by app, wallpaper and widget |
| `shared: scene/SceneModel.kt` | Tasks + clock → what the scene should show (progress, mist, cairns) |
| `shared: scene/SceneAnimator.kt` | Eases the boulder toward its target; says when drawing can stop |
| `shared: scene/SceneRenderer.kt` | Draws everything on a `Canvas`; shared by the wallpaper and the in-app preview |
| `wallpaper/UphillWallpaperService.kt` | The live wallpaper; draws only while visible, about 30 fps while moving, otherwise once a minute |
| `ui/` | Compose app: `HomeScreen`, `PomodoroScreen` (Focus tab), `SettingsScreen`, and `Theme.kt` (black-and-white design tokens, components, the `SceneCard`) |
| `widget/TaskWidget.kt` | Glance home-screen widget |

## Battery

The wallpaper never draws while hidden. Once the boulder settles it redraws only once a minute, so
the sky keeps up with the clock and the day resets at midnight. No alarms or background jobs.

## Desktop

`shared/` holds the tasks, the scene and the screens; `app/` (Android) and `desktop/` (Mac and Windows)
both compile it and add only what their system needs. The live wallpaper and widget are Android only.

```
./gradlew :desktop:run          # try it
./gradlew :desktop:test
./gradlew :desktop:packageDmg   # on a Mac; packageExe on Windows
```

The `Desktop` GitHub Actions workflow builds and tests all three installers.
