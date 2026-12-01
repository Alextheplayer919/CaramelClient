## SweetLoader signature rules (sweetloader.SweetLoaderSignatureRulesManager)
- Rule sources resolve in a fixed order: the host's **own** copy is authoritative, Levi's upstream repo is the fallback, and the bundled asset (`resources/sweetloader/sweetloader_signature_rules_source.json`) is the last resort for offline launches. Keep the bundled snapshot refreshed тАФ it must contain every rule the live source has (e.g. the 1.26.50 rule), or an offline launch will reject a version the online source would accept.

### What the gate does and does not cover (2026-11-28)
- The gate only covers the byte-pattern hooks. The EGL present boundary, the RTTI/vtable seams and
  the ImGui menu shell need no rule and are installed before `GameHookRulesConfigured()` is even
  consulted (`InitGameHooks` / `PumpGameHookInstall` in `src/pl/runtime/GameHooks.cpp`). On an
  uncovered build the menu draws; the modules behind it report themselves unavailable.
- Newest builds seen while this was written: **1.26.66** (26.66, 2026-11-19) and **1.26.70.26**
  (beta, 2026-11-17). The `NativeLibraryVersionGate` thresholds are at-least comparisons, so those
  builds keep the 26.60 library set (PairIP mapped, `libHttpClient.Android.so` / `libmaesdk.so` /
  `libPlayFabMultiplayer.so` loaded from the APK) and `BedrockTransport` keeps them on NetherNet;
  `NativeLibraryVersionGateTest` and `BedrockTransportTest` pin both.
- The pinned default in `MsftAuthManager.DEFAULT_GAME_VERSION` is `1.26.66`. It is only a fallback:
  the preparer sets the active instance's version for every launch.

### The shipped ceiling is 1.26.62.01 (do not fake a newer rule)
- The bundled rules (revision 9) cover **1.26.60.04** and **1.26.62.01** in addition to everything
  up to 1.26.50.99. Nothing else in the 1.26.51..1.26.62 band is covered: `PreloaderRules
  .newerThanRules` reports "newer than the rules" for anything above 1.26.62.01 and the launcher
  warns (GAME_NEWER_THAN_RULES) rather than handing the sweetloader a rule that matches nothing.
  `PreloaderRulesTest.theShippedRulesCoverOneTwoSixSixtyAndStopThere` pins the ceiling.
- Never widen a range across a build you have not derived from. 1.26.60.04 and 1.26.62.01 ship the
  same 342,231,392-byte `libminecraftpe.so`; 1.26.60.28 is 368,150,880 bytes and its patterns differ,
  so `1.26.60.04 - 1.26.60.99` would point the hooks at the wrong addresses on `.28`.
- The RTTI-slot seams (player render slot 17, `ClientInstance` local-player slot 31) resolve by name
  and are not tied to the byte rules; the menu/HUD byte-pattern hooks are what go dark.
- Covering another build is `tools/gen-menu-rule --apk <path> --version <build> --merge` plus
  `scripts/sign_sweetloader_rules.py --key <private.pem>`; the private key is in the release
  environment, never in the repo (see `docs/sweetloader-rule-signing.md`). The remote refresh
  (`SweetLoaderSignatureRulesManager.refreshRemoteRules`) delivers the re-signed file to existing
  installs without an app update — but only to installs whose bundled public key matches the
  signing key.

### Menu/HUD entries derived for 1.26.60.04 and 1.26.62.01 (2026-12-01)
- `tools/gen-menu-rule` derives the four `sigs` patterns and `isShowingMenuVtableIndex` from a real
  `libminecraftpe.so`: `PauseScreenController` / `HudScreenController` are found by RTTI name (slot 0
  destructor, slot 7 open), and the menu index is the `ClientInstance` slot whose `getScreen` thunk
  names `"pause_screen"` (152 on 1.26.50.04 — what the shipped `.00..19` rule says — and 150 on both
  1.26.60.04 and 1.26.62.01). It refuses to emit a pattern that does not match exactly one site.
- Both entries are merged into the bundled rules (revision 9) and signed; `PreloaderRulesTest` and
  `docs/sweetloader-compatibility.md` were updated to match. The signing key was rotated on the same
  day because the previous pair had no private half anywhere in the project.
- Each pattern was cross-checked against 1.26.50.04, where the shipped `.00..19` rule says which
  four functions are right; all four land on those functions and nowhere else. Nothing was run in
  the game, and 1.26.60.2x/1.26.60.30 are different libraries that these patterns do not describe.
