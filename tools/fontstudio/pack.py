#!/usr/bin/env python3
"""ساخت بستهٔ رمزشدهٔ استودیو: AES-256-GCM + امضای ECDSA + SHA-256 (هم‌قالب TvRadioPackage.java)."""
import base64, hashlib, hmac, io, json, os, sys, time, zipfile
from cryptography.hazmat.primitives import hashes, serialization
from cryptography.hazmat.primitives.asymmetric import ec
from cryptography.hazmat.primitives.ciphers.aead import AESGCM

APP_ID = "irani.script.keyboards"
ZIP_NAME, META_NAME = "font-studio-secure.zip", "fontstudio.meta.json"
env = os.environ
mod = json.load(open("createfonts/module.json", encoding="utf-8"))
code = mod["versionCodeOffset"] + int(env.get("GITHUB_RUN_NUMBER", "1"))
name = env.get("VERSION_NAME") or mod["versionName"]
notes = env.get("NOTES") or mod["notes"]
notes_en = env.get("NOTES_EN") or mod["notesEn"]

files = {}
for root, _, names in os.walk("createfonts/web"):
    for n in names:
        p = os.path.join(root, n)
        files[os.path.relpath(p, "createfonts").replace(os.sep, "/")] = open(p, "rb").read()
if mod["entry"] not in files:
    sys.exit("entry page is missing")
manifest = {"id": "font-studio", "applicationId": APP_ID, "versionCode": code, "versionName": name,
            "minAppVersionCode": mod["minAppVersionCode"], "hostApi": mod["hostApi"], "entry": mod["entry"],
            "files": {p: hashlib.sha256(d).hexdigest() for p, d in sorted(files.items())}}
inner = io.BytesIO()
with zipfile.ZipFile(inner, "w", zipfile.ZIP_DEFLATED) as z:
    z.writestr("manifest.json", json.dumps(manifest, indent=1))
    for p, d in sorted(files.items()):
        z.writestr(p, d)

master = base64.b64decode(env["TVRADIO_ZIP_KEY"].strip())
if len(master) != 32:
    sys.exit("TVRADIO_ZIP_KEY must be 32 bytes (base64)")
module_key = hmac.new(master, b"font-studio", hashlib.sha256).digest()  # جدا از کلید ماژول تلویزیون
private = serialization.load_der_private_key(base64.b64decode(env["TVRADIO_SIGN_PRIVATE"].strip()), None)
salt, iv = os.urandom(16), os.urandom(12)
enc = AESGCM(hmac.new(module_key, salt, hashlib.sha256).digest()).encrypt(iv, inner.getvalue(), APP_ID.encode())
head = json.dumps({"format": 1, "kind": "font-studio", "packageName": APP_ID, "versionCode": code,
                   "payloadSha256": hashlib.sha256(enc).hexdigest(), "salt": salt.hex(), "iv": iv.hex()}).encode()
with zipfile.ZipFile(ZIP_NAME, "w", zipfile.ZIP_STORED) as z:
    z.writestr("module.json", head)
    z.writestr("module.sig", private.sign(head, ec.ECDSA(hashes.SHA256())))
    z.writestr("payload.enc", enc)

history = []
try:
    history = json.load(open("previous.json", encoding="utf-8")).get("history", [])
except (OSError, ValueError):
    pass
today = time.strftime("%Y-%m-%d")
history = ([{"versionName": name, "date": today, "notes": notes}] + history)[:15]
blob = open(ZIP_NAME, "rb").read()
json.dump({"version": code, "versionName": name, "sha256": hashlib.sha256(blob).hexdigest(), "size": len(blob),
           "zip": ZIP_NAME, "minAppVersionCode": mod["minAppVersionCode"], "releasedAt": today,
           "notes": notes, "notesEn": notes_en, "history": history},
          open(META_NAME, "w", encoding="utf-8"), ensure_ascii=False, indent=2)
print(ZIP_NAME, name, code, len(blob))
