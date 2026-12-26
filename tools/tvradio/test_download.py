#!/usr/bin/env python3
"""آزمایش دانلود با توقف و ادامه (کد خود برنامه) روی یک سرور محلی دارای Range."""
import hashlib, http.server, os, subprocess, tempfile, threading

ROOT = os.path.dirname(os.path.dirname(os.path.dirname(os.path.abspath(__file__))))
DATA = os.urandom(600_000)


class Handler(http.server.BaseHTTPRequestHandler):
    def log_message(self, *a):
        pass

    def do_GET(self):
        start = 0
        ranged = self.headers.get("Range")
        if ranged and self.path != "/norange":
            start = int(ranged.split("=")[1].split("-")[0])
            self.send_response(206)
            self.send_header("Content-Range", f"bytes {start}-{len(DATA) - 1}/{len(DATA)}")
        else:
            self.send_response(200)
        self.send_header("Content-Length", str(len(DATA) - start))
        self.end_headers()
        self.wfile.write(DATA[start:])


HARNESS = """
import com.example.persianfontkeyboard.tvradio.ResumableDownload;
import java.io.File;
import java.util.concurrent.atomic.AtomicBoolean;
public class Harness {
    public static void main(String[] a) throws Exception {
        File part = new File(a[1]);
        AtomicBoolean stop = new AtomicBoolean(false);
        boolean first = ResumableDownload.run(a[0], part, 600000, a[2], stop, (d, t) -> { if (d > 100000) stop.set(true); });
        if (first || part.length() == 0 || part.length() >= 600000) throw new AssertionError("pause failed");
        if (!ResumableDownload.run(a[0], part, 600000, a[2], new AtomicBoolean(), (d, t) -> {})) throw new AssertionError("resume failed");
        part.delete();
        try {
            ResumableDownload.run(a[0], part, 600000, "00", new AtomicBoolean(), (d, t) -> {});
            throw new AssertionError("bad sha256 accepted");
        } catch (java.io.IOException expected) { }
        if (part.exists()) throw new AssertionError("damaged file kept");
    }
}
"""

with tempfile.TemporaryDirectory() as tmp:
    src = os.path.join(tmp, "Harness.java")
    open(src, "w").write(HARNESS)
    subprocess.run(["java", "-m", "jdk.compiler/com.sun.tools.javac.Main", "-nowarn", "-d", tmp,
                    ROOT + "/PersianFontKeyboard/app/src/main/java/com/example/persianfontkeyboard/tvradio/TvRadioPackage.java",
                    ROOT + "/PersianFontKeyboard/app/src/main/java/com/example/persianfontkeyboard/tvradio/ResumableDownload.java", src], check=True)
    server = http.server.ThreadingHTTPServer(("127.0.0.1", 0), Handler)
    server.handle_error = lambda *a: None
    threading.Thread(target=server.serve_forever, daemon=True).start()
    for path in ("/module", "/norange"):
        subprocess.run(["java", "-cp", tmp, "Harness", f"http://127.0.0.1:{server.server_port}{path}",
                        os.path.join(tmp, "part"), hashlib.sha256(DATA).hexdigest()], check=True, timeout=60)
        print("✅ pause / resume / sha256:", path)
    server.shutdown()
