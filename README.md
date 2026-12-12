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
  away, and the rest of the screen is only the wallpaper. The panel has the picture (64dp), the name
  (24sp), the status, the PIN or password field (the setup's outlined field: show and hide, "Caps Lock
  is on", errors), Back and Sign in. A wrong try shakes the panel; too many tries lock the field for the
  seconds the lock settings service returns. Back or Esc turns the panel back into its card. A user
  without a lock signs in with the button; a user with a pattern gets "Continue" and the user's own lock
  screen. The guest's panel says the session is temporary and its files are deleted.
- **Signing in**: the PIN or password is checked by the lock settings service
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
  open", menus are announced as panes, switches say on or off, errors are read when they appear. The
  keyboard focus is the PC apps' thick primary outline. Esc closes a menu or the panel.
- Right to left languages mirror everything; the panel goes to the right. With animations off, the
  transforms become fades.
- The status bar is hidden for this window (the headless system user has no taskbar).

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
  `LoginContent` (layout, container transform, clock), `RemoveUserDialog`.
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
