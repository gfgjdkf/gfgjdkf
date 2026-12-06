package com.doubao.html2apk.core;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.security.PrivateKey;
import java.security.cert.X509Certificate;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

/**
 * 纯 Java 的极简 APK 构建器（不依赖 Gradle / aapt / d8，可在 Android 上直接运行）
 * 产出：一个 WebView 外壳 APP，网页资源内置在 assets 中，离线可用。
 *
 * 依赖：apksig（com.android.apksig）用于签名
 */
public class MiniApkBuilder {

    /** 固定外壳类名：与 manifest 的 package 无关，因此同一份 dex 可复用于任意包名 */
    public static final String SHELL_CLASS = "com.doubao.html2apk.shell.ShellActivity";

    // ---------- 框架属性资源 ID（取自 android-34 平台公开资源表） ----------
    private static final int ATTR_VERSION_CODE = 0x0101021b;
    private static final int ATTR_VERSION_NAME = 0x0101021c;
    private static final int ATTR_MIN_SDK = 0x0101020c;
    private static final int ATTR_TARGET_SDK = 0x01010270;
    private static final int ATTR_LABEL = 0x01010001;
    private static final int ATTR_THEME = 0x01010000;
    private static final int ATTR_HW_ACCEL = 0x010102d3;
    private static final int ATTR_CLEARTEXT = 0x010104ec;
    private static final int ATTR_NAME = 0x01010003;
    private static final int ATTR_EXPORTED = 0x01010010;
    /** style/Theme.NoTitleBar */
    private static final int THEME_NO_TITLE_BAR = 0x01030006;

    /** 属性名必须占据字符串池最前面的位置，资源映射表按同一索引对齐 */
    private static final String[] ATTR_NAMES = {
            "versionCode", "versionName", "minSdkVersion", "targetSdkVersion",
            "label", "theme", "hardwareAccelerated", "usesCleartextTraffic",
            "name", "exported", "package"
    };
    private static final int[] ATTR_IDS = {
            ATTR_VERSION_CODE, ATTR_VERSION_NAME, ATTR_MIN_SDK, ATTR_TARGET_SDK,
            ATTR_LABEL, ATTR_THEME, ATTR_HW_ACCEL, ATTR_CLEARTEXT,
            ATTR_NAME, ATTR_EXPORTED, 0 /* package 无资源 ID */
    };
    private static final int A_NAME = 8;
    private static final int A_EXPORTED = 9;
    private static final int A_PACKAGE = 10;
    private static final int A_VERSION_CODE = 0;
    private static final int A_VERSION_NAME = 1;
    private static final int A_MIN_SDK = 2;
    private static final int A_TARGET_SDK = 3;
    private static final int A_LABEL = 4;
    private static final int A_THEME = 5;
    private static final int A_HW_ACCEL = 6;
    private static final int A_CLEARTEXT = 7;

    // AXML 值类型
    private static final int TYPE_REFERENCE = 0x01;
    private static final int TYPE_STRING = 0x03;
    private static final int TYPE_INT_DEC = 0x10;
    private static final int TYPE_INT_BOOLEAN = 0x12;

    private static final int NS_ANDROID = 0;
    private static final int NO_NS = 0xFFFFFFFF;

    // ================================================================
    //  1. 二进制 AndroidManifest.xml 编码器
    // ================================================================
    public static byte[] buildManifest(String pkg, String label, int versionCode,
                                       String versionName, int minSdk, int targetSdk) throws IOException {
        Pool pool = new Pool();
        // 先把属性名占位压入池（顺序必须与 ATTR_IDS 一致）
        int[] attrIdx = new int[ATTR_NAMES.length];
        for (int i = 0; i < ATTR_NAMES.length; i++) attrIdx[i] = pool.add(ATTR_NAMES[i]);

        int androidNs = pool.add("http://schemas.android.com/apk/res/android");

        Body body = new Body();
        body.nsStart(pool.add("android"), androidNs);

        // <manifest>
        List<Attr> a = new ArrayList<>();
        a.add(str(attrIdx[A_PACKAGE], NO_NS, pool.add(pkg)));
        a.add(dec(attrIdx[A_VERSION_CODE], versionCode));
        a.add(str(attrIdx[A_VERSION_NAME], NO_NS, pool.add(versionName)));
        body.start(pool.add("manifest"), NO_NS, a, androidNs);

        // <uses-sdk>
        List<Attr> sdk = new ArrayList<>();
        sdk.add(dec(attrIdx[A_MIN_SDK], minSdk));
        sdk.add(dec(attrIdx[A_TARGET_SDK], targetSdk));
        body.start(pool.add("uses-sdk"), NO_NS, sdk, androidNs);
        body.end(pool.add("uses-sdk"), NO_NS);

        // <uses-permission android:name="android.permission.INTERNET" />
        List<Attr> perm = new ArrayList<>();
        perm.add(str(attrIdx[A_NAME], androidNs, pool.add("android.permission.INTERNET")));
        body.start(pool.add("uses-permission"), NO_NS, perm, androidNs);
        body.end(pool.add("uses-permission"), NO_NS);

        // <application ...>
        List<Attr> app = new ArrayList<>();
        app.add(str(attrIdx[A_LABEL], androidNs, pool.add(label)));
        app.add(ref(attrIdx[A_THEME], THEME_NO_TITLE_BAR));
        app.add(bool(attrIdx[A_HW_ACCEL], true));
        app.add(bool(attrIdx[A_CLEARTEXT], true));
        body.start(pool.add("application"), NO_NS, app, androidNs);

        // <activity android:name="<SHELL_CLASS>" android:exported="true">
        List<Attr> act = new ArrayList<>();
        act.add(str(attrIdx[A_NAME], androidNs, pool.add(SHELL_CLASS)));
        act.add(bool(attrIdx[A_EXPORTED], true));
        body.start(pool.add("activity"), NO_NS, act, androidNs);

        // <intent-filter>
        body.start(pool.add("intent-filter"), NO_NS, new ArrayList<Attr>(), androidNs);
        List<Attr> ac = new ArrayList<>();
        ac.add(str(attrIdx[A_NAME], androidNs, pool.add("android.intent.action.MAIN")));
        body.start(pool.add("action"), NO_NS, ac, androidNs);
        body.end(pool.add("action"), NO_NS);
        List<Attr> cat = new ArrayList<>();
        cat.add(str(attrIdx[A_NAME], androidNs, pool.add("android.intent.category.LAUNCHER")));
        body.start(pool.add("category"), NO_NS, cat, androidNs);
        body.end(pool.add("category"), NO_NS);
        body.end(pool.add("intent-filter"), NO_NS);

        body.end(pool.add("activity"), NO_NS);
        body.end(pool.add("application"), NO_NS);
        body.end(pool.add("manifest"), NO_NS);
        body.nsEnd(pool.add("android"), androidNs);

        return assemble(pool, ATTR_IDS, body.toByteArray());
    }

