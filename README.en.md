# HTML2APK · On-device HTML → APK Converter (v1.2 source)

[简体中文](README.md) | English

HTML2APK is an Android app that turns a local HTML file into an installable APK entirely on the phone. It asks for an app name and package name, then builds, signs, and launches the installer locally. Binary manifest encoding, ZIP assembly, and v1/v2 signing are implemented in pure Java, with no aapt2 / d8 / server / network dependency.

This repository contains the v1.2 Android source tree under `app/`, `src/`, `libs/`, and `tools/`. The `main` branch has migrated generated-app signing to the runtime per-device, per-package scheme introduced in v1.3.1; tag `v1.2` and the v1.2 source archive keep the original fixed-key implementation.

- Historical assets: https://github.com/gfgjdkf/gfgjdkf/releases/tag/v1.2 (v1.0 / v1.1 APKs and the v1.2 source archive).
- License: MIT.

## Features

- Fully offline packaging and signing on the phone.
- Pure Java pipeline: handwritten AXML, ZIP assembly, and embedded apksig signing.
- Custom app name and package name, with one-tap generation and installer launch.
- Runtime per-package RSA 2048 signing identities generated on device; no private keys are stored in the repository.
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

Before building, prepare the following file locally (ignored by Git):

- `keys/app.p12` — PKCS12 key (alias `appkey`) used to sign the tool APK itself.

Generate it with keytool. `tools/build.sh` contains a demo default password; adjust the signing parameters in the script when using your own key. The repository does not include this file. Generated apps no longer require `key.pk8` / `cert.der`.

```bash
export JDK=/path/to/jdk-17
export SDK=/path/to/android-sdk    # must contain build-tools/34.0.0 and platforms/android-34/android.jar
bash tools/build.sh
# output: build/HTML2APK.apk
```

## Versions and signing

- v1.2 source: versionName `1.2` / versionCode `3`, package `com.htmitoapk.A`; source commit `4c731b2`; release tag `v1.2`.
- v1.0 APK: versionName `1.0` / versionCode `1`; v1.1 English APK: versionName `1.1` / versionCode `2`. These are APK-only historical assets without archived source.
- Current `main`: generated apps are signed at runtime by `OnDeviceKeys` with per-package RSA 2048 keys and self-signed certificates (`CN=HTML2APK OnDevice`, SHA256withRSA, valid until 2049-12-31). Keys live in the app's private `files/signing/<package>.pk8` and `.crt`; the repository and APK no longer contain a fixed generated-app private key.
- Upgrade behavior: the same package on the same device keeps its key, so in-place upgrades work; clearing app data, uninstalling, or switching devices creates a new key, and previously generated apps must be uninstalled before reinstalling.
- Tag `v1.2` and the v1.2 source archive still use the original fixed embedded key pair (`app/assets/key.pk8` and `cert.der`). The tag itself is unchanged; do not use that fixed-key build for production.
- No private keys or keystores are committed; `keys/`, `*.p12`, `*.pk8`, and `*.der` are ignored by Git.

## License

MIT. `libs/apksigner.jar` comes from the Android Open Source Project and is licensed under Apache License 2.0.
