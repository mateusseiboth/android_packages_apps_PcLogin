# PcLogin

Login screen of LineageOS for PCs: the PC starts on a screen with the people who use it. Pick an
account and type its PIN or password right there, add a user, or use the PC as a guest. Written from
scratch in Kotlin and Jetpack Compose (Material 3, wallpaper colors), in the look of the other PC apps
(Installer, setup, Files, the frosted taskbar).

## How the PC gets here

The device runs in headless system user mode with the system user (user 0) as a login screen, the AOSP
configuration of `build/make/target/product/hsu_as_login.mk`:

- `ro.fw.mu.headless_system_user=true`: user 0 runs the system but is not a person.
- `config_canSwitchToHeadlessSystemUser=true` and `config_hsumBootStrategy=1`: every boot after the first
  ends on user 0, whose home screen is this app.
- First boot: the system creates the first admin user (`config_createInitialAdminUserOnHsum`, flag
  `android.multiuser.create_initial_user`) and boots into it, so the setup wizard sets up the device in
  that user.
- `config_userSwitchingMustGoThroughLoginScreen=true`: "Sign out" in the system tray stops the user and
  comes back here (SystemUI's `UserLogoutInteractor`, `UserManager.logoutUser`).

`vendor/pc/ui` (branch `login`, `pc_login.mk`) holds those settings; this repository only has the app.

## What it shows

The "Grade" layout: the wallpaper first, frosted glass surfaces over it, and the same density as the
lock screen's bouncer.

- **Clock**: time (72sp) and date (18sp) at the top start, white with a soft shadow, read as one line.
- **"Choose an account"** (28sp) over a grid of **cards** (192x216dp, 24dp corners, 16dp apart): the
  user's picture (88dp) or the system's default one, the name (18sp) and "Session open" with a green
  dot when the user's session runs. Users oldest first; five or more wrap to a second row, and the
  grid scrolls when it does not fit. **Guest** and **Add** are outlined cards with a dashed edge.
  Add user and the guest are hidden when the device has a single user, when a policy or the system
  user's restrictions forbid adding users (`DISALLOW_ADD_USER`, `DISALLOW_ADD_GUEST`, also when an
  admin policy sets them on any user) or when the product turns guests off
  (`config_showGuestButton`), and disabled at the user limit.
- **Sign in panel**: a card turns into a 400dp panel at the start side, under the clock (container
  transform, 500 ms, the PC apps' emphasized easing); the other cards and the title fade and slide
  away. The panel has the picture (64dp), the name (24sp), the status, the lock entry, Back and Sign in.
  The entry is the lock screen's own, for each lock:
  - **PIN**: the bouncer's row of shapes (SystemUI's animated `bouncer_shape_*`, read from SystemUI's
    resources at run time, shuffled per entry as `PinShapeAdapter` does), one per digit, 160 ms in and
    out; a wrong PIN clears them one by one. A six digit PIN with automatic confirmation shows the six
    outlines and confirms at the sixth digit, as `PinShapeHintingView`; after five wrong PINs it stops
    confirming by itself. Digits come from the physical keyboard (row and numeric pad), Backspace
    deletes, Enter confirms. The bouncer's number pad (round 72dp keys that square a little while
    pressed) shows when there is no physical keyboard or the row is touched. When the user turned on
    LineageOS's "scramble PIN layout" (`lockscreen_scramble_pin_layout`, read for that user from the
    Lineage settings provider), the pad's digits come in a new order each time the panel opens, as
    `KeyguardPINView.updatePinScrambling` does. The screen reader hears
    "PIN of Ana, 3 digits typed", never the digits.
  - **Pattern**: the framework's `LockPatternView`, set up as `KeyguardPatternViewController` does,
    with the user's LineageOS options read as the keyguard reads them (`LockPatternUtils`:
    `getLockPatternSize`, `isVisiblePatternEnabled`, `isVisibleDotsEnabled`, `isShowErrorPath`).
    Grids of 3x3, 4x4, 6x6 and 8x8 work: the bouncer's dot and line sizes are for 3x3 and scale down
    with the cell for larger grids (an 8x8 grid in the panel has 44dp cells). Mouse dragging and touch
    draw and sign in when the line ends. On a 3x3 grid the view's click input is on: the keyboard picks
    the dots one by one (Tab and the arrows move between dots, Enter or the keys 1 to 9 pick one) and
    the screen reader picks them with a double tap on each dot; Enter on a picked dot or Sign in sends
    them. The keyboard focus starts on the dots. The framework's dot by dot input knows only 3x3, so a
    larger grid says to draw it with a mouse or touch screen. Under four dots is a slip, shown wrong and not
    checked. The pattern is serialized with the user's grid size (`patternToByteArray`) and checked as
    `LockscreenCredential.createPattern(cells, size)`, as the Lineage bouncer does.
  - **Password**: the setup's outlined field, with show and hide and "Caps Lock is on".
  A wrong try shakes the panel and shows the error; too many tries lock the entry for the seconds the
  lock settings service returns. Back or Esc turns the panel back into its card. A user without a lock
  signs in with the button. The guest's panel says the session is temporary and its files are deleted.
