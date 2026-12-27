#!/usr/bin/env python3
"""ابزار ساخت و آزمایش ماژول دانلودی «تلویزیون و رادیو». دستورها: keygen, collect, pack, symbols, compat, embedded"""
import argparse, base64, gzip, hashlib, hmac, io, json, os, shutil, struct, sys, time, zipfile

PACKAGE = "irani.script.keyboards"
APP = "Lcom/example/persianfontkeyboard/"


def keygen(a):
    from cryptography.hazmat.primitives import serialization as s
    from cryptography.hazmat.primitives.asymmetric import ec
    key = ec.generate_private_key(ec.SECP256R1())
    values = {
        "TVRADIO_ZIP_KEY": os.urandom(32),
        "TVRADIO_SIGN_PRIVATE": key.private_bytes(s.Encoding.DER, s.PrivateFormat.PKCS8, s.NoEncryption()),
        "TVRADIO_SIGN_PUBLIC": key.public_key().public_bytes(s.Encoding.DER, s.PublicFormat.SubjectPublicKeyInfo),
    }
    os.makedirs(a.out, exist_ok=True)
    for name, raw in values.items():
        with open(os.path.join(a.out, name + ".txt"), "w") as f:
            f.write(base64.b64encode(raw).decode())
    print("Three files written to", a.out, "- add each as a GitHub Secret with the same name, keep a private backup.")


# ───────── برداشتن کلاس‌های ماژول از خروجی کامپایل ─────────
def class_info(data):
    """(نام کلاس, نام فایل سورس) از یک فایل .class"""
    count = struct.unpack_from(">H", data, 8)[0]
    pool, pos, i = {}, 10, 1
    while i < count:
        tag = data[pos]
        pos += 1
        if tag == 1:
            n = struct.unpack_from(">H", data, pos)[0]
            pool[i] = data[pos + 2:pos + 2 + n].decode("utf-8", "replace")
            pos += 2 + n
        elif tag == 7:
            pool[i] = ("class", struct.unpack_from(">H", data, pos)[0])
            pos += 2
        elif tag in (8, 16, 19, 20):
            pos += 2
        elif tag == 15:
            pos += 3
        elif tag in (5, 6):
            pos += 8
            i += 1
        else:
            pos += 4
        i += 1
    this = struct.unpack_from(">H", data, pos + 2)[0]
    name = pool[pool[this][1]]
    pos += 6
    pos += 2 + 2 * struct.unpack_from(">H", data, pos)[0]

    def skip_attrs(p):
        for _ in range(struct.unpack_from(">H", data, p)[0]):
            p += 6 + struct.unpack_from(">I", data, p + 4)[0]
        return p + 2

    for _ in range(2):  # fields, methods
        n = struct.unpack_from(">H", data, pos)[0]
        pos += 2
        for _ in range(n):
            pos = skip_attrs(pos + 6)
    source = None
    for _ in range(struct.unpack_from(">H", data, pos)[0]):
        key = pool[struct.unpack_from(">H", data, pos + 2)[0]]
        length = struct.unpack_from(">I", data, pos + 4)[0]
        if key == "SourceFile":
            source = pool[struct.unpack_from(">H", data, pos + 8)[0]]
        pos += 6 + length
    return name, source


def collect(a):
    sources = {f for _, _, fs in os.walk(a.sources) for f in fs if f.endswith(".kt")}
    found, every = {}, {}
    for root, _, files in os.walk(a.build):
        for f in files:
            if not f.endswith(".class"):
                continue
            path = os.path.join(root, f)
            with open(path, "rb") as fh:
                name, source = class_info(fh.read())
            if name.startswith("com/example/persianfontkeyboard/"):
                every[name] = path
                if source in sources:
                    found[name] = path
    # کلاس‌هایی که از تابع‌های inline کتابخانه (sortedBy، groupingBy، …) ساخته می‌شوند نام فایل سورس
    # کتابخانه را دارند؛ با نام کلاس بیرونی‌شان شناخته می‌شوند
    outers = {n.split("$")[0] for n in found}
    found.update({n: p for n, p in every.items() if "$" in n and n.split("$")[0] in outers})
    shutil.rmtree(a.out, ignore_errors=True)
    for name, path in found.items():
        target = os.path.join(a.out, name + ".class")
        os.makedirs(os.path.dirname(target), exist_ok=True)
        shutil.copy(path, target)
    if "com/example/persianfontkeyboard/TvrEntry" not in found:
        sys.exit("TvrEntry not found: compile with -PtvRadioModule=true first")
    print(len(found), "module classes collected")


