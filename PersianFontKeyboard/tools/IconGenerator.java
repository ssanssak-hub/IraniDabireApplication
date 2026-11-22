import java.io.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.*;

/**
 * از پوشهٔ app/app_icons (عکس‌ها + icons.json اختیاری) سه چیز می‌سازد (در بیلد خودکار اجرا می‌شود):
 *   <out>/res/mipmap-nodpi/appicon_<نام>.png   ← خود عکس‌ها (به‌عنوان آیکون لانچر)
 *   <out>/manifest/AndroidManifest.xml          ← برای هر آیکون یک activity-alias (مثل تلگرام)
 *   <out>/assets/app_icons.json                 ← فهرست و اطلاعات آیکون‌ها برای صفحهٔ انتخاب
 * استفاده:  java tools/IconGenerator.java <پوشهٔ app_icons> <پوشهٔ خروجی>
 */
public class IconGenerator {

    static final Set<String> EXT = Set.of("png", "webp", "jpg", "jpeg");

    public static void main(String[] a) throws Exception {
        Path src = Paths.get(a[0]), out = Paths.get(a[1]);
        deleteTree(out);
        Path resDir = out.resolve("res/mipmap-nodpi"), manDir = out.resolve("manifest"), asDir = out.resolve("assets");
        Files.createDirectories(resDir); Files.createDirectories(manDir); Files.createDirectories(asDir);

        List<String> files = new ArrayList<>();
        if (Files.isDirectory(src)) {
            try (var s = Files.walk(src)) {
                s.filter(Files::isRegularFile).forEach(p -> {
                    String rel = src.relativize(p).toString().replace('\\', '/');
                    if (!rel.startsWith(".") && EXT.contains(ext(rel))) files.add(rel);
                });
            }
        }
        Collections.sort(files);

        boolean autoScan = true;
        List<Map<String, Object>> declared = new ArrayList<>();
        Path idx = src.resolve("icons.json");
        if (Files.exists(idx)) {
            try {
                Object root = new Json(new String(Files.readAllBytes(idx), StandardCharsets.UTF_8)).parse();
                if (root instanceof Map) {
                    Map<?, ?> m = (Map<?, ?>) root;
                    if (m.get("auto_scan") instanceof Boolean) autoScan = (Boolean) m.get("auto_scan");
                    if (m.get("icons") instanceof List) {
                        for (Object o : (List<?>) m.get("icons")) {
                            if (o instanceof Map) {
                                @SuppressWarnings("unchecked") Map<String, Object> mo = (Map<String, Object>) o;
                                declared.add(mo);
                            }
                        }
                    }
                }
            } catch (Exception e) {
                System.err.println("[icons] icons.json is invalid, using auto-scan only: " + e.getMessage());
            }
        }

        class E { String file, id, res; Map<String, Object> m; int order; }
        List<E> list = new ArrayList<>();
        Set<String> usedFiles = new HashSet<>(), usedRes = new HashSet<>(), usedIds = new HashSet<>();
        int i = 0;
        for (Map<String, Object> m : declared) {
            i++;
            String f = str(m, "file").replace('\\', '/');
            if (f.isEmpty() || !files.contains(f)) continue;
            usedFiles.add(f);
            if (Boolean.TRUE.equals(m.get("hidden"))) continue;
            E e = new E(); e.file = f; e.m = m;
            e.id = unique(str(m, "id").isEmpty() ? base(f) : str(m, "id"), usedIds);
            e.order = m.get("order") instanceof Number ? ((Number) m.get("order")).intValue() : 1000 + i;
            list.add(e);
        }
        if (autoScan) {
            int n = 0;
            for (String f : files) {
                if (usedFiles.contains(f)) continue;
                E e = new E(); e.file = f; e.m = new HashMap<>();
                e.id = unique(base(f), usedIds);
                String nice = base(f).replace('_', ' ').replace('-', ' ').trim();
                e.m.put("title", nice); e.m.put("title_en", nice);
                e.order = 100000 + n++;
                list.add(e);
            }
        }
        list.sort(Comparator.<E>comparingInt(e -> e.order).thenComparing(e -> e.file.toLowerCase(Locale.ROOT)));

        StringBuilder man = new StringBuilder();
        man.append("<?xml version=\"1.0\" encoding=\"utf-8\"?>\n<!-- خودکار ساخته می‌شود (tools/IconGenerator.java)؛ دستی ویرایش نکنید -->\n")
           .append("<manifest xmlns:android=\"http://schemas.android.com/apk/res/android\">\n    <application>\n");
        StringBuilder js = new StringBuilder("{\n  \"icons\": [");
        boolean first = true;
        for (E e : list) {
            String res = "appicon_" + sanitize(base(e.file));
            String r = res; int k = 2;
            while (!usedRes.add(r)) r = res + "_" + k++;
            e.res = r;
            String ex = ext(e.file); if (ex.equals("jpeg")) ex = "jpg";
            Files.copy(src.resolve(e.file), resDir.resolve(r + "." + ex), StandardCopyOption.REPLACE_EXISTING);
            String alias = "AppIconAlias_" + r.substring("appicon_".length());
            man.append("        <activity-alias\n            android:name=\".").append(alias).append("\"\n")
               .append("            android:targetActivity=\".MainActivity\"\n")
               .append("            android:enabled=\"false\"\n            android:exported=\"true\"\n")
               .append("            android:icon=\"@mipmap/").append(r).append("\"\n")
               .append("            android:roundIcon=\"@mipmap/").append(r).append("\"\n")
               .append("            android:label=\"@string/app_name\">\n")
               .append("            <intent-filter>\n                <action android:name=\"android.intent.action.MAIN\" />\n")
               .append("                <category android:name=\"android.intent.category.LAUNCHER\" />\n            </intent-filter>\n")
               .append("        </activity-alias>\n");
            js.append(first ? "\n" : ",\n").append("    {")
              .append("\"id\":").append(q(e.id)).append(",\"res\":").append(q(r)).append(",\"alias\":").append(q(alias))
              .append(",\"title\":").append(q(pick(e.m, "title", "title_fa")))
              .append(",\"title_en\":").append(q(str(e.m, "title_en")))
              .append(",\"category\":").append(q(pick(e.m, "category", "category_fa")))
              .append(",\"category_en\":").append(q(str(e.m, "category_en")))
              .append(",\"description\":").append(q(pick(e.m, "description", "description_fa")))
              .append(",\"description_en\":").append(q(str(e.m, "description_en")))
              .append(",\"author\":").append(q(str(e.m, "author")))
              .append(",\"order\":").append(e.order).append("}");
            first = false;
        }
        man.append("    </application>\n</manifest>\n");
        js.append("\n  ]\n}\n");
        Files.write(manDir.resolve("AndroidManifest.xml"), man.toString().getBytes(StandardCharsets.UTF_8));
        Files.write(asDir.resolve("app_icons.json"), js.toString().getBytes(StandardCharsets.UTF_8));
        System.out.println("[icons] generated " + list.size() + " launcher icon(s)");
    }

