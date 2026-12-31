import com.example.persianfontkeyboard.tvradio.TvRadioPackage;
import java.io.File;
import java.util.Base64;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;

/** با همان کد اپلیکیشن بسته را باز می‌کند. */
public class VerifyFontStudio {
    public static void main(String[] args) throws Exception {
        Mac mac = Mac.getInstance("HmacSHA256");
        mac.init(new SecretKeySpec(Base64.getDecoder().decode(System.getenv("TVRADIO_ZIP_KEY").trim()), "HmacSHA256"));
        TvRadioPackage.Opened o = TvRadioPackage.open(new File(args[0]), mac.doFinal("font-studio".getBytes("UTF-8")),
                Base64.getDecoder().decode(System.getenv("TVRADIO_SIGN_PUBLIC").trim()), "irani.script.keyboards");
        if (!"font-studio".equals(o.meta.get("kind"))) throw new IllegalStateException("wrong kind");
        System.out.println("OK " + o.payload.length + " bytes");
    }
}
