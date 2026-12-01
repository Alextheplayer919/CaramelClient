# SweetLoader and Minecraft compatibility

Which Minecraft Bedrock builds the sweetloader's hook rules cover, and what happens on a build they do
not. The rules themselves live in `resources/sweetloader/sweetloader_signature_rules_source.json` and are
delivered to the native side at launch; this page is the human-readable index of that file.

The rule file is the source of truth. This table is regenerated from it and a test
(`SweetLoaderCompatibilityDocTest`) fails when the two disagree, so a rule added without a doc update
is a red build rather than a silently stale page.

## Support policy

- **A build is supported when a rule's range contains it.** The rules are per-range, not per-exact
  build, so a point release inside a range is covered without a new rule.
- **A build above every range is unsupported, not broken.** The client warns, the hooks
  fail closed, and the launcher still starts the game — no hook means no in-game modules, not a
  crash.
- **A build below every range is unsupported the same way.** There is no floor rule older than the
  oldest entry in the table.
- **The signature set is versioned by `revision`.** A new rule file is published separately from the
  app, signed, and verified by the client before use (see `sweetloader-rule-signing.md`), so a new
  Minecraft build needs a rule update, not an app update.

## Covered builds

The table is generated from `sweetloader_signature_rules_source.json` (revision 9 at the time of
writing). "Hooks" is the set of native seams the range resolves for; an unresolved seam disables
only the features that need it.

<!-- BEGIN GENERATED: sweetloader-compatibility -->
| Range (min - max) | Hooks resolved |
| --- | --- |
| 1.21.132 - 1.26.39.99 | floor rule: the 1.26.30 signatures and the render slot |
| 1.26.30.32 - 1.26.30.32 | per-build signatures |
| 1.26.31 - 1.26.31 | per-build signatures |
| 1.26.32 - 1.26.32 | per-build signatures |
| 1.26.33 - 1.26.33.99 | per-build signatures (widened to cover 1.26.33.1) |
| 1.26.40.00 - 1.26.40.19 | 1.26.40 signatures |
| 1.26.40.20 - 1.26.40.20 | per-build signatures |
| 1.26.40.26 - 1.26.40.26 | per-build signatures |
| 1.26.40.27 - 1.26.40.27 | per-build signatures |
| 1.26.40.30 - 1.26.40.99 | 1.26.40 signatures |
| 1.26.50.00 - 1.26.50.19 | 1.26.50 signatures |
| 1.26.50.20 - 1.26.50.23 | per-build signatures |
| 1.26.50.24 - 1.26.50.24 | per-build signatures |
| 1.26.50.25 - 1.26.50.25 | per-build signatures |
| 1.26.50.26 - 1.26.50.99 | 1.26.50 signatures |
| 1.26.60.04 - 1.26.60.04 | per-build signatures, menu slot 150 (derived 2026-12-01) |
| 1.26.62.01 - 1.26.62.01 | per-build signatures, menu slot 150 (derived 2026-12-01) |
<!-- END GENERATED: sweetloader-compatibility -->

## Adding a build

1. Derive the entry with `tools/gen-menu-rule --apk <path> --version <build>`. It finds the menu and
   HUD functions by RTTI name and the menu slot through the `"pause_screen"` thunk, and refuses a
   pattern that does not match exactly one site. Widen an existing range only when the patterns are
   unchanged; a build with a different library (different file size) needs its own entry.
2. Merge it: `tools/gen-menu-rule --apk <path> --version <build> --merge`. That replaces an entry
   with the same range and bumps `revision`.
3. Re-sign the file (`scripts/sign_sweetloader_rules.py --key <private.pem>`; see
   `sweetloader-rule-signing.md` for where the key lives).
4. Update the generated table above and `PreloaderRulesTest`'s ceiling; the tests fail until both
   match.

## Known limitations

- The engine image loader signature (`imageLoaderSig`) is build-specific and matches zero places on
  some newer builds; when it does not match, the cape seam stays off and the feature falls back
  rather than patching a wrong address.
- The player-render hook resolves its vtable slot by RTTI name at runtime, so it survives a version
  bump that a byte pattern would not, but the detour only draws once a mesh is published; a slot
  that resolves to a non-executable address is refused.
- The player-render seam resolves through the `resolveVtableFunction(type, 17)` index fallback on
  every build from 1.26.44 to 1.26.62, because `playerRenderVtableIndex` is 17 across the range.
  The self-locating string scan (`resolveVtableSlotReferencingString`) had walked the typeinfo
  (`_ZTI`) as if it were the vtable (`_ZTV`) and so resolved nothing; that walk base is fixed, and
  the index remains the fallback. See `docs/binary-analysis-26.44-26.62.md`.