    static String pick(Map<String, Object> m, String a, String b) { String s = str(m, a); return s.isEmpty() ? str(m, b) : s; }
    static String str(Map<String, Object> m, String k) { Object o = m.get(k); return o instanceof String ? ((String) o).trim() : ""; }
    static String ext(String f) { int d = f.lastIndexOf('.'); return d < 0 ? "" : f.substring(d + 1).toLowerCase(Locale.ROOT); }
    static String base(String f) { String n = f.substring(f.lastIndexOf('/') + 1); int d = n.lastIndexOf('.'); return d < 0 ? n : n.substring(0, d); }
    static String sanitize(String s) {
        String r = s.toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9_]", "_").replaceAll("_+", "_").replaceAll("^_|_$", "");
        return r.isEmpty() ? "icon" : r;
    }
    static String unique(String w, Set<String> used) { String id = w; int i = 2; while (!used.add(id)) id = w + "_" + i++; return id; }

    static String q(String s) {
        StringBuilder b = new StringBuilder("\"");
        for (char c : s.toCharArray()) {
            switch (c) {
                case '"': b.append("\\\""); break;
                case '\\': b.append("\\\\"); break;
                case '\n': b.append("\\n"); break;
                case '\r': b.append("\\r"); break;
                case '\t': b.append("\\t"); break;
                default: if (c < 0x20) b.append(String.format("\\u%04x", (int) c)); else b.append(c);
            }
        }
        return b.append('"').toString();
    }

    static void deleteTree(Path p) throws IOException {
        if (!Files.exists(p)) return;
        try (var s = Files.walk(p)) { s.sorted(Comparator.reverseOrder()).forEach(x -> { try { Files.delete(x); } catch (IOException ignored) {} }); }
    }

    // ---- JSON کوچک (فقط برای icons.json؛ بدون وابستگی)
    static class Json {
        final String s; int i = 0;
        Json(String s) { this.s = s; }
        Object parse() { Object v = value(); ws(); if (i != s.length()) throw new RuntimeException("extra data at " + i); return v; }
        void ws() { while (i < s.length() && Character.isWhitespace(s.charAt(i))) i++; }
        Object value() {
            ws();
            if (i >= s.length()) throw new RuntimeException("unexpected end");
            char c = s.charAt(i);
            if (c == '{') {
                i++; Map<String, Object> m = new LinkedHashMap<>(); ws();
                if (s.charAt(i) == '}') { i++; return m; }
                while (true) {
                    ws(); String k = string(); ws(); expect(':'); m.put(k, value()); ws();
                    if (s.charAt(i) == ',') { i++; continue; }
                    expect('}'); return m;
                }
            }
            if (c == '[') {
                i++; List<Object> l = new ArrayList<>(); ws();
                if (s.charAt(i) == ']') { i++; return l; }
                while (true) {
                    l.add(value()); ws();
                    if (s.charAt(i) == ',') { i++; continue; }
                    expect(']'); return l;
                }
            }
            if (c == '"') return string();
            if (s.startsWith("true", i)) { i += 4; return Boolean.TRUE; }
            if (s.startsWith("false", i)) { i += 5; return Boolean.FALSE; }
            if (s.startsWith("null", i)) { i += 4; return null; }
            int st = i;
            while (i < s.length() && "+-0123456789.eE".indexOf(s.charAt(i)) >= 0) i++;
            if (st == i) throw new RuntimeException("bad token at " + i);
            return Double.parseDouble(s.substring(st, i));
        }
        void expect(char c) { if (s.charAt(i) != c) throw new RuntimeException("expected " + c + " at " + i); i++; }
        String string() {
            expect('"'); StringBuilder b = new StringBuilder();
            while (true) {
                char c = s.charAt(i++);
                if (c == '"') return b.toString();
                if (c == '\\') {
                    char e = s.charAt(i++);
                    switch (e) {
                        case 'n': b.append('\n'); break; case 't': b.append('\t'); break; case 'r': b.append('\r'); break;
                        case 'b': b.append('\b'); break; case 'f': b.append('\f'); break;
                        case 'u': b.append((char) Integer.parseInt(s.substring(i, i + 4), 16)); i += 4; break;
                        default: b.append(e);
                    }
                } else b.append(c);
            }
        }
    }
}
