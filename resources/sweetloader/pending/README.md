# Pending menu/HUD rules

`menu-rules.json` holds rules derived from real `libminecraftpe.so` builds that are **not** in the
bundled rules file yet. They are inert: nothing loads this directory.

They are here rather than merged because the bundled file is signed
(`sweetloader_signature_rules_source.json.sig`, verified by CI and by
`SweetLoaderRulesSignatureTest`) and the signing key is not in the repository.

To land one:

```
tools/gen-menu-rule --merge --so <libminecraftpe.so> --version <build>
scripts/sign_sweetloader_rules.py --key <private.pem>
```

Then relax `PreloaderRulesTest.theShippedRulesStopAtOneTwoSixFiftyNinetyNine`, which pins the
newest covered version, and regenerate the table in `docs/sweetloader-compatibility.md`
(`SweetLoaderCompatibilityDocTest` fails until it matches the file).

`--merge` replaces the entry with the same `min`/`max` pair and bumps `revision`. It refuses to
write an entry whose patterns do not match exactly one site in the library it was derived from.

See `docs/binary-analysis-26.44-26.62.md` for how each value was derived and cross-checked.