- **The user's lock screen wallpaper**: opening a user's panel fades the login's wallpaper into that
  user's lock screen wallpaper (`WallpaperManager.getWallpaperFile` with `FLAG_LOCK` when the user set a
  separate one, `FLAG_SYSTEM` otherwise, as the lock screen shows it), decoded at screen size; Back fades
  back and lets the picture go. A live or missing wallpaper keeps the login's. The panel frosts its own
  copy of the picture. Product choice: it is the picture the person already chose to show on a public
  screen, their lock screen. Guest and Add keep the login's wallpaper.
- **Signing in**: the PIN, pattern or password is checked by the lock settings service
  (`LockPatternUtils.checkCredential`, with the lock screen's throttling), which also unlocks the
  user's storage; on a match the panel grows over the whole screen and the switch starts
  (`ActivityManager.switchUser`), handing over to the system's user switching dialog. The lock
  settings service then lets that one switch skip the user's bouncer (frameworks/base, branch `pc`:
  "Login screen: skip the bouncer once after the login screen checked the PIN";
  `config_loginScreenPackage` names this app). Without that change the user's lock screen asks again.
- **Toolbar** (bottom, floating glass): the keyboard layout chip, then Accessibility and Power.
  - Keyboard: the physical keyboard's layouts of the device's languages (More layouts lists all), set
    for user 0 as Settings does (`InputManager.setKeyboardLayoutForInputDevice`), and the input
    method's languages when it has more than one. Whoever changes it during a visit, and every user or
    guest created here, takes the layout into their session.
  - Accessibility: switches for the screen reader (the accessibility shortcut target, BackTalk on
    microG, same as Ctrl+Alt+Z; whoever turns it on during a visit to this screen, or is created here
    while it talks, keeps it after signing in), the on-screen keyboard (`show_ime_with_hard_keyboard`),
    the magnifier (`accessibility_display_magnification_enabled`, zooming in when turned on), large text
    (font scale 1.3) and high contrast (`high_text_contrast_enabled`; the glass turns solid black with
    white edges), each shown when the system offers it to user 0, then Accessibility settings (the setup
    wizard's page of Settings, `ACCESSIBILITY_SETTINGS_FOR_SUW`, so the rest of Settings stays closed).
  - Power: Sleep, Restart, Shut down. Restart and Shut down ask first when a session is open.
- **Remove user**: a card's menu (its three dots on hover or focus, a right click, a long press, the
  Menu key or Shift+F10). An admin other than that user approves with their PIN or password, checked by
  the lock settings service with the lock screen's throttling; an admin without a lock approves by
  confirming, and an admin with a pattern cannot approve here. A match also unlocks that admin's storage,
  as signing in does. Then `UserManager.removeUserWhenPossible`. The dialog says why a user stays
  instead: still running (or the current user), the only admin, protected by the system
  (`getUserRemovability`: permanent main user, device owner), or no admin can approve here (sign in and
  use Settings). Hidden when `DISALLOW_REMOVE_USER` is set on the system user or by an admin policy.
- Guests left by earlier sessions are removed when the screen comes back.
- **Glass**: cards and the toolbar use the taskbar's frosted bar (the palette's `system_accent2_900` at
  55%), the panel and menus its app library (65%), each blurring only what is behind it (48dp, blur
  regions of the window as the taskbar draws them). No scrim over the wallpaper. Without window blurs
  (virgl, a weak GPU, Reduce blur, battery saver) the surfaces are solid (90%).
- **Keyboard and screen reader**: every control has a label; cards say "Sign in as Ana" and "Session
  open", the PIN pad's keys say their digit, the password field says "Password of Ana", menus, the
  panel and dialogs are announced as panes, the screen title, the panel's name and dialog titles are
  headings, switches say on or off, errors are read when they appear (politely: they do not cut off
  speech) and the wait after too many tries is read once, not every second. Signing in says "Signing
  in". The keyboard focus is the PC apps' thick primary outline: it starts on the first card, goes to
  the panel's entry when a card opens, back to the card on Back or Esc, and back to the toolbar button
  when its menu closes. Esc closes a menu or the panel. A card's three dots button shows while it has
  the focus.