# ───────── ساخت بسته ─────────
def pack(a):
    from cryptography.hazmat.primitives import hashes, serialization
    from cryptography.hazmat.primitives.asymmetric import ec
    from cryptography.hazmat.primitives.ciphers.aead import AESGCM
    master = base64.b64decode(os.environ["TVRADIO_ZIP_KEY"].strip())
    private = serialization.load_der_private_key(base64.b64decode(os.environ["TVRADIO_SIGN_PRIVATE"].strip()), None)
    if len(master) != 32:
        sys.exit("TVRADIO_ZIP_KEY must be 32 bytes (base64)")
    inner = io.BytesIO()
    with zipfile.ZipFile(inner, "w", zipfile.ZIP_DEFLATED) as z:
        for root, _, files in os.walk(a.input):
            for f in sorted(files):
                full = os.path.join(root, f)
                z.write(full, os.path.relpath(full, a.input).replace(os.sep, "/"))
        if not any(n.endswith(".dex") for n in z.namelist()):
            sys.exit("no dex file in input")
    salt, iv = os.urandom(16), os.urandom(12)
    key = hmac.new(master, salt, hashlib.sha256).digest()
    enc = AESGCM(key).encrypt(iv, inner.getvalue(), PACKAGE.encode())
    meta = {
        "format": 1, "packageName": PACKAGE, "versionCode": a.version_code, "versionName": a.version_name,
        "hostApi": a.host_api, "minAppBuild": a.min_app_build, "changelog": a.changelog,
        "payloadSha256": hashlib.sha256(enc).hexdigest(), "salt": salt.hex(), "iv": iv.hex(),
        "builtAt": int(time.time()),
    }
    raw = json.dumps(meta, ensure_ascii=False).encode()
    signature = private.sign(raw, ec.ECDSA(hashes.SHA256()))
    with zipfile.ZipFile(a.out, "w", zipfile.ZIP_STORED) as z:
        z.writestr("module.json", raw)
        z.writestr("module.sig", signature)
        z.writestr("payload.enc", enc)
    with open(a.out, "rb") as f:
        whole = f.read()
    public = {k: meta[k] for k in ("versionCode", "versionName", "hostApi", "minAppBuild", "changelog", "builtAt")}
    public.update(size=len(whole), sha256=hashlib.sha256(whole).hexdigest())
    with open(a.json, "w", encoding="utf-8") as f:
        json.dump(public, f, ensure_ascii=False, indent=2)
    print(a.out, len(whole), "bytes")


# ───────── خواندن جدول‌های DEX و بررسی سازگاری ─────────
def uleb(d, p):
    r = s = 0
    while True:
        b = d[p]
        p += 1
        r |= (b & 0x7F) << s
        if b < 0x80:
            return r, p
        s += 7


def read_dex(d):
    u4 = lambda o: struct.unpack_from("<I", d, o)[0]
    u2 = lambda o: struct.unpack_from("<H", d, o)[0]
    strings = []
    for i in range(u4(0x38)):
        off = u4(u4(0x3C) + 4 * i)
        _, p = uleb(d, off)
        strings.append(d[p:d.index(b"\0", p)].decode("utf-8", "replace"))
    types = [strings[u4(u4(0x44) + 4 * i)] for i in range(u4(0x40))]

    def type_list(off):
        return [types[u2(off + 4 + 2 * i)] for i in range(u4(off))] if off else []

    protos = []
    for i in range(u4(0x48)):
        o = u4(0x4C) + 12 * i
        protos.append("(" + "".join(type_list(u4(o + 8))) + ")" + types[u4(o + 4)])
    fields = []
    for i in range(u4(0x50)):
        o = u4(0x54) + 8 * i
        fields.append((types[u2(o)], strings[u4(o + 4)] + ":" + types[u2(o + 2)]))
    methods = []
    for i in range(u4(0x58)):
        o = u4(0x5C) + 8 * i
        methods.append((types[u2(o)], strings[u4(o + 4)] + protos[u2(o + 2)]))
    classes = {}
    for i in range(u4(0x60)):
        o = u4(0x64) + 32 * i
        parent = u4(o + 8)
        members = []
        data = u4(o + 24)
        if data:
            p = data
            counts = []
            for _ in range(4):
                n, p = uleb(d, p)
                counts.append(n)
            for group, n in enumerate(counts):
                index = 0
                for _ in range(n):
                    diff, p = uleb(d, p)
                    index += diff
                    _, p = uleb(d, p)
                    if group >= 2:
                        _, p = uleb(d, p)
                    members.append((fields if group < 2 else methods)[index][1])
        classes[types[u4(o)]] = {
            "up": ([types[parent]] if parent != 0xFFFFFFFF else []) + type_list(u4(o + 12)),
            "members": set(members),
        }
    return {"strings": strings, "types": types, "refs": fields + methods, "classes": classes}


