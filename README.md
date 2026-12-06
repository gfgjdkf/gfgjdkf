# HTML2APK · 手机端 HTML → APK 转换器

[English](README.en.md) | 简体中文

HTML2APK 是一个**不需要电脑**的安卓应用：在手机上选择一个 HTML 文件，在本机直接打包成一个可安装的 APK。整个打包链路（二进制清单编码、ZIP 组装、v1/v2 签名）全部是纯 Java，运行在手机里，不依赖 aapt2 / d8 / 服务器 / 网络。

- 源码：本仓库根目录（`app/`、`src/`、`libs/`、`tools/`）。
- 历史资产：见 [Releases · v1.2](https://github.com/gfgjdkf/gfgjdkf/releases/tag/v1.2)（v1.0 / v1.1 安装包、v1.2 源码包）。
- 许可证：MIT

## 资产与版本对应

v1.2 源码已入库（`app/`、`src/`、`libs/`、`tools/`）；v1.0、v1.1 仅保留 APK 资产，没有对应源码归档。三个资产随 tag `v1.2` 的 Release 发布。以下版本信息为对资产的实际读取结果。

| 资产 | 实测 versionName / versionCode | 对应 tag / 提交 | 说明 |
|---|---|---|---|
| [`HTML2APK-v1.0.apk`](https://github.com/gfgjdkf/gfgjdkf/releases/download/v1.2/HTML2APK-v1.0.apk) | 1.0 / 1 | tag `v1.2` | 应用 v1.0；历史 APK，源码未归档 |
| [`HTML2APK-v1.1-en.apk`](https://github.com/gfgjdkf/gfgjdkf/releases/download/v1.2/HTML2APK-v1.1-en.apk) | 1.1 / 2 | tag `v1.2` | 应用 v1.1 英文版；历史 APK，源码未归档 |
| [`HTML2APK-Android-v1.2-source.zip`](https://github.com/gfgjdkf/gfgjdkf/releases/download/v1.2/HTML2APK-Android-v1.2-source.zip) | 1.2 / 3 | tag `v1.2`（源码提交 4c731b2） | v1.2 源码归档；内容已入库 |

> ⚠️ 警告：v1.0 / v1.1 使用内置固定签名密钥，私钥已公开，生成的 APK 极易被伪造更新包，请勿用于任何正式发布环境。

## 使用步骤

1. 打开 HTML2APK，选择一个本地 HTML 文件。
2. 填写应用名称和包名（建议使用全小写的反向域名，例如 `com.example.myapp`）。
3. 点击生成，等待 APK 构建完成。
4. 点击安装，按系统提示允许安装。
5. 生成的应用已将 HTML 内置在 APK 中，可离线打开；页面通过 `file://` 加载，请求远程接口会受到跨域限制。

## 目录结构

仓库根目录结构：

```
.
├── app/
│   ├── AndroidManifest.xml           应用清单（包名 com.htmitoapk.A）
│   ├── res/                          应用名称与图标资源
│   └── assets/shell.dex              网页外壳 dex（所有生成的应用共用）
├── src/com/doubao/html2apk/
│   ├── ConverterActivity.java        主界面：选文件 / 填名称 / 生成 / 安装（中英双语）
│   ├── ApkFileProvider.java          把 APK 交给系统安装器
│   ├── core/MiniApkBuilder.java      AXML 编码 + ZIP 组装 + apksig 签名
│   ├── core/OnDeviceKeys.java        按包名生成并缓存运行时签名身份
│   └── shell/ShellActivity.java      生成应用的 WebView 外壳
├── libs/apksigner.jar                apksig 签名库（Apache License 2.0）
├── tools/build.sh                    无 Gradle 构建脚本（构建入口）
├── README.md / README.en.md
├── LICENSE
└── .gitignore
```

构建入口为 `tools/build.sh`，详见「构建」。本仓库 `main` 已将 v1.2 源码的生成应用签名方案迁移为与 v1.3.1 相同的运行时按包名生成方案；tag `v1.2` 与 Release 中的 v1.2 源码包仍保留原始的固定密钥实现（见「签名与密钥」）。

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

## 签名与密钥

仓库不包含私钥或 keystore；`keys/`、`*.p12`、`*.pk8`、`*.der` 等已被 `.gitignore` 排除。

- 本工具自身签名：`tools/build.sh` 使用 `keys/app.p12`（PKCS12，别名 appkey）给本应用 APK 签名；脚本内置演示用默认口令（仅适合本地演示），正式发布前应改用自有密钥并调整脚本。该密钥不会打进 APK。
- 生成应用的签名（当前 `main`，与 v1.3.1 相同）：运行时由 `OnDeviceKeys` 按包名在本机生成 RSA 2048 密钥与自签名证书（`CN=HTML2APK OnDevice`，SHA256withRSA，有效期至 2049-12-31），私钥与证书保存在应用私有目录 `files/signing/<包名>.pk8` 和 `.crt`。工程和 APK 中都不再包含生成应用所用的固定私钥。
- 升级一致性：同一设备上同一包名复用同一套密钥，可覆盖升级；清除应用数据、卸载或更换设备会生成新密钥，旧版本只能卸载后重装。
- 风险：签名身份只保存在本机，没有密钥托管或备份；设备数据丢失会导致升级链断裂。该方案适合个人或内部使用，上架应用商店应改用固定发布密钥并妥善保管。
- 历史版本：tag `v1.2` 与 Release 中的 v1.2 源码包仍为固定密钥方案（读取 `app/assets/key.pk8` 和 `cert.der`），请勿用于正式发布；tag 本身未改动。

## 构建

### 方式一：命令行脚本（推荐）
需要 JDK 17 与 Android build-tools 34 + platform 34：

```bash
export JDK=/path/to/jdk-17
export SDK=/path/to/android-sdk          # 里面要有 build-tools/34.0.0 和 platforms/android-34/android.jar
bash tools/build.sh
# 产物：build/HTML2APK.apk
```

构建前需在本地准备（已被 `.gitignore` 排除）：
- `keys/app.p12`：本应用自身的 PKCS12 签名密钥（别名 appkey）。

可用 keytool 自行生成；`tools/build.sh` 内置演示用默认口令，使用自建密钥时需同步调整脚本中的签名参数。仓库不包含该文件。生成应用不再需要 `key.pk8` / `cert.der`。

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

### 更换生成应用的签名密钥
当前 `main` 不再内置固定密钥，签名身份按包名保存在应用私有目录 `files/signing/`。
清除本应用数据或卸载重装后，会为所有包名重新生成签名身份；旧版 APK 需要先卸载再安装。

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
2. **签名身份只保存在本机**：同一设备、同一包名才能覆盖升级；清除应用数据、卸载或更换设备会生成新密钥，旧版 APK 需要先卸载。该方案适合个人或内部使用，正式上架应改用固定发布密钥并妥善保管。
3. **网页通过 `file://` 加载**：请求远程接口会遇到跨域限制，纯本地页面不受影响。
4. **本应用自身的包名含大写 `A`**：Android 允许，但应用商店普遍要求全小写。

## 版本历史

| 版本 | 说明 |
|---|---|
| v1.0 | 第一版；`versionName` 1.0 / `versionCode` 1；包名 `com.doubao.html2apk`；使用固定密钥方案 |
| v1.1 | 英文版中间构建；`versionName` 1.1 / `versionCode` 2；包名 `com.doubao.html2apk`；仍使用固定密钥方案 |
| v1.2 | 源码阶段；`versionName` 1.2 / `versionCode` 3；原始固定密钥方案（tag `v1.2` 与 Release 源码包），`main` 已迁移为运行时按包名生成；无独立 APK 资产 |
| v1.3 | 第二版；`versionName` 1.3 / `versionCode` 4；包名 `com.htmitoapk.A`，改为运行时按包名生成签名密钥 |
| v1.3.1 | 与 v1.3 为同一 APK 构建（SHA256 相同），仅做规范命名、源码打包与文档整理；源码包内应用清单仍为 `versionName` 1.3 / `versionCode` 4 |

## 许可

本项目使用 MIT License，见 [LICENSE](LICENSE)。
`libs/apksigner.jar` 来自 Android Open Source Project，使用 Apache License 2.0。