- Right to left languages mirror everything; the panel goes to the right. With animations off, the
  transforms become fades.
- The status bar is hidden for this window (the headless system user has no taskbar).

## Login screen settings

Settings > System > Login screen (Settings repository) writes four `Settings.Global` values, which this
screen reads (`LoginSettings`, `UserDirectory.readLoginOptions`) and follows live (a content observer
on each key), so a change shows at once if the login screen is up and otherwise at the next start.
Global, because this screen runs as the headless system user and `Settings.Secure` is per user. All off
and no default user is the screen as before.

| Key | Meaning |
| --- | --- |
| `pc_login_hide_guest` | 1 hides "Use as guest" (also hidden by `config_showGuestButton` and the restrictions) |
| `pc_login_hide_add_user` | 1 hides "Add user" |
| `pc_login_default_user` | id of the default user; -1 or unset for none. A user that is gone is ignored |
| `pc_login_straight` | 1 with a default user: the screen opens that user's PIN, password or pattern panel with no cards. Back reads "Other users" and shows the cards until the next visit |

With "straight" on, the first visit after boot signs a default user without a lock in with no click; later
visits open the panel with its Sign in button, so signing out does not sign the same user straight back in.
It is not a lock-out: Other users always leads back to the cards.

## Screenshot

![The login screen.](docs/screenshots/08-login.png)

The login screen of an installed system, taken in QEMU/KVM at 1920x1080.

## Code

- `core/`: plain Kotlin, no Android. `LoginRoster` (who is listed, stale guests), `PodSize`,
  `AdditionRules` (Add user and Use as guest: shown, disabled or hidden, as a rule table),
  `LoginController` (panel, credential check, sign in, add and sign in, busy and error state, what is
  carried into the session) over the `UserDirectory` port, `PowerRules` (when Restart and Shut down
  ask), `RemovalController` (Remove user: approvers, block rules as a table, credential check,
  removal) over the `UserRemoval` port; both ports share `UserLocks`.
- `src/`: `AndroidUserDirectory` (UserManager, ActivityManager, LockPatternUtils; implements both
  ports), `KeyboardLayouts`, `AccessibilityToggles` (the switches as a table over the settings of user
  0), `PowerControl`, `LoginViewModel` (one worker thread, user change broadcasts), `UserAvatars`,
  `AccessibilityLauncher`, `LoginActivity` (home, bars, blur state) and the Compose UI in `ui/`:
  `LoginTheme` (shapes, motion), `Glass`, `AccountCards`, `SignInPanel`, `Toolbar` (toolbar and menus),
  `LoginContent` (layout, container transform, clock, wallpaper), `PinEntry`, `PatternEntry`,
  `RemoveUserDialog`; `UserWallpapers` reads the chosen user's lock screen wallpaper.
- `etc/`: privileged permissions, and `preinstalled-packages-pclogin.xml`, which installs the app for
  the system user only.

## Tests

```sh
core/run_tests.sh                        # JUnit tests of core/, with external/kotlinc and JUnit from prebuilts
python3 -m unittest discover -s tests    # UI strings: both languages, same placeholders, no em dash
tools/typecheck.sh                       # compiles core + Compose UI against the prebuilts (needs a previous build's out/)
```

In Soong: `PcLoginCoreTests` (`java_test_host`).

## Build integration

- local manifest: `<project path="packages/apps/PcLogin" name="android_packages_apps_PcLogin" remote="pc" revision="lineage-24.0" />`
- `vendor/pc/ui/pc_login.mk` (branch `login`) adds `PcLogin`; it pulls `privapp-permissions-pclogin.xml`
  and `preinstalled-packages-pclogin.xml` through `required`.

## Not done yet

- The Grade layout has not run on a device yet: only the host tests and the Compose typecheck ran.
  The screenshot above is the previous layout.
- The magnifier switch turns the magnification feature of user 0 on and off; Android has no readable
  "magnifying now" state for an app, so the switch shows the feature, not the zoom.
- The status bar comes back if SystemUI shows it on its own; hiding it for good is a SystemUI change.
- Removing a user: an admin whose lock is a pattern cannot approve on this screen (no pattern input yet).
- `RemovalController` has no host tests yet.

## License

Apache License 2.0, see [LICENSE](LICENSE). Copyright 2026 Mateus Seiboth. Third-party code keeps its own
license (see Credits).

## Credits

- [LineageOS](https://lineageos.org) ([GitHub](https://github.com/LineageOS)): the base system and build this app is part of.
- [Android Open Source Project](https://source.android.com): the platform, its headless system user mode and multi-user APIs, Jetpack Compose and Material 3.

Thanks to everyone behind these projects. Files taken from them keep their original licenses and copyright notices.