    private static Attr str(int nameIdx, int nsIdx, int valueIdx) {
        return new Attr(nameIdx, nsIdx, valueIdx, TYPE_STRING, valueIdx);
    }

    private static Attr dec(int nameIdx, int value) {
        return new Attr(nameIdx, NO_NS, 0xFFFFFFFF, TYPE_INT_DEC, value);
    }

    private static Attr bool(int nameIdx, boolean v) {
        return new Attr(nameIdx, NO_NS, 0xFFFFFFFF, TYPE_INT_BOOLEAN, v ? 1 : 0);
    }

    private static Attr ref(int nameIdx, int resId) {
        return new Attr(nameIdx, NO_NS, 0xFFFFFFFF, TYPE_REFERENCE, resId);
    }

    private static class Attr {
        int nameIdx, nsIdx, rawIdx, type, data;

        Attr(int n, int ns, int raw, int t, int d) {
            nameIdx = n; nsIdx = ns; rawIdx = raw; type = t; data = d;
        }
    }

    private static class Pool {
        final List<String> items = new ArrayList<>();

        int add(String s) {
            int i = items.indexOf(s);
            if (i >= 0) return i;
            items.add(s);
            return items.size() - 1;
        }
    }

    private static class Body {
        final ByteArrayOutputStream out = new ByteArrayOutputStream();
        int line = 0;

        void nsStart(int prefix, int uri) {
            le16(0x0100);
            le16(16);
            le32(24);
            le32(++line);
            le32(0xFFFFFFFF);
            le32(prefix);
            le32(uri);
        }

        void nsEnd(int prefix, int uri) {
            le16(0x0101);
            le16(16);
            le32(24);
            le32(++line);
            le32(0xFFFFFFFF);
            le32(prefix);
            le32(uri);
        }

        void start(int nameIdx, int nsIdx, List<Attr> attrs, int androidNs) {
            le16(0x0102);
            le16(16);
            le32(16 + 20 + 20 * attrs.size());
            le32(++line);
            le32(0xFFFFFFFF);
            le32(nsIdx);
            le32(nameIdx);
            le16(20);                 // attributeStart
            le16(20);                 // attributeSize
            le16(attrs.size());
            le16(0);                  // idIndex
            le16(0);                  // classIndex
            le16(0);                  // styleIndex
            for (Attr at : attrs) {
                le32(at.nsIdx);
                le32(at.nameIdx);
                le32(at.rawIdx);
                le16(8);              // typedValue size
                out.write(0);         // res0
                out.write(at.type);
                le32(at.data);
            }
        }

        void end(int nameIdx, int nsIdx) {
            le16(0x0103);
            le16(16);
            le32(24);
            le32(++line);
            le32(0xFFFFFFFF);
            le32(nsIdx);
            le32(nameIdx);
        }

        void le16(int v) {
            out.write(v & 0xFF);
            out.write((v >> 8) & 0xFF);
        }

        void le32(int v) {
            out.write(v & 0xFF);
            out.write((v >> 8) & 0xFF);
            out.write((v >> 16) & 0xFF);
            out.write((v >> 24) & 0xFF);
        }

        byte[] toByteArray() {
            return out.toByteArray();
        }
    }

