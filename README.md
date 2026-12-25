# Uphill

A to-do list you climb, for Android, Windows, Mac and any browser. Each finished task pushes a boulder up the hill.
Finish everything and the climber sits on the summit and watches the sky. At midnight the boulder is
back in the valley, and each completed day leaves a small cairn on the far ridge. On Android it is also
a live wallpaper and a home-screen widget.

![The app in light and dark mode: Home with Google Calendar events, Climbs, Settings, a task's options and a focus session](docs/app.png)

![The live wallpaper in its seven scenes: Mountain, Snow, Desert, Ocean and Autumn in their steady light, Forest and City at night with every task done, and a task being edited from the widget](docs/wallpaper.png)

![The desktop app on Mac in dark mode, with the City scene at night, and on Windows in light mode, with the Desert scene](docs/desktop.png)

![Uphill in a browser: today's events and tasks on a computer, and the Climbs tab on a phone](docs/web.png)

The look is a backlit paper-cut lightbox: a warm glow behind the climber, a dark slope, and stacked
paper layers with contour lines in the foreground.

## Download

| System | Download | First time you open it |
|---|---|---|
| **Android** 8.0+ | [Uphill-Android.apk](https://github.com/Ahmed-Farook/uphill/releases/latest/download/Uphill-Android.apk) | Allow installing from your browser or file manager when asked. Then go to **Settings** in Uphill and tap **Set as wallpaper**. |
| **Windows** 10 or 11, 64-bit | [Uphill-Windows.exe](https://github.com/Ahmed-Farook/uphill/releases/latest/download/Uphill-Windows.exe) | If SmartScreen warns, click **More info**, then **Run anyway**. |
| **Mac**, Apple silicon (M1 or later) | [Uphill-Mac-Apple-Silicon.dmg](https://github.com/Ahmed-Farook/uphill/releases/latest/download/Uphill-Mac-Apple-Silicon.dmg) | Drag Uphill to Applications. If macOS blocks it, open **System Settings > Privacy & Security** and click **Open Anyway**. |
| **Mac**, Intel | [Uphill-Mac-Intel.dmg](https://github.com/Ahmed-Farook/uphill/releases/latest/download/Uphill-Mac-Intel.dmg) | Same as above. |
| **iPhone, iPad** or any browser | [getuphill.vercel.app/app](https://getuphill.vercel.app/app/) | On an iPhone or iPad, press **Share**, then **Add to Home Screen**. This version syncs too, but has no reminders, widgets or live wallpaper. |

The warnings appear because the apps aren't signed with a paid developer certificate. Older versions and
notes are on the [releases page](https://github.com/Ahmed-Farook/uphill/releases).

Your tasks stay on your device. To have the same ones everywhere, choose **Settings > Sync > Continue with Google** on each device:
Uphill then keeps them in a hidden folder of your own Google Drive, and can't see your other files ([privacy](PRIVACY.md)).

Uphill also asks GitHub, about once an hour while it is open, whether a newer version is out; if so, a banner at the top says what's new. Press
**Update** and Uphill downloads the new version, checks it and installs it by itself. Android asks you to confirm the first time.

## What it does

- **Home**: the lightbox scene on top and today's tasks below. Tick a task and the climber pushes
  the boulder up in front of you.
- **Quick add**: type a day, time or repeat along with the task, as in "Gym tomorrow 6pm" or "Water plants every Monday". What Uphill
  understood shows below the line before you add it.
- **Add from any app** (Mac and Windows): turn on **Settings > Quick add**, and a keyboard shortcut opens a small bar over whatever you are doing.
- **Notes and steps**: press **⋯** on a task to keep a note with it, or to split it into up to 10 steps. Each step moves the boulder a little.
- **Repeat**: press **⋯** on a task and pick the days it comes back, or **Every day**. Skip one day or stop at any time.
- **Tomorrow and Later**: switch from **Today** to **Tomorrow** or **Later** above the list to plan ahead. Those tasks are there when the day begins.
- **Order and names**: drag a task to move it (on a phone, hold it first). Press **⋯** to rename it.
- **Reminders**: press **⋯** on a task and pick a time, or turn on one **Evening nudge** in Settings for days that aren't finished.
  On Windows they come while Uphill is open.
- **Google Calendar**: today's and tomorrow's events above your tasks, if you connect it in Settings. Uphill can only read them, and they stay on that device.
- **Climbs**: a calendar of the days you finished, with your streaks and focus time.
- **Weekly look back**: from Sunday evening Uphill sums up your week, with a picture you can save or share. Earlier weeks are in **Climbs**.
- **Focus**: pick a task and a length (up to three hours); the climber pushes slowly while the ring
  timer runs, and the task completes when it ends.
- **Scenes**: Mountain, Snow, Desert, Forest, Ocean, City or Autumn, in the app, on the wallpaper and on the widget.
- **Settings**: light or dark mode, scene light that stays the same all day or follows the clock, focus length, tasks per day, and the
  live wallpaper on or off.
- **Desktop**: a wide window fills one side with the scene; a narrow one looks like the phone app. New task is
  Cmd+N on a Mac and Ctrl+N on Windows.
- **AI assistants** (Mac and Windows): **Settings > AI assistants > Connect Claude app** lets Claude read and change your tasks when you
  ask it to. It is off until you connect it, and what Claude reads goes to Anthropic. Other apps that speak MCP can start `Uphill --mcp`.
- **Live wallpaper** (Mac and Windows): **Settings > Set as wallpaper** puts the climb behind your desktop icons on every
  display. Your own wallpaper isn't changed; it is back as soon as you turn this off or quit Uphill. On Windows, Uphill keeps an
  icon near the clock, and **Open with Windows** brings the wallpaper back after a restart.
  **Lock screen** (Mac), once the wallpaper is on, also shows a still picture of the climb there. That one does replace your Mac's
  wallpaper, and turning it off puts your picture back.
- **Live wallpaper** (Android): the same scene on your home screen. The boulder's height is your weighted progress
  for today. (Some phones, Samsung among them, only allow still pictures on the lock screen.)
- **Task weight**: Light, Medium or Heavy (1, 2 or 3 units). The heavier a task, the bolder its text, in the app and in the widgets. A heavy task throws up a burst of dust.
- **Daily cap**: 5 tasks a day, or any number you set. Above 10, Settings warns that it may be too much. Unfinished tasks from earlier days can be carried over or let go.
- **Gentle nudge**: if nothing is done by mid-afternoon, mist and then drizzle roll in, instead of red badges.
- **Streak horizon**: one cairn per fully finished day in the last 30 days.
- **Desktop widget** (Mac, macOS 14+): right-click the desktop, choose **Edit Widgets** and search for Uphill. It ticks tasks off
  even while Uphill is closed. **+** opens Uphill, ready for a new task, and in the medium and large sizes a click on a task's text opens it to edit.
- **Home-screen widget** (Android): check off, add and edit tasks without opening the app: tap a circle to tick, or a task's text to edit it. The wallpaper reacts straight away.
  The small one keeps to a single line: your next task and how far up the hill you are.
- **Widget colors**: the widget follows the wallpaper from dawn to night, keeps one of those looks, or wears any background, text and
  circle colors you pick. They are at the bottom of Settings, with opacity on Android.

## Build for Android

Requires JDK 17+ and the Android SDK (platform 37.2).

```bash
./gradlew :app:assembleDebug
```

The APK is written to `app/build/outputs/apk/debug/app-debug.apk`. Install it with
`adb install -r <apk>`, open Uphill, and tap **Set as wallpaper** in Settings.

## Code map

| Path | Role |
|---|---|
| `shared/…/data/TaskStore.kt` | Single source of truth: tasks, summits and focus, saved as JSON; observed by app, wallpaper and widget |
| `shared/…/scene/SceneModel.kt` | Tasks + clock → what the scene should show (progress, mist, cairns) |
| `shared/…/scene/SceneAnimator.kt` | Eases the boulder toward its target; says when drawing can stop |
| `shared/…/scene/SceneRenderer.kt` | Draws the scene on every platform |
| `app/…/wallpaper/UphillWallpaperService.kt` | The live wallpaper; draws only while visible, about 30 fps while moving, otherwise once a minute |
| `shared/…/ui/` | The screens: `App.kt` (tabs and the two-pane layout), Home, Focus and Settings, and `Theme.kt` (design tokens and components) |
| `app/…/widget/TaskWidget.kt`, `SmallWidget.kt` | The home-screen widgets |
| `app/…/platform/`, `desktop/…/platform/` | What differs per system: drawing calls, haptics or sound, storage |
| `desktop/…/Main.kt` | The desktop window, Mac menus and shortcuts |
| `shared/…/data/QuickAdd.kt` | Understands days, times and repeats typed with a task; `tools/quick-add.txt` checks it and its twin on the web |
| `desktop/…/Wallpaper.kt` | The live wallpaper on a Mac and on Windows |
| `desktop/…/platform/WindowsDesktop.kt` | Where that goes on Windows: a window behind the desktop icons |
| `desktop/widget/` | The Mac desktop widget, in Swift; building the Mac app needs Xcode |
| `desktop/…/platform/Installer.kt`, `app/…/platform/Installer.kt` | Put a downloaded update in place |

## Battery (Android)

The wallpaper never draws while hidden. Once the boulder settles it redraws only once a minute, so
the sky keeps up with the clock and the day resets at midnight. The widget keeps up as well, without waking the phone.
Only reminders wake it.

## Build for desktop

`shared/` holds the tasks, the scene and the screens; `app/` (Android) and `desktop/` (Mac and Windows)
both compile it and add only what their system needs. Widgets are on Android and Mac.

```
./gradlew :desktop:run          # try it
./gradlew :desktop:test
./gradlew :desktop:packageDmg   # on a Mac; packageExe on Windows
```

The `Desktop` GitHub Actions workflow builds and tests all three installers.

## Releasing

Syncing needs a client id from Google, set up once with `tools/google-setup.sh`; builds without it leave it out of Settings.
Google Calendar uses the same clients; the project needs the **Google Calendar API** switched on and the `calendar.events.owned.readonly` permission added under **Data Access**.
The web version needs its own client, of type **Web application**, with `https://getuphill.vercel.app/api/google` as its redirect URI. Its id and
secret go into the Vercel project as `GOOGLE_WEB_ID` and `GOOGLE_WEB_SECRET`. To try it without Google, run `node tools/web-server.mjs`.

Installed apps read the latest GitHub release to announce updates, so every release needs:

- a tag like `v1.6.0`, newer than the last;
- notes that **open with one short, plain sentence**, which is what the banner shows;
- the four files under the exact names in the download table above;
- **once it is public**, an updated `update.json` on `main`, which is where the apps look:
  `tools/update-json.sh v1.8.0 notes.md folder-with-the-four-files > update.json`. It holds their checksums, and the apps
  refuse a file that doesn't match, so use the very files that were uploaded. It doesn't belong on the release page.

To see the banner, build an "old" app: `./gradlew :desktop:run -PappVersion=1.0.0`.
