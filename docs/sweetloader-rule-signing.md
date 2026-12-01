# Signing the sweetloader rule file

The sweetloader's hook rules decide which code addresses in `libminecraftpe.so` get patched. They
ship as a data file (`resources/sweetloader/sweetloader_signature_rules_source.json`) rather than as
compiled-in constants, so a new Minecraft build can be supported by publishing a new rule file
instead of shipping an app update.

That makes the file remote input, and remote input that selects patch addresses is the most
dangerous kind there is. A tampered rule file could point the hooks anywhere. The file is therefore
**signed**, and the client verifies the detached signature before installing it.

## What ships

| Asset | Purpose |
| --- | --- |
| `resources/sweetloader/sweetloader_signature_rules_source.json` | The rules themselves |
| `resources/sweetloader/sweetloader_signature_rules_source.json.sig` | Detached base64 signature over the exact bytes of the rule file |
| `resources/sweetloader/sweetloader_rules_public_key.pem` | The public key the client verifies against |

All three are merged into the app's assets by `app/build.gradle`
(`assets.srcDirs += rootProject.file('resources')`), so the bundled copy is self-verifying.

## Scheme

RSA-SHA256 through the platform's own `java.security.Signature`
(`SweetLoaderRulesSignature.ALGORITHM = "SHA256withRSA"`). There is no bespoke padding or comparison
code: the format is one every signing tool already speaks, and the verifier is the one the platform
ships.

The signature covers the **exact bytes** of the file. Re-serialising the JSON changes those bytes
(key order, spacing), so a signature made over a parsed document would not match the file on disk.
Always sign the file, never a re-encoded copy.

## Signing

The private key is **not** in this repository and must never be committed: whoever holds it can
sign a rule file that patches any address in every user's game, which is exactly what this scheme
exists to prevent.

| Key | Where |
| --- | --- |
| Private (`sweetloader-rules-signing-key.pem`, RSA-3072, mode 600) | the release environment only |
| Public (`resources/sweetloader/sweetloader_rules_public_key.pem`) | the repository, bundled in the APK |

```bash
python3 scripts/sign_sweetloader_rules.py --key /path/to/sweetloader-rules-signing-key.pem
python3 scripts/sign_sweetloader_rules.py --verify      # checks the shipped pair
```

`openssl pkey -in <private.pem> -pubout -outform DER | sha256sum` is the key's fingerprint; it must
match the public key in the repository or the client will refuse everything signed with it.

### Rotation (2026-12-01)

The key pair in use before this date had no private half anywhere in the project, so the rules could
not be re-signed and 1.26.60+ stayed uncovered. A fresh RSA-3072 pair replaced it:

* fingerprint `e5aa3bd6 296e9007 5e5b9236 d8600482 489e9d45 4d08b226 d4423d75 8b2b3800`
  (SHA-256 of the SPKI DER);
* the private half lives outside the repository, in the release environment, and is backed up
  there — losing it means the next rotation, and a rotation means every already-installed build
  keeps using its bundled rules until it updates the app, because the trust anchor is the public
  key compiled into the APK.

Sign the rule file and the signature together, from the same bytes, and commit both.

The signer writes `resources/sweetloader/sweetloader_signature_rules_source.json.sig` beside the rule
file. Commit the updated rule file **and** its signature together; a signature made before the last
edit to the rules will not verify.

## Verification in the client

`SweetLoaderSignatureRulesManager.refreshRemoteRules` fetches the rule file, then fetches
`<url>.sig`, and accepts the rule set only when `SweetLoaderRulesSignature.verify(...)` returns true
with the bundled public key. The behaviour is deliberately fail-closed:

* no bundled public key -> the remote path is closed and the bundled rules stay in use;
* a missing or malformed signature -> refused;
* a signature from a different key -> refused;
* a rule file that fails to verify -> the next source is tried, and the bundled rules remain the
  floor.

Only a verified rule set is written, and the recorded source is `remote-signed` so Diagnostics can
say the file was checked (`diagnostics_rules_remote` = "Remote (signature verified)").

## Rotating the key

A new key means a new `sweetloader_rules_public_key.pem` and a re-signed rule file. Because the client
holds only the public key, rotation is an app release: an old client cannot verify a rule file
signed with a new key, and will keep using its bundled rules until it is updated. That is the
intended failure mode — the client falls back rather than trusting an unverifiable file.

## CI

`.github/workflows/android.yml` runs `scripts/tests/sign_sweetloader_rules_test.py` (round trip,
tamper refusal, missing signature, and the shipped pair) and then
`python3 scripts/sign_sweetloader_rules.py --verify`, so a rule file committed without a matching
signature fails the build rather than silently disabling every remote rule set.
