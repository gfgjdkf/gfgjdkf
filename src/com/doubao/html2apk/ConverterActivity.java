package com.doubao.html2apk;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.ContentValues;
import android.content.Intent;
import android.content.SharedPreferences;
import android.graphics.Color;
import android.graphics.Typeface;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Environment;
import android.provider.MediaStore;
import android.text.InputType;
import android.view.View;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import com.doubao.html2apk.core.MiniApkBuilder;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.security.KeyFactory;
import java.security.PrivateKey;
import java.security.cert.CertificateFactory;
import java.security.cert.X509Certificate;
import java.security.spec.PKCS8EncodedKeySpec;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * HTML → APK 手机端转换器（中英双语）
 * 全部在本机完成：读取网页 → 编码二进制清单 → 组装 ZIP → apksig 签名 → 一键安装
 */
public class ConverterActivity extends Activity {

    private static final int REQ_PICK = 1001;
    private static final String PREF = "h2a";
    private static final String KEY_LANG = "lang"; // zh / en / auto

    private TextView tvFile;
    private EditText etName;
    private EditText etPkg;
    private TextView tvLog;
    private Button btnGen;

    private byte[] htmlBytes;
    private boolean en;
    private String langPref;

    private final ExecutorService pool = Executors.newSingleThreadExecutor();

    // ---------------- 文案 ----------------
    private String t(String zh, String enStr) {
        return en ? enStr : zh;
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        SharedPreferences sp = getSharedPreferences(PREF, MODE_PRIVATE);
        langPref = sp.getString(KEY_LANG, "auto");
        en = resolveEnglish(langPref);
        setContentView(buildUi());
    }

    private boolean resolveEnglish(String pref) {
        if ("en".equals(pref)) return true;
        if ("zh".equals(pref)) return false;
        return "en".equals(Locale.getDefault().getLanguage());
    }

    private void switchLanguage() {
        langPref = en ? "zh" : "en";
        getSharedPreferences(PREF, MODE_PRIVATE).edit().putString(KEY_LANG, langPref).apply();
        en = !en;
        String keptName = etName == null ? "" : etName.getText().toString();
        String keptPkg = etPkg == null ? "" : etPkg.getText().toString();
        setContentView(buildUi());
        if (keptName.length() > 0) etName.setText(keptName);
        if (keptPkg.length() > 0) etPkg.setText(keptPkg);
        if (htmlBytes != null) {
            tvFile.setText(t("已选择：", "Selected: ") + Math.max(1, htmlBytes.length / 1024) + " KB");
        }
    }

