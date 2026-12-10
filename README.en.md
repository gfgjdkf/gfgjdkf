> [!IMPORTANT]
> For the latest version, download from https://github.com/gfgjdkf/HTML-TO-APK/releases/tag/v1.3.2

# HTML2APK · On-device HTML → APK Converter (v1.2 source)

[简体中文](README.md) | English

HTML2APK is an Android app that turns a local HTML file into an installable APK entirely on the phone. It asks for an app name and package name, then builds, signs, and launches the installer locally. Binary manifest encoding, ZIP assembly, and v1/v2 signing are implemented in pure Java, with no aapt2 / d8 / server / network dependency.

This repository contains the v1.2 Android source tree under `app/`, `src/`, `libs/`, and `tools/`.

- Historical assets: https://github.com/gfgjdkf/gfgjdkf/releases/tag/v1.2 (v1.0 / v1.1 APKs and the v1.2 source archive).
- License: MIT.

## Features

- Fully offline packaging and signing on the phone.
- Pure Java pipeline: handwritten AXML, ZIP assembly, and embedded apksig signing.
- Custom app name and package name, with one-tap generation and installer launch.
- Bilingual UI (Chinese/English), following the system language.

## Requirements

- Runtime: Android 8.0 (API 26) or later.
- Build: JDK 17, Android build-tools 34, and platform 34.

## Download

- Release page: https://github.com/gfgjdkf/gfgjdkf/releases/tag/v1.2
- v1.0 APK: https://github.com/gfgjdkf/gfgjdkf/releases/download/v1.2/HTML2APK-v1.0.apk
- v1.1 English APK: https://github.com/gfgjdkf/gfgjdkf/releases/download/v1.2/HTML2APK-v1.1-en.apk
- v1.2 source archive: https://github.com/gfgjdkf/gfgjdkf/releases/download/v1.2/HTML2APK-Android-v1.2-source.zip

> ⚠️ Warning: v1.0 / v1.1 use a fixed embedded signing key whose private key is public. APKs signed with it can easily be forged as updates. Do not use them in any production release.

## Build

Before building, prepare the following files locally (all are ignored by Git):

- `keys/app.p12` — PKCS12 key used to sign the tool APK itself;
- `app/assets/key.pk8` + `app/assets/cert.der` — fixed RSA private key (PKCS8 DER) and self-signed certificate (DER) used to sign generated APKs.

Generate them with keytool/openssl. `tools/build.sh` contains a demo default password; adjust the signing parameters in the script when using your own keys. The repository does not include these files; if `key.pk8` / `cert.der` are missing from `app/assets/`, APK generation fails at runtime because the app cannot read them.

```bash
export JDK=/path/to/jdk-17
export SDK=/path/to/android-sdk    # must contain build-tools/34.0.0 and platforms/android-34/android.jar
bash tools/build.sh
# output: build/HTML2APK.apk
```

## Versions and signing

- v1.2 source: versionName `1.2` / versionCode `3`, package `com.htmitoapk.A`; source commit `4c731b2`; release tag `v1.2`.
- v1.0 APK: versionName `1.0` / versionCode `1`; v1.1 English APK: versionName `1.1` / versionCode `2`. These are APK-only historical assets without archived source.
- v1.2 uses a fixed embedded key pair (`app/assets/key.pk8` and `cert.der`) for every generated APK. This is a demo setup: the private key ships with the app and can be extracted by anyone, so it must not be used for production. Replacing the key pair breaks upgrade compatibility with apps signed by the old key.
- No private keys or keystores are committed; `keys/`, `*.p12`, `*.pk8`, and `*.der` are ignored by Git.

## License

MIT. `libs/apksigner.jar` comes from the Android Open Source Project and is licensed under Apache License 2.0.
