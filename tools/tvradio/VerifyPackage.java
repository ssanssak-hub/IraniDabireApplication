import com.example.persianfontkeyboard.tvradio.TvRadioPackage;

import java.io.File;
import java.nio.file.Files;
import java.util.Base64;

/** با همان کدی که داخل برنامه است بسته را باز می‌کند. خروج ۰ = باز شد. */
public class VerifyPackage {
    public static void main(String[] args) throws Exception {
        TvRadioPackage.Opened o = TvRadioPackage.open(new File(args[0]),
                Base64.getDecoder().decode(System.getenv("TVRADIO_ZIP_KEY").trim()),
                Base64.getDecoder().decode(System.getenv("TVRADIO_SIGN_PUBLIC").trim()),
                args.length > 2 ? args[2] : "irani.script.keyboards");
        File dir = new File(args[1]);
        TvRadioPackage.extract(o.payload, dir);
        if (!new File(dir, "classes.dex").isFile()) throw new IllegalStateException("classes.dex missing");
        Files.writeString(new File(dir, "version.txt").toPath(), o.meta.get("versionCode"));
        System.out.println("opened version " + o.meta.get("versionName") + " (" + o.meta.get("versionCode") + ")");
    }
}
