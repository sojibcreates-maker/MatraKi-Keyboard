#!/usr/bin/env python3
"""MatraKi 1.6.3: finish what macdeployqt leaves undone in a Homebrew Qt build.

macdeployqt copies Homebrew dylibs into Contents/Frameworks but does not follow
their own @rpath dependencies (e.g. libbrotlidec -> @rpath/libbrotlicommon),
so the cocoa platform plugin fails to dlopen and the app aborts with
"Could not load the Qt platform plugin cocoa even though it was found".

    python3 tools/macos/bundle_deps.py MatraKi.app [--check]

Walks every Mach-O file in the bundle, copies any dependency that is not in
the bundle (Homebrew absolute paths, unresolvable @rpath/@loader_path names)
into Contents/Frameworks, rewrites the references to
@executable_path/../Frameworks/<name>, and repeats until nothing is missing.
--check only reports, and exits 1 when a dependency would not load.
"""
import os, subprocess, sys, shutil, glob

app = os.path.abspath(sys.argv[1])
check_only = "--check" in sys.argv
contents = os.path.join(app, "Contents")
fw = os.path.join(contents, "Frameworks")
exe_dir = os.path.join(contents, "MacOS")
os.makedirs(fw, exist_ok=True)

SEARCH = []
for p in ("/opt/homebrew/lib", "/usr/local/lib"):
    if os.path.isdir(p):
        SEARCH.append(p)
for opt in ("/opt/homebrew/opt", "/usr/local/opt"):
    SEARCH += sorted(glob.glob(opt + "/*/lib"))


def is_macho(path):
    try:
        with open(path, "rb") as f:
            magic = f.read(4)
    except OSError:
        return False
    return magic in (b"\xcf\xfa\xed\xfe", b"\xce\xfa\xed\xfe", b"\xca\xfe\xba\xbe", b"\xbe\xba\xfe\xca")


def machos():
    out = []
    for root, dirs, files in os.walk(contents):
        for n in files:
            p = os.path.join(root, n)
            if not os.path.islink(p) and is_macho(p):
                out.append(p)
    return out


def deps(path):
    r = subprocess.run(["otool", "-L", path], capture_output=True, text=True).stdout.splitlines()[1:]
    ds = [l.strip().split(" (compatibility")[0] for l in r if l.strip()]
    # a dylib lists its own install name first
    r2 = subprocess.run(["otool", "-D", path], capture_output=True, text=True).stdout.splitlines()[1:]
    own = r2[0].strip() if r2 else None
    return [d for d in ds if d != own]


def rpaths(path):
    out, lines = [], subprocess.run(["otool", "-l", path], capture_output=True, text=True).stdout.splitlines()
    for i, l in enumerate(lines):
        if "cmd LC_RPATH" in l:
            for k in range(i + 1, min(i + 4, len(lines))):
                if lines[k].strip().startswith("path "):
                    out.append(lines[k].strip().split(" ")[1])
    return out


MAIN = [os.path.join(exe_dir, n) for n in os.listdir(exe_dir)] if os.path.isdir(exe_dir) else []
MAIN_RPATHS = [rp for m in MAIN if is_macho(m) for rp in rpaths(m)]


def expand(p, loader):
    return p.replace("@executable_path", exe_dir).replace("@loader_path", os.path.dirname(loader))


def resolves(dep, loader):
    if dep.startswith(("/usr/lib/", "/System/")):
        return True  # system (dyld shared cache)
    if dep.startswith("@rpath/"):
        rest = dep[len("@rpath/"):]
        for rp in rpaths(loader) + MAIN_RPATHS:
            if os.path.exists(os.path.join(expand(rp, loader), rest)):
                cand = os.path.realpath(os.path.join(expand(rp, loader), rest))
                return cand.startswith(os.path.realpath(contents))
        return False
    if dep.startswith(("@executable_path", "@loader_path")):
        return os.path.exists(expand(dep, loader))
    return False  # an absolute path outside the system: not shipped


def find_source(dep):
    name = os.path.basename(dep)
    if dep.startswith("/") and os.path.exists(dep):
        return dep
    for d in SEARCH:
        c = os.path.join(d, name)
        if os.path.exists(c):
            return c
    return None


def run(cmd):
    r = subprocess.run(cmd, capture_output=True, text=True)
    if r.returncode != 0 and "will invalidate the code signature" not in r.stderr:
        print("  !", " ".join(cmd), r.stderr.strip())


missing_total = []
for rnd in range(12):
    changed = False
    bad = []
    for m in machos():
        for d in deps(m):
            if ".framework/" in d and not d.startswith(("/usr/", "/System/", "@")):
                pass  # a Homebrew Qt framework path: macdeployqt should have done it; reported below
            if not resolves(d, m):
                bad.append((m, d))
    if not bad:
        break
    if check_only:
        missing_total = bad
        break
    for m, d in bad:
        name = os.path.basename(d)
        if ".framework/" in d:
            missing_total.append((m, d))
            continue
        dst = os.path.join(fw, name)
        if not os.path.exists(dst):
            src = find_source(d)
            if not src:
                missing_total.append((m, d))
                continue
            shutil.copy2(os.path.realpath(src), dst)
            os.chmod(dst, 0o755)
            run(["install_name_tool", "-id", "@executable_path/../Frameworks/" + name, dst])
            print(f"copied {src} -> Frameworks/{name}")
        os.chmod(m, os.stat(m).st_mode | 0o200)
        run(["install_name_tool", "-change", d, "@executable_path/../Frameworks/" + name, m])
        print(f"fixed {os.path.relpath(m, app)}: {d} -> @executable_path/../Frameworks/{name}")
        changed = True
    if not changed:
        break

# final verdict
left = [(m, d) for m in machos() for d in deps(m) if not resolves(d, m)]
for m, d in left:
    print(f"UNRESOLVED {os.path.relpath(m, app)} -> {d}")
print(f"{app}: {len(machos())} Mach-O files, {len(left)} unresolved dependencies")
sys.exit(1 if left else 0)
