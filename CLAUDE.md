# PcLogin: notes for agents

- Never run `m`/`lunch`/soong here to test: `core/run_tests.sh`, `python3 -m unittest discover -s tests` and
  `tools/typecheck.sh` (README, "Tests"). Keep JVMs at -Xmx1.5g or less.
- Logic goes in `core/` (no Android); `src/` only wires Android (`AndroidUserDirectory` implements the
  `UserDirectory` port) and draws.
- Tables over if/else: `AdditionRules` rule lists, `PodSize.forCount`, `KIND_RULES`, `CHECK_ERRORS`,
  `CREDENTIAL_FIELDS`, `FEATURES` (AccessibilityToggles), `POWER_ROWS`, `MESSAGES`. Names start with an English verb or prefix.
- UI text: pt-BR in `res/values-pt`, English in `res/values`; what happened and what to do, no em dash, no
  design explanations (`tests/test_strings.py`).
- Layout: the "Grade" mockup (~/android/mockups/login-concepts.html, tab 2). Look: the other PC apps win
  over the mockup (PcInstaller ui/Design.kt and Motion.kt, SetupWizard pc/ui, Files' menus, PcBar's glass);
  keep `ui/LoginTheme.kt` and `ui/Glass.kt` in step with them. Googlebook's Login app is not a reference.
- No new tests in this project (owner's rule); keep the existing ones compiling and passing.
- Signing in checks the credential here; the bouncer skip lives in frameworks/base (LockSettingsService
  LoginVerification, `config_loginScreenPackage`). Never add another way to skip it.
- The headless system user setup (props, overlays, flags, sysconfig) lives in `vendor/pc/ui` (`pc_login.mk`).
- Commits: no AI attribution lines.
