# Pending upstream patches

## `berryapi-replay-c-abi.patch`

A C ABI for BerryAPI's `ReplayService` (`berry/replay_c.h` + its adapter and host test),
so a host that `dlopen`s `libBerryAPI.so` can load a replay and drive playback without
linking BerryAPI's C++ surface.

**Applied upstream.** Merged into `Lynxifyy/BerryAPI` as PR #16 (merge commit `b44f8fb4`),
so the file is kept here only as a historical record of the change; the sweetloader bridge and
the client mirror in this repository are built against the merged `berry/replay_c.h`.

To apply:

```sh
git clone https://github.com/Lynxifyy/BerryAPI && cd BerryAPI
git checkout -b lynxifyy/replay-c-abi
git am docs/patches/berryapi-replay-c-abi.patch   # or: git apply <patch>
git push -u origin lynxifyy/replay-c-abi
```

Verified locally before export: `test_replay_c: all checks passed`; the four `BERRY_*`
symbols export in `libBerryAPI.so` (`nm -D`); `dlopen_test: ALL OK`; `check-sources`
complete.

The client side of the same contract is `ReplayAbi` and `GovernorAbi` in
`app/src/main/java/org/chimeramc/client/core/replay/` and `.../core/mods/fps/`, so an ABI
drift fails a unit test once the library half lands.

## `dobby-get-version.patch`

A build fix for the Dobby snapshot vendored inside BerryAPI (`third_party/Dobby`), not for
BerryAPI itself. `include/dobby.h` declares `DobbyGetVersion()`, but the vendored sources do
not define it. BerryAPI's Dobby backend calls it from `CanHook()`, so `libBerryAPI.so` ends
up with an undefined `DobbyGetVersion` jump slot; a `libdobby.so` built from that snapshot
does not export it, and `dlopen(RTLD_NOW)` fails with "cannot locate symbol
DobbyGetVersion" before `BERRY_Version` is reached. The patch adds the missing one-line
implementation and its CMake entry.

The bundled `app/src/main/jniLibs/arm64-v8a/libdobby.so` is built from the patched tree.
The pair bundled before this sync had the same gap: the old `libBerryAPI.so` also
imported `DobbyGetVersion`, and the old `libdobby.so` did not export it, so BerryAPI could
not load on device at all. Rebuilding both halves fixes an existing failure; the verifier
change is what keeps it fixed. `scripts/verify_berryapi_abi.py` rejects a `libdobby.so`
that does not export every Dobby symbol `libBerryAPI.so` imports, so this cannot regress
silently. The patch is not upstream yet; the next BerryAPI sync should either keep it or
pick up an upstream `DobbyGetVersion` definition.

To apply:

```sh
git clone https://github.com/Lynxifyy/BerryAPI && cd BerryAPI
git apply /path/to/docs/patches/dobby-get-version.patch
tools/build-android.sh
```
