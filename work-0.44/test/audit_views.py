#!/usr/bin/env python3
import re
import sys
from pathlib import Path

ROOT = Path("/root/sith-os/app/java/com/sith/os")

def extract_method_body(src: str, pattern: str):
    m = re.search(pattern, src)
    if not m:
        return None
    i = src.find("{", m.end() - 1)
    if i == -1:
        return None
    depth = 0
    in_str = False
    in_chr = False
    in_line = False
    in_blk = False
    j = i
    while j < len(src):
        ch = src[j]
        nxt = src[j + 1] if j + 1 < len(src) else ""
        if in_line:
            if ch == "\n":
                in_line = False
        elif in_blk:
            if ch == "*" and nxt == "/":
                in_blk = False
                j += 1
        elif in_str:
            if ch == "\\":
                j += 1
            elif ch == '"':
                in_str = False
        elif in_chr:
            if ch == "\\":
                j += 1
            elif ch == "'":
                in_chr = False
        else:
            if ch == "/" and nxt == "/":
                in_line = True
                j += 1
            elif ch == "/" and nxt == "*":
                in_blk = True
                j += 1
            elif ch == '"':
                in_str = True
            elif ch == "'":
                in_chr = True
            elif ch == "{":
                depth += 1
            elif ch == "}":
                depth -= 1
                if depth == 0:
                    return src[i + 1 : j]
        j += 1
    return None

def strip_comments_and_strings(code: str) -> str:
    code = re.sub(r"//.*", "", code)
    code = re.sub(r"/\*[\s\S]*?\*/", "", code)
    code = re.sub(r'"(?:\\.|[^"\\])*"', '""', code)
    return code

def audit_view(name: str):
    p = ROOT / f"{name}.java"
    print(f"=== VIEW AUDIT: {name} ===")
    if not p.exists():
        print(f"  FAIL: missing {p}")
        return 1
    src = p.read_text(encoding="utf-8")
    fails = 0
    warns = 0

    def check(cond, ok_msg, fail_msg):
        nonlocal fails
        if cond:
            print(f"  OK: {ok_msg}")
        else:
            print(f"  FAIL: {fail_msg}")
            fails += 1

    check(re.search(rf"\bfinal\s+class\s+{name}\s+extends\s+View\b", src) is not None,
          f"final class {name} extends View",
          f"Missing 'final class {name} extends View'")
    check(re.search(rf"\b{name}\s*\(\s*Context\s+\w+\s*,\s*SynthHand\s+\w+\s*\)", src) is not None,
          "Constructor (Context, SynthHand) present",
          "Missing constructor (Context, SynthHand)")

    quiet_body = extract_method_body(src, r"\bvoid\s+quiet\s*\(\s*\)\s*\{")
    check(quiet_body is not None, "void quiet() method present", "Missing void quiet() method")

    detach_body = extract_method_body(src, r"\bvoid\s+onDetachedFromWindow\s*\(\s*\)\s*\{")
    check(detach_body is not None and "quiet()" in detach_body,
          "onDetachedFromWindow() calls quiet()",
          "onDetachedFromWindow() missing or does not call quiet()")

    # Check up to 10 fingers
    has_10 = bool(re.search(r"\b10\b|\bMAX\s*=\s*10\b|\bnew\s+\w+\s*\[\s*10\s*\]", src))
    check(has_10, "Up to 10 fingers support indicated", "Could not confirm 10-finger capacity")

    check("SynthLook" in src, "Uses SynthLook colours", "Does not reference SynthLook")
    check("by.hue()" in src or ".hue()" in src, "Uses hue() colour", "Does not call hue()")
    check("setContentDescription(" in src, "Sets contentDescription", "Missing setContentDescription(...)")

    # Check text sizes (sp or px-scaled)
    small_text = []
    for m in re.finditer(r"setTextSize\s*\(([^)]+)\)", src):
        arg = m.group(1).strip()
        # Extract plain literal number if e.g. 11f, 12, 10f
        num_m = re.match(r"(\d+(?:\.\d+)?)f?$", arg)
        if num_m and float(num_m.group(1)) < 11.0:
            small_text.append(arg)
        # Check density/sp multiplier e.g. 10 * d or TypedValue.COMPLEX_UNIT_PX, 10 * sp
        num_m2 = re.search(r",\s*(\d+(?:\.\d+)?)f?\s*$", arg)
        if num_m2 and float(num_m2.group(1)) < 11.0:
            small_text.append(arg)
    check(not small_text, "Text size check passed (>= 11 sp)", f"Potential text < 11 sp: {small_text}")

    # Check onDraw for allocations
    ondraw_body = extract_method_body(src, r"\bvoid\s+onDraw\s*\(\s*Canvas\s+\w+\s*\)\s*\{")
    if ondraw_body is None:
        print("  FAIL: Missing onDraw(Canvas)")
        fails += 1
    else:
        clean = strip_comments_and_strings(ondraw_body)
        news = re.findall(r"\bnew\s+[A-Za-z_]\w*", clean)
        check(not news, "No 'new' allocation in onDraw", f"Allocation(s) in onDraw: {news}")
        if "invalidate(" in clean or "postInvalidate(" in clean:
            has_guard = "if" in clean
            if not has_guard:
                print("  WARN: onDraw calls invalidate without obvious 'if' guard!")
                warns += 1
            else:
                print("  OK: onDraw calls invalidate conditionally (guarded by if)")
        else:
            print("  OK: onDraw does not call invalidate unconditionally")

    print(f"  VIEW SUMMARY {name}: fails={fails} warns={warns}")
    return fails

def audit_audio(name: str, methods):
    p = ROOT / f"{name}.java"
    if not p.exists():
        print(f"=== AUDIO ALLOC AUDIT: {name} missing ===")
        return 1
    src = p.read_text(encoding="utf-8")
    fails = 0
    print(f"=== AUDIO ALLOC AUDIT: {name} ===")
    for meth in methods:
        body = extract_method_body(src, rf"\b{meth}\s*\([^)]*\)\s*\{{")
        if body is None:
            continue
        clean = strip_comments_and_strings(body)
        news = re.findall(r"\bnew\s+[A-Za-z_]\w*", clean)
        if news:
            print(f"  FAIL: {name}.{meth}() allocates: {news}")
            fails += 1
        else:
            print(f"  OK: {name}.{meth}() has 0 'new' allocations")
    return fails

def main():
    total_fails = 0
    for arg in sys.argv[1:]:
        if arg in ("SynthSaber", "SynthHarp", "SynthStorm", "SynthWheel"):
            total_fails += audit_view(arg)
        elif arg == "SynthDark":
            total_fails += audit_audio(arg, ["want", "run"])
        elif arg.startswith("SynthTone"):
            total_fails += audit_audio(arg, ["start", "hit", "chunk", "next"])
    sys.exit(1 if total_fails > 0 else 0)

if __name__ == "__main__":
    main()
