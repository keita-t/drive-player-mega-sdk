# MEGA SDK for DrivePlayer

English | [日本語](README.ja.md)

This repository builds the [MEGA SDK](https://github.com/meganz/sdk) for Android, as the app DrivePlayer uses it: to
sign in to a MEGA account and read what is in it. Each version is built by GitHub Actions from the commit of its tag and
attached to a [Release](https://github.com/keita-t/drive-player-mega-sdk/releases).

**This is not MEGA's own distribution.** DrivePlayer and this repository are not made, endorsed or supported by Mega
Limited. An app that uses the MEGA API is subject to MEGA's Terms of Service, which a build of the SDK does not settle.

## What it builds

| | |
|---|---|
| MEGA SDK | The version and commit in [`source.properties`](third-party/mega-sdk/source.properties) |
| Result | An Android library (AAR) with `libmega.so` and the SDK's Java bindings |
| ABI and Android version | arm64-v8a, Android 9 (API 28) or later |
| Left out | Folder synchronisation and backups, chat, the built-in HTTP and FTP servers, and the creation of thumbnails and media information |
| Visible to an app | One class, [`MegaReader`](third-party/mega-sdk/aar/src/main/java/nz/mega/sdk/MegaReader.java): sign in, load and read the account's tree, ask where a file's bytes are, end the session |

The bindings' `MegaApi` is visible only inside its own package, and MEGA's hand-written helpers that open all of it are
not included. An app that links this library has no way to upload, change or delete a file through it. `libmega.so`
exports the native functions `MegaReader` can come to call and no others, which also leaves out the code only the others
reach; [`exported-functions.py`](third-party/mega-sdk/exported-functions.py) lists them from the compiled classes at every
build.

## Changes to the SDK

The SDK's behaviour is not changed. The patch in [`patches/`](third-party/mega-sdk/patches) makes the source compile for
Android when folder synchronisation is left out.

## Building

The workflow [`build.yml`](.github/workflows/build.yml) shows every step. On a Linux machine with Docker, JDK 21 and the
Android SDK:

```bash
docker build --tag mega-sdk-build third-party/mega-sdk/image
mkdir -p work
docker run --rm --volume "$PWD/work:/work" --volume "$PWD/third-party/mega-sdk:/recipe:ro" \
    --env MEGA_SDK_JOBS="$(nproc)" mega-sdk-build bash /recipe/build-native.sh
./gradlew -p third-party/mega-sdk/aar publish \
    -PmegaSdk.nativeOutput="$PWD/work/out" -PmegaSdk.repository="$PWD/repository"
```

The layout of `third-party/mega-sdk/` matches the DrivePlayer source tree, where the same files are used unchanged. A
version is the SDK's and the revision of the recipe (`10.23.0-2`); published versions are not replaced.

## Licenses

The MEGA SDK is Copyright (c) 2013, Mega Limited, under the BSD 2-Clause License. This repository's own files are under
the same license ([LICENSE](LICENSE)). The library also contains Crypto++, OpenSSL, curl, ICU, libsodium, SQLite, zlib,
Zstandard, ccronexpr, csv-parser, http_parser, utf8proc, zxcvbn-c and the LLVM C++ runtime; the archive of every Release
holds the license of each in `licenses/`, and their versions in `build-info.txt`. Zstandard is used under its BSD license.