def dexes(path):
    """فایل‌های dex داخل apk یا یک پوشه."""
    if os.path.isdir(path):
        for f in sorted(os.listdir(path)):
            if f.endswith(".dex"):
                with open(os.path.join(path, f), "rb") as fh:
                    yield read_dex(fh.read())
    else:
        with zipfile.ZipFile(path) as z:
            for n in z.namelist():
                if n.endswith(".dex"):
                    yield read_dex(z.read(n))


def symbols(a):
    classes = {}
    for dex in dexes(a.apk):
        for name, c in dex["classes"].items():
            classes[name] = {"up": c["up"], "members": sorted(c["members"])}
    leaked = [n for n in classes if n.startswith(APP + "TvrEntry") or n.startswith(APP + "TvRadioActivity")]
    if leaked:
        sys.exit("module classes are inside the APK: " + ", ".join(leaked))
    if APP + "tvradio/TvRadioModule;" not in classes:
        sys.exit("this APK has no module loader; build a new APK first")
    with gzip.open(a.out, "wt", encoding="utf-8") as f:
        json.dump({"build": a.build, "classes": classes}, f)
    print(len(classes), "classes in base APK", a.build)


OBJECT = "Ljava/lang/Object;"
OBJECT_METHODS = ("<init>(", "equals(", "hashCode(", "toString(", "getClass(", "wait(", "notify", "clone(", "finalize(")
BUNDLED = (APP, "Landroidx/", "Lkotlin/", "Lkotlinx/", "Lcom/google/", "Lokhttp3/", "Lokio/")


def missing_refs(module_dexes, base_classes):
    known = {n: {"up": c["up"], "members": set(c["members"])} for n, c in base_classes.items()}
    for dex in module_dexes:
        known.update(dex["classes"])
    bundled = lambda t: t.startswith(BUNDLED) and not t.startswith("Landroidx/annotation/")

    def has(cls, member, seen):
        c = known.get(cls)
        if c is None:
            if cls == OBJECT:
                return member.startswith(OBJECT_METHODS)
            return not bundled(cls)  # کلاس خود اندروید: قابل بررسی نیست
        if member in c["members"]:
            return True
        seen.add(cls)
        return any(has(u, member, seen) for u in c["up"] if u not in seen)

    bad = set()
    for dex in module_dexes:
        for t in dex["types"]:
            t = t.lstrip("[")
            if bundled(t) and t not in known:
                bad.add("class " + t)
        for cls, member in dex["refs"]:
            if cls in known and not has(cls, member, set()):
                bad.add(cls + "->" + member)
    return sorted(bad)


def compat(a):
    with gzip.open(a.symbols, "rt", encoding="utf-8") as f:
        base = json.load(f)
    bad = missing_refs(list(dexes(a.module)), base["classes"])
    if bad:
        print("\n".join(bad[:80]))
        sys.exit(f"{len(bad)} references are missing in APK build {base['build']}")
    print("compatible with APK build", base["build"])


def base_build(a):
    with gzip.open(a.symbols, "rt", encoding="utf-8") as f:
        print(json.load(f)["build"])


def embedded(a):
    """آیا APK با همین کلیدها ساخته شده؟"""
    raw = base64.b64decode(os.environ["TVRADIO_ZIP_KEY"].strip())
    masked = base64.b64encode(bytes(b ^ ((0x5A + i * 31) & 0xFF) for i, b in enumerate(raw))).decode()
    strings = {s for dex in dexes(a.apk) for s in dex["strings"]}
    if masked not in strings or os.environ["TVRADIO_SIGN_PUBLIC"].strip() not in strings:
        sys.exit("the released APK was not built with these TVRADIO secrets; run the APK build workflow again")
    print("APK contains the matching keys")


if __name__ == "__main__":
    p = argparse.ArgumentParser()
    sub = p.add_subparsers(required=True)

    def cmd(name, fn, *args):
        s = sub.add_parser(name)
        s.set_defaults(fn=fn)
        for flag, kw in args:
            s.add_argument(flag, **kw)

    req = {"required": True}
    num = {"required": True, "type": int}
    cmd("keygen", keygen, ("--out", req))
    cmd("collect", collect, ("--build", req), ("--sources", req), ("--out", req))
    cmd("pack", pack, ("--input", req), ("--out", req), ("--json", req), ("--version-code", num), ("--version-name", req),
        ("--host-api", {"type": int, "default": 1}), ("--min-app-build", {"type": int, "default": 0}), ("--changelog", {"default": ""}))
    cmd("symbols", symbols, ("--apk", req), ("--build", num), ("--out", req))
    cmd("compat", compat, ("--module", req), ("--symbols", req))
    cmd("base-build", base_build, ("--symbols", req))
    cmd("embedded", embedded, ("--apk", req))
    a = p.parse_args()
    a.fn(a)