    /** 组装 AXML：文件头 + 字符串池 + 资源映射 + 节点体 */
    private static byte[] assemble(Pool pool, int[] resIds, byte[] body) throws IOException {
        ByteArrayOutputStream sp = new ByteArrayOutputStream();
        int n = pool.items.size();
        List<Integer> offsets = new ArrayList<>();
        ByteArrayOutputStream data = new ByteArrayOutputStream();
        for (String s : pool.items) {
            offsets.add(data.size());
            int len = s.length();
            // UTF-16 池：u16 长度（超过 0x7FFF 时用双 u16）
            if (len > 0x7FFF) {
                data.write((0x8000 | (len >> 16)) & 0xFF);
                data.write((0x8000 | (len >> 16)) >> 8 & 0xFF);
                data.write(len & 0xFF);
                data.write((len >> 8) & 0xFF);
            } else {
                data.write(len & 0xFF);
                data.write((len >> 8) & 0xFF);
            }
            for (int i = 0; i < len; i++) {
                char c = s.charAt(i);
                data.write(c & 0xFF);
                data.write((c >> 8) & 0xFF);
            }
            data.write(0);
            data.write(0);
            while (data.size() % 4 != 0) data.write(0); // 4 字节对齐
        }

        int stringsStart = 0x1C + 4 * n;
        int spSize = stringsStart + data.size();

        writeLe16(sp, 0x0001);          // RES_STRING_POOL_TYPE
        writeLe16(sp, 0x001C);          // headerSize
        writeLe32(sp, spSize);
        writeLe32(sp, n);               // stringCount
        writeLe32(sp, 0);               // styleCount
        writeLe32(sp, 0);               // flags（UTF-16）
        writeLe32(sp, stringsStart);
        writeLe32(sp, 0);               // stylesStart
        for (int off : offsets) writeLe32(sp, off);
        sp.write(data.toByteArray());

        ByteArrayOutputStream rm = new ByteArrayOutputStream();
        writeLe16(rm, 0x0180);          // RES_XML_RESOURCE_MAP_TYPE
        writeLe16(rm, 0x0008);
        writeLe32(rm, 8 + 4 * resIds.length);
        for (int id : resIds) writeLe32(rm, id);

        int total = 8 + spSize + (8 + 4 * resIds.length) + body.length;
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        writeLe16(out, 0x0003);         // RES_XML_TYPE
        writeLe16(out, 0x0008);
        writeLe32(out, total);
        out.write(sp.toByteArray());
        out.write(rm.toByteArray());
        out.write(body);
        return out.toByteArray();
    }

    private static void writeLe16(ByteArrayOutputStream o, int v) {
        o.write(v & 0xFF);
        o.write((v >> 8) & 0xFF);
    }

    private static void writeLe32(ByteArrayOutputStream o, int v) {
        o.write(v & 0xFF);
        o.write((v >> 8) & 0xFF);
        o.write((v >> 16) & 0xFF);
        o.write((v >> 24) & 0xFF);
    }

    // ================================================================
    //  2. 组装未签名 APK
    // ================================================================
    public static byte[] buildUnsignedApk(byte[] manifest, byte[] dex, byte[] html) throws IOException {
        ByteArrayOutputStream bos = new ByteArrayOutputStream();
        ZipOutputStream zos = new ZipOutputStream(bos);
        zos.setLevel(9);
        put(zos, "AndroidManifest.xml", manifest);
        put(zos, "classes.dex", dex);
        put(zos, "assets/index.html", html);
        zos.finish();
        zos.close();
        return bos.toByteArray();
    }

    private static void put(ZipOutputStream zos, String name, byte[] data) throws IOException {
        ZipEntry e = new ZipEntry(name);
        e.setTime(315532800000L); // 1980-01-01，保证可复现
        zos.putNextEntry(e);
        zos.write(data);
        zos.closeEntry();
    }

    // ================================================================
    //  3. 签名（apksig）
    // ================================================================
    public static void sign(File inApk, File outApk, PrivateKey key, List<X509Certificate> chain)
            throws Exception {
        com.android.apksig.ApkSigner.SignerConfig sc =
                new com.android.apksig.ApkSigner.SignerConfig.Builder("CERT", key, chain).build();
        new com.android.apksig.ApkSigner.Builder(Collections.singletonList(sc))
                .setInputApk(inApk)
                .setOutputApk(outApk)
                .setV1SigningEnabled(true)
                .setV2SigningEnabled(true)
                .build()
                .sign();
    }

    // ================================================================
    //  4. 一键：网页 -> 已签名 APK
    // ================================================================
    public static File convert(File workDir, byte[] html, String appName, String pkg,
                               byte[] dex, PrivateKey key, List<X509Certificate> chain) throws Exception {
        byte[] manifest = buildManifest(pkg, appName, 1, "1.0", 21, 33);
        byte[] apk = buildUnsignedApk(manifest, dex, html);
        File in = new File(workDir, "unsigned.apk");
        File out = new File(workDir, "signed.apk");
        try (OutputStream os = new FileOutputStream(in)) {
            os.write(apk);
        }
        sign(in, out, key, chain);
        in.delete();
        return out;
    }
}
