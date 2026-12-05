# HTML2APK · 手机端 HTML → APK 转换器（完整安卓工程）

HTML2APK 是一个**不需要电脑**的安卓应用：在手机上选择一个 HTML 文件，在本机直接打包成一个可安装的 APK。整个打包链路（二进制清单编码、ZIP 组装、v1/v2 签名）全部是纯 Java，运行在手机里，不依赖 aapt2 / d8 / 服务器 / 网络。

- APK 下载：[gfgjdkf/HTML-TO-APK Releases](https://github.com/gfgjdkf/HTML-TO-APK/releases/latest)
- 源码包：本仓库 [Releases](https://github.com/gfgjdkf/gfgjdkf/releases/latest) 中的 `HTML2APK-Android-v1.3.1-source.zip`（对应应用 v1.3，打包标记为 v1.3.1）
- 许可证：MIT

## 下载与安装

- 普通用户请前往 [HTML-TO-APK Releases](https://github.com/gfgjdkf/HTML-TO-APK/releases/latest) 下载最新 APK。
- 系统要求：Android 8.0（API 26）及以上。
- 安装时按系统提示允许「安装未知来源应用」。

## 使用步骤

1. 打开 HTML2APK，选择一个本地 HTML 文件。
2. 填写应用名称和包名（建议使用全小写的反向域名，例如 `com.example.myapp`）。
3. 点击生成，等待 APK 构建完成。
4. 点击安装，按系统提示允许安装。
5. 生成的应用已将 HTML 内置在 APK 中，可离线打开；页面通过 `file://` 加载，请求远程接口会受到跨域限制。

## 目录结构

```
HTML2APK-Android/
├── app/
│   ├── AndroidManifest.xml           应用清单（包名 com.htmitoapk.A）
│   ├── res/
│   │   ├── values/strings.xml        中文应用名
│   │   ├── values-en/strings.xml     英文应用名
│   │   └── mipmap-xxhdpi/ic_launcher.png
│   └── assets/
│       └── shell.dex                 网页外壳的 dex（2.3KB，所有生成的应用共用）
├── src/com/doubao/html2apk/
│   ├── ConverterActivity.java        主界面：选文件 / 填名称 / 生成 / 安装（中英双语）
│   ├── ApkFileProvider.java          极简 ContentProvider，把 APK 交给系统安装器
│   ├── core/MiniApkBuilder.java      ★ 核心引擎：AXML 编码 + ZIP 组装 + apksig 签名
│   ├── core/OnDeviceKeys.java        按包名在运行时生成并缓存密钥 / 自签名证书
│   └── shell/ShellActivity.java      生成出来的 APP 的 WebView 外壳
├── libs/apksigner.jar                apksig 签名库（纯 Java，随 App 一起打进 dex）
├── tools/build.sh                    无 Gradle 的构建脚本
└── LICENSE
```

## 核心原理

### 1. 为什么手机上能打包
普通 APK 需要 `aapt2`（有 native 依赖）+ `d8` + `javac`，手机上没有这些。
这里把它们各自的作用用纯 Java 替代：

| 原本由谁做 | 手机端替代方案 |
|---|---|
| aapt2 编译 AndroidManifest.xml 成二进制 | `MiniApkBuilder.buildManifest()` 手写 AXML：文件头 + UTF-16 字符串池 + 资源映射表 + 元素节点树 |
| aapt2 生成 resources.arsc | 不做资源，应用无图标（manifest 里不引用任何资源） |
| d8 生成 classes.dex | 预置一份 `shell.dex`，外壳类名固定为 `com.doubao.html2apk.shell.ShellActivity`，与包名解耦，任意包名都能复用 |
| apksigner 签名 | 内嵌 `com.android.apksig`（纯 Java），运行时直接对临时文件签名 |

### 2. 包名与类名解耦（关键设计）
生成的应用清单里：

```xml
package="用户填的包名"
<activity android:name="com.doubao.html2apk.shell.ShellActivity" ... />
```

`android:name` 写的是**全限定类名**，与 manifest 的 `package` 无关，
所以同一份 2.3KB 的 `shell.dex` 可以服务任意包名 / 任意应用名，这是"手机端无法编译 dex"却能生成 APK 的核心技巧。

### 3. 清单里用到的框架属性 ID
AXML 的属性必须带资源 ID，否则系统解析时会忽略。用到的 ID 取自 android-34 平台资源表：

```
attr/theme=0x01010000   attr/label=0x01010001   attr/icon=0x01010002
attr/name=0x01010003    attr/exported=0x01010010
attr/minSdkVersion=0x0101020c   attr/versionCode=0x0101021b
attr/versionName=0x0101021c     attr/targetSdkVersion=0x01010270
attr/hardwareAccelerated=0x010102d3   attr/usesCleartextTraffic=0x010104ec
style/Theme.NoTitleBar=0x01030006
```

## 签名机制

工程**不包含任何私钥**，也不需要在仓库里放密钥：

- `OnDeviceKeys.getOrCreate()` 在第一次为某个包名生成 APK 时，用 `KeyPairGenerator` 在本机生成 RSA 2048 密钥对；
- 用纯 Java 的 DER 编码器组装一张自签名 X.509 证书（`CN=HTML2APK OnDevice`）；
- 私钥（PKCS#8）和证书（DER）保存在应用私有目录 `files/signing/<包名>.pk8` 和 `.crt`；
- 同一包名复用同一套密钥，因此可以覆盖升级；换包名会生成新的身份；
- 卸载应用或清除数据会丢失这些密钥，旧版生成的应用将无法再被覆盖升级，只能卸载重装；
- 构建本工具自身 APK 的签名密钥由构建者本地生成（`tools/build.sh` 首次运行会自动生成到 `keys/`，该目录已被 `.gitignore` 排除）。

## 构建

### 方式一：命令行脚本（推荐）
需要 JDK 17 与 Android build-tools 34 + platform 34：

```bash
export JDK=/path/to/jdk-17
export SDK=/path/to/android-sdk          # 里面要有 build-tools/34.0.0 和 platforms/android-34/android.jar
bash tools/build.sh
# 产物：build/HTML2APK.apk
```

首次运行会自动在 `keys/` 下生成构建用的签名密钥（`app.p12` 和 `.pass`），这两个文件已在 `.gitignore` 中，不会被提交。
如需使用自己的密钥：

```bash
export KS_PATH=/path/to/my.p12
export KS_ALIAS=mykey
export KS_PASS=你的密码
bash tools/build.sh
```

### 方式二：Android Studio
本工程是"平铺式"结构（`src/` + `app/`），没有 Gradle 配置。
如果要用 Android Studio，新建一个空工程，把 `src/`、`app/res`、`app/assets`、`app/AndroidManifest.xml`、
`libs/apksigner.jar` 拷进去，并在 `build.gradle` 加：

```gradle
android {
    namespace 'com.htmitoapk.A'
    compileSdk 34
    defaultConfig { minSdk 26; targetSdk 33 }
}
dependencies { implementation files('libs/apksigner.jar') }
```

> minSdk 用 **26**（Android 8.0）而不是 21：`apksig` 内部用到 `java.nio.file` / `java.time`，API 26 才有。

## 关键改动指引

### 换应用包名
改 `app/AndroidManifest.xml` 的 `package="..."`，同时把两处 provider authority 一起改：
- `app/AndroidManifest.xml` 里 `android:authorities`
- `ConverterActivity.install()` 里的 `content://` 前缀

（两处都改，否则安装时会出现 provider 冲突）。

### 重置某个包名的签名身份
删除应用私有目录下的 `files/signing/<包名>.pk8` 和 `.crt`，或直接清除应用数据。
之后该包名会生成一套新密钥，旧版本需要先卸载才能安装。

### 改生成应用的默认值
`MiniApkBuilder.buildManifest()` 的调用处（`convert()` 里）可改：
- `minSdk` / `targetSdk`（当前 21 / 33）
- `versionCode` / `versionName`
- 是否加 `INTERNET` 权限、是否 `usesCleartextTraffic`

### 给生成的应用加图标（当前不支持）
图标需要 `resources.arsc`，只有 aapt2 能正确生成，所以手机端刻意不引用图标，
生成的应用在桌面显示系统默认图标。要图标只能改用电脑端工具（aapt2 全流程）。

## 已知限制

1. **生成的应用无自定义图标**（原因见上）。
2. **升级依赖本机密钥**：同一包名在同一台设备上重新生成可以覆盖升级；换设备或清除数据后，签名不同，需要先卸载旧版。
3. **网页通过 `file://` 加载**：请求远程接口会遇到跨域限制，纯本地页面不受影响。
4. **本应用自身的包名含大写 `A`**：Android 允许，但应用商店普遍要求全小写。

## 版本历史

| 版本 | 说明 |
|---|---|
| v1.0 | 第一版；`versionName` 1.0 / `versionCode` 1；包名 `com.doubao.html2apk`；使用固定密钥方案 |
| v1.1 | 英文版中间构建；`versionName` 1.1 / `versionCode` 2；包名 `com.doubao.html2apk`；仍使用固定密钥方案 |
| v1.2 | 源码阶段；`versionName` 1.2 / `versionCode` 3；固定密钥方案，对应 `HTML2APK-Android-v1.2-source.zip`，无独立 APK 资产 |
| v1.3 | 第二版；`versionName` 1.3 / `versionCode` 4；包名 `com.htmitoapk.A`，改为运行时按包名生成签名密钥 |
| v1.3.1 | 与 v1.3 为同一 APK 构建（SHA256 相同），仅做规范命名、源码打包与文档整理；源码包内应用清单仍为 `versionName` 1.3 / `versionCode` 4 |

> `HTML2APK-v1.3.1.apk`（HTML-TO-APK 仓库）与本仓库的 `HTML2APK-v1.3.apk` 字节相同，SHA256 均为 `dc84ba2b5c8a7f118d44cb1a87847e18c7f32057c8d581ed6530531a099cbd26`。

## 许可

本项目使用 MIT License，见 [LICENSE](LICENSE)。
`libs/apksigner.jar` 来自 Android Open Source Project，使用 Apache License 2.0。

> 主发布仓库：[gfgjdkf/HTML-TO-APK](https://github.com/gfgjdkf/HTML-TO-APK)（APK 下载入口）