    private View buildUi() {
        ScrollView scroll = new ScrollView(this);
        scroll.setBackgroundColor(Color.parseColor("#F6F7F9"));

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(dp(20), dp(20), dp(20), dp(24));
        scroll.addView(root);

        // 标题行：标题 + 语言切换
        LinearLayout header = new LinearLayout(this);
        header.setOrientation(LinearLayout.HORIZONTAL);
        header.setGravity(android.view.Gravity.CENTER_VERTICAL);

        TextView title = new TextView(this);
        title.setText(t("HTML 转 APK", "HTML to APK"));
        title.setTextSize(22);
        title.setTextColor(Color.parseColor("#111318"));
        title.setTypeface(null, Typeface.BOLD);
        header.addView(title, new LinearLayout.LayoutParams(0, -2, 1f));

        Button lang = new Button(this);
        lang.setText(en ? "中文" : "EN");
        lang.setTextSize(13);
        lang.setAllCaps(false);
        lang.setTextColor(Color.parseColor("#2563EB"));
        lang.setBackgroundColor(Color.parseColor("#E8EFFD"));
        lang.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                switchLanguage();
            }
        });
        header.addView(lang, new LinearLayout.LayoutParams(dp(64), dp(34)));
        root.addView(header);

        TextView sub = new TextView(this);
        sub.setText(t("把网页打包成能独立安装的安卓应用，全程离线，不依赖电脑",
                "Package a web page into a standalone Android app. Works fully offline, no PC needed."));
        sub.setTextSize(13);
        sub.setTextColor(Color.parseColor("#6B7280"));
        sub.setPadding(0, dp(6), 0, dp(18));
        root.addView(sub);

        root.addView(label(t("① 选择网页", "① Pick a web page")));

        tvFile = new TextView(this);
        tvFile.setText(t("还没有选择文件", "No file selected yet"));
        tvFile.setTextSize(14);
        tvFile.setTextColor(Color.parseColor("#374151"));
        tvFile.setPadding(dp(14), dp(14), dp(14), dp(14));
        tvFile.setBackgroundColor(Color.WHITE);
        root.addView(tvFile, lp(-1, -2, 0, 8));

        Button btnPick = primary(t("选择 HTML 文件", "Choose HTML file"), "#2563EB");
        btnPick.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                Intent i = new Intent(Intent.ACTION_OPEN_DOCUMENT);
                i.addCategory(Intent.CATEGORY_OPENABLE);
                i.setType("*/*");
                try {
                    startActivityForResult(i, REQ_PICK);
                } catch (Exception e) {
                    toast(t("打不开文件选择器：", "Cannot open file picker: ") + e.getMessage());
                }
            }
        });
        root.addView(btnPick, lp(-1, dp(46), 0, 18));

        root.addView(label(t("② 应用名称（显示在桌面）", "② App name (shown on home screen)")));
        etName = input(t("我的APP", "My App"), InputType.TYPE_CLASS_TEXT);
        root.addView(etName, lp(-1, -2, 0, 14));

        root.addView(label(t("③ 包名（可留空，自动生成）", "③ Package name (optional, auto-generated)")));
        etPkg = input("", InputType.TYPE_CLASS_TEXT);
        etPkg.setHint(t("例如 com.me.myapp", "e.g. com.me.myapp"));
        root.addView(etPkg, lp(-1, -2, 0, 18));

        btnGen = primary(t("开始生成 APK", "Build APK"), "#16A34A");
        btnGen.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                startConvert();
            }
        });
        root.addView(btnGen, lp(-1, dp(50), 0, 18));

        tvLog = new TextView(this);
        tvLog.setTextSize(12);
        tvLog.setTextColor(Color.parseColor("#6B7280"));
        tvLog.setText(t(
                "提示：生成后会自动弹出安装界面。\n若提示“未知来源”，按提示允许一次即可。",
                "Tip: the installer opens automatically after building.\nIf Android warns about unknown sources, allow it once."));
        root.addView(tvLog);

        return scroll;
    }

    private TextView label(String s) {
        TextView t2 = new TextView(this);
        t2.setText(s);
        t2.setTextSize(13);
        t2.setTextColor(Color.parseColor("#374151"));
        t2.setPadding(0, 0, 0, dp(6));
        return t2;
    }

    private EditText input(String def, int type) {
        EditText e = new EditText(this);
        e.setText(def);
        e.setInputType(type);
        e.setTextSize(15);
        e.setBackgroundColor(Color.WHITE);
        e.setPadding(dp(14), dp(12), dp(14), dp(12));
        return e;
    }

    private Button primary(String text, String color) {
        Button b = new Button(this);
        b.setText(text);
        b.setTextSize(15);
        b.setTextColor(Color.WHITE);
        b.setBackgroundColor(Color.parseColor(color));
        b.setAllCaps(false);
        return b;
    }

    private LinearLayout.LayoutParams lp(int w, int h, int top, int bottom) {
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(w, h);
        p.topMargin = top;
        p.bottomMargin = bottom;
        return p;
    }

    private int dp(int v) {
        return (int) (v * getResources().getDisplayMetrics().density + 0.5f);
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (requestCode == REQ_PICK && resultCode == RESULT_OK && data != null && data.getData() != null) {
            Uri uri = data.getData();
            try {
                InputStream in = getContentResolver().openInputStream(uri);
                byte[] buf = new byte[8192];
                ByteArrayOutputStream bos = new ByteArrayOutputStream();
                int n;
                while ((n = in.read(buf)) > 0) bos.write(buf, 0, n);
                in.close();
                htmlBytes = bos.toByteArray();
                String name = pickName(uri);
                if (name != null) {
                    etName.setText(name.replaceAll("(?i)\\.html?$", ""));
                }
                tvFile.setText(t("已选择：", "Selected: ") + (name == null ? t("网页文件", "web page") : name)
                        + "  (" + Math.max(1, htmlBytes.length / 1024) + " KB)");
                tvLog.setText(t("文件已读入内存，可以开始生成。", "File loaded, ready to build."));
            } catch (Exception e) {
                toast(t("读取失败：", "Read failed: ") + e.getMessage());
            }
        }
    }

    private String pickName(Uri uri) {
        android.database.Cursor c = null;
        try {
            c = getContentResolver().query(uri, null, null, null, null);
            if (c != null && c.moveToFirst()) {
                int i = c.getColumnIndex(android.provider.OpenableColumns.DISPLAY_NAME);
                if (i >= 0) return c.getString(i);
            }
        } catch (Exception ignored) {
        } finally {
            if (c != null) c.close();
        }
        return null;
    }

    // ---------------- 生成 ----------------
    private void startConvert() {
        if (htmlBytes == null) {
            toast(t("请先选择 HTML 文件", "Please choose an HTML file first"));
            return;
        }
        final String appName = etName.getText().toString().trim();
        if (appName.length() == 0) {
            toast(t("请填写应用名称", "Please enter an app name"));
            return;
        }
        String pkg = etPkg.getText().toString().trim();
        if (pkg.length() == 0) {
            pkg = "com.html2apk.a" + (System.currentTimeMillis() % 1000000);
        }
        if (!pkg.matches("[a-zA-Z][a-zA-Z0-9_]*(\\.[a-zA-Z0-9_]+)+")) {
            toast(t("包名格式不对，例如 com.me.myapp", "Invalid package name, e.g. com.me.myapp"));
            return;
        }
        final String fPkg = pkg;

        btnGen.setEnabled(false);
        btnGen.setText(t("正在生成…", "Building…"));
        tvLog.setText(t("正在打包…", "Packaging…"));

        pool.execute(new Runnable() {
            public void run() {
                try {
                    File apk = doConvert(htmlBytes, appName, fPkg);
                    final File finalApk = apk;
                    runOnUiThread(new Runnable() {
                        public void run() {
                            btnGen.setEnabled(true);
                            btnGen.setText(t("开始生成 APK", "Build APK"));
                            tvLog.setText(t("✅ 生成成功：", "✅ Built successfully:") + "\n"
                                    + finalApk.getAbsolutePath() + "\n"
                                    + t("大小 ", "Size ") + (finalApk.length() / 1024) + " KB");
                            afterBuilt(finalApk);
                        }
                    });
                } catch (final Exception e) {
                    runOnUiThread(new Runnable() {
                        public void run() {
                            btnGen.setEnabled(true);
                            btnGen.setText(t("开始生成 APK", "Build APK"));
                            tvLog.setText(t("❌ 失败：", "❌ Failed: ") + e);
                            new AlertDialog.Builder(ConverterActivity.this)
                                    .setTitle(t("打包失败", "Build failed"))
                                    .setMessage(e.toString())
                                    .setPositiveButton(t("知道了", "OK"), null)
                                    .show();
                        }
                    });
                }
            }
        });
    }

    private File doConvert(byte[] html, String appName, String pkg) throws Exception {
        byte[] dex = readAsset("shell.dex");
        byte[] keyDer = readAsset("key.pk8");
        byte[] certDer = readAsset("cert.der");

        PrivateKey key = KeyFactory.getInstance("RSA")
                .generatePrivate(new PKCS8EncodedKeySpec(keyDer));
        CertificateFactory cf = CertificateFactory.getInstance("X.509");
        InputStream in = new ByteArrayInputStream(certDer);
        X509Certificate cert = (X509Certificate) cf.generateCertificate(in);
        in.close();
        List<X509Certificate> chain = Collections.singletonList(cert);

        File dir = new File(getCacheDir(), "build");
        if (!dir.exists()) dir.mkdirs();
        File signed = MiniApkBuilder.convert(dir, html, appName, pkg, dex, key, chain);

        File outputDir = getExternalFilesDir("apk");
        if (outputDir == null) outputDir = dir;
        if (!outputDir.exists()) outputDir.mkdirs();
        File target = new File(outputDir, safeName(appName) + ".apk");
        copy(signed, target);
        signed.delete();

        saveToDownloads(target, safeName(appName) + ".apk");
        return target;
    }

    private byte[] readAsset(String name) throws Exception {
        InputStream in = getAssets().open(name);
        ByteArrayOutputStream bos = new ByteArrayOutputStream();
        byte[] buf = new byte[8192];
        int n;
        while ((n = in.read(buf)) > 0) bos.write(buf, 0, n);
        in.close();
        return bos.toByteArray();
    }

    private void copy(File src, File dst) throws Exception {
        FileInputStream in = new FileInputStream(src);
        FileOutputStream out = new FileOutputStream(dst);
        byte[] buf = new byte[8192];
        int n;
        while ((n = in.read(buf)) > 0) out.write(buf, 0, n);
        in.close();
        out.close();
    }

    private String safeName(String s) {
        return s.replaceAll("[\\\\/:*?\"<>|]", "_");
    }

    private void saveToDownloads(File apk, String name) {
        try {
            if (Build.VERSION.SDK_INT >= 29) {
                ContentValues cv = new ContentValues();
                cv.put(MediaStore.Downloads.DISPLAY_NAME, name);
                cv.put(MediaStore.Downloads.MIME_TYPE, "application/vnd.android.package-archive");
                cv.put(MediaStore.Downloads.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS + "/HTML2APK");
                Uri uri = getContentResolver().insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, cv);
                if (uri != null) {
                    OutputStream os = getContentResolver().openOutputStream(uri);
                    FileInputStream in = new FileInputStream(apk);
                    byte[] buf = new byte[8192];
                    int n;
                    while ((n = in.read(buf)) > 0) os.write(buf, 0, n);
                    in.close();
                    os.close();
                }
            }
        } catch (Exception ignored) {
        }
    }

    // ---------------- 安装 ----------------
    private void afterBuilt(final File apk) {
        new AlertDialog.Builder(this)
                .setTitle(t("生成成功", "Build successful"))
                .setMessage(t("是否立即安装？\n\n文件也保存在：\n下载/HTML2APK/",
                        "Install now?\n\nThe file is also saved to:\nDownload/HTML2APK/") + apk.getName())
                .setPositiveButton(t("立即安装", "Install"), new android.content.DialogInterface.OnClickListener() {
                    public void onClick(android.content.DialogInterface d, int w) {
                        install(apk);
                    }
                })
                .setNegativeButton(t("稍后", "Later"), null)
                .show();
    }

    private void install(File apk) {
        try {
            Uri uri = Uri.parse("content://com.htmitoapk.A.apk/" + apk.getName());
            Intent i = new Intent(Intent.ACTION_VIEW);
            i.setDataAndType(uri, "application/vnd.android.package-archive");
            i.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
            i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            startActivity(i);
        } catch (Exception e) {
            toast(t("请到「下载/HTML2APK」目录手动点击安装", "Open Download/HTML2APK and tap the APK to install"));
        }
    }

    private void toast(String s) {
        Toast.makeText(this, s, Toast.LENGTH_SHORT).show();
    }
}
