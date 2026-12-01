#!/usr/bin/env python3
"""Host tests for ``tools/gen-menu-rule`` — the pure logic and the shipped entries.

Deriving an entry needs a real 340 MB `libminecraftpe.so`, so that half is exercised by hand
against downloaded libraries. What is pinned here is everything a wrong edit would silently break:
the version ordering, the idempotent replace, the revision bump, the mask decisions, the "refuse an
incomplete entry" guard, and the shape of the entries already shipped in
`resources/sweetloader/sweetloader_signature_rules_source.json`.

Run:  python3 tools/tests/gen_menu_rule_test.py
Exit code 0 on success, 1 on any failure.
"""

import importlib.machinery
import importlib.util
import json
import os
import sys

HERE = os.path.dirname(os.path.abspath(__file__))
TOOL = os.path.join(os.path.dirname(HERE), "gen-menu-rule")
SHIPPED = os.path.join(os.path.dirname(os.path.dirname(HERE)),
                       "resources", "sweetloader", "sweetloader_signature_rules_source.json")

FAILURES = []


def check(name, cond):
    if cond:
        print("  ok   %s" % name)
    else:
        print("  FAIL %s" % name)
        FAILURES.append(name)


def load_tool():
    loader = importlib.machinery.SourceFileLoader("gen_menu_rule", TOOL)
    spec = importlib.util.spec_from_loader("gen_menu_rule", loader)
    module = importlib.util.module_from_spec(spec)
    loader.exec_module(module)
    return module


def test_version_key(m):
    check("1.26.50.00 sorts before 1.26.60.04",
          m.version_key("1.26.50.00") < m.version_key("1.26.60.04"))
    check("a three-part version reads as .00",
          m.version_key("1.26.62") == m.version_key("1.26.62.00"))
    check("1.26.62.01 sorts after 1.26.62",
          m.version_key("1.26.62.01") > m.version_key("1.26.62"))


def test_merge_rule(m):
    doc = {"revision": 7, "rules": [{"min": "1.26.50.26", "max": "1.26.50.99"}]}
    entry = {"min": "1.26.60.04", "max": "1.26.60.04", "isShowingMenuVtableIndex": 150}
    merged = m.merge_rule(doc, entry)
    check("revision bumped", merged["revision"] == 8)
    check("entry appended", len(merged["rules"]) == 2)
    check("input document untouched", len(doc["rules"]) == 1)
    again = m.merge_rule(merged, entry)
    check("re-merging replaces rather than duplicates", len(again["rules"]) == 2)
    check("replace is idempotent on the revision", again["revision"] == 9)
    check("rules stay sorted by version",
          [r["min"] for r in again["rules"]] == ["1.26.50.26", "1.26.60.04"])


def test_has_derived_content(m):
    complete = {
        "isShowingMenuVtableIndex": 150,
        "sigs": {k: "AA BB" for k in ("pauseMenuDtorSig", "pauseMenuOpenSig",
                                      "hudScreenDtorSig", "hudScreenOpenSig")},
    }
    check("complete entry accepted", m.has_derived_content(complete))
    check("missing index refused", not m.has_derived_content({**complete,
                                                              "isShowingMenuVtableIndex": None}))
    partial = json.loads(json.dumps(complete))
    del partial["sigs"]["hudScreenOpenSig"]
    check("missing signature refused", not m.has_derived_content(partial))
    check("empty entry refused", not m.has_derived_content({}))


def test_instruction_mask(m):
    # bl: displacement in the low bytes, opcode byte (0x94) kept.
    mask = m.instruction_mask("bl", "#0xe4c2a48", b"\x4b\x94\x01\x95")
    check("bl masks the displacement and keeps the opcode", mask == ["??", "??", "??", "95"])
    # adrp: immlo lives in the top byte, so the whole word is masked.
    mask = m.instruction_mask("adrp", "x8, #0x12cc9000", b"\x68\x43\x04\x90")
    check("adrp masked whole", mask == ["??"] * 4)
    # A field-offset load keeps its register bytes.
    mask = m.instruction_mask("ldr", "x0, [x19, #0xac8]", b"\x60\x66\x45\xf9")
    check("ldr masks only the offset", mask == ["60", "??", "??", "F9"])
    # A register-only instruction keeps every byte.
    mask = m.instruction_mask("mov", "x29, sp", b"\xfd\x03\x00\x91")
    check("mov keeps every byte", mask == ["FD", "03", "00", "91"])


def test_shipped_derived_entries(m):
    # Every entry at or above 1.26.60 came out of tools/gen-menu-rule, so it must still look like
    # one: a pinned menu index, the render slot, whole instructions, and no all-wildcard pattern.
    with open(SHIPPED, encoding="utf-8") as handle:
        doc = json.load(handle)
    rules = doc.get("rules") or []
    derived = [r for r in rules if m.version_key(r.get("min", "0")) >= m.version_key("1.26.60.04")]
    check("the 1.26.60+ entries are shipped", len(derived) >= 2)
    for entry in derived:
        label = "%s-%s" % (entry.get("min"), entry.get("max"))
        check("%s has derived content" % label, m.has_derived_content(entry))
        check("%s pins a menu index" % label,
              isinstance(entry.get("isShowingMenuVtableIndex"), int))
        check("%s pins the render slot" % label, entry.get("playerRenderVtableIndex") == 17)
        for key, value in (entry.get("sigs") or {}).items():
            tokens = value.split()
            check("%s %s is a whole number of instructions" % (label, key), len(tokens) % 4 == 0)
            check("%s %s is not all wildcards" % (label, key), tokens.count("??") < len(tokens))
            check("%s %s spells every byte as two hex digits" % (label, key),
                  all(t == "??" or (len(t) == 2 and all(c in "0123456789ABCDEF" for c in t))
                      for t in tokens))
    covered = {(r.get("min"), r.get("max")) for r in rules}
    check("no duplicate ranges", len(covered) == len(rules))


def main():
    m = load_tool()
    print("version_key")
    test_version_key(m)
    print("merge_rule")
    test_merge_rule(m)
    print("has_derived_content")
    test_has_derived_content(m)
    print("instruction_mask")
    test_instruction_mask(m)
    print("shipped derived entries")
    test_shipped_derived_entries(m)
    if FAILURES:
        print("\n%d failure(s)" % len(FAILURES))
        return 1
    print("\nall checks passed")
    return 0


if __name__ == "__main__":
    sys.exit(main())
