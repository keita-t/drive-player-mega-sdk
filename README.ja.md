# DrivePlayer 用の MEGA SDK

[English](README.md) | 日本語

[MEGA SDK](https://github.com/meganz/sdk) を、アプリ DrivePlayer が使う形で Android 向けにビルドするリポジトリです。用途は、MEGA のアカウントへの
サインインと、アカウントの内容の読み取りです。各版は、その tag の commit から GitHub Actions がビルドし、
[Release](https://github.com/keita-t/drive-player-mega-sdk/releases) に添付します。

**MEGA の公式の配布物ではありません。** DrivePlayer とこのリポジトリは、Mega Limited が作成、推奨、サポートするものではありません。MEGA の API を使うアプリには
MEGA の利用規約が適用され、SDK をビルドして使うことだけでは、その条件を満たしたことになりません。

## ビルドするもの

| 項目 | 内容 |
|---|---|
| MEGA SDK | [`source.properties`](third-party/mega-sdk/source.properties) の版と commit |
| 成果物 | `libmega.so` と、SDK の Java binding を含む Android ライブラリ（AAR） |
| ABI と Android の版 | arm64-v8a、Android 9（API 28）以降 |
| 外した機能 | フォルダの同期と backup、チャット、内蔵の HTTP / FTP server、サムネイルとメディア情報の作成 |
| アプリから見えるもの | [`MegaReader`](third-party/mega-sdk/aar/src/main/java/nz/mega/sdk/MegaReader.java) だけ。サインイン、一覧の読み込みと読み取り、ファイルの配信 URL の取得、session の終了 |

binding の `MegaApi` は、その package の中からしか見えません。全操作を公開する MEGA の手書きの class は含めていません。このライブラリを link したアプリは、
これを通じてファイルをアップロード、変更、削除できません。`libmega.so` が公開する native の関数は、`MegaReader` が呼び得るものだけです。ほかの関数からしか届かない処理も、library に入りません。
一覧は、ビルドのたびに [`exported-functions.py`](third-party/mega-sdk/exported-functions.py) がコンパイルした class から作ります。

## SDK への変更

SDK の動作は変えていません。[`patches/`](third-party/mega-sdk/patches) のパッチは、フォルダの同期を外したときに Android 向けの source がコンパイルできるようにするものです。

## ビルドの方法

すべての手順は workflow [`build.yml`](.github/workflows/build.yml) にあります。Docker、JDK 21、Android SDK のある Linux では、[README.md](README.md#building) のコマンドでビルドできます。

`third-party/mega-sdk/` の構成は DrivePlayer の source と同じで、同じファイルを変更せずに使います。版は、SDK の版とレシピの revision（`10.23.0-2`）です。公開した版は置き換えません。

## ライセンス

MEGA SDK は Copyright (c) 2013, Mega Limited で、BSD 2-Clause License です。このリポジトリ自身のファイルも同じライセンスです（[LICENSE](LICENSE)）。
ライブラリには、Crypto++、OpenSSL、curl、ICU、libsodium、SQLite、zlib、Zstandard、ccronexpr、csv-parser、http_parser、utf8proc、zxcvbn-c と LLVM の C++ runtime も
入ります。各 Release の archive は、それぞれのライセンスを `licenses/` に、版を `build-info.txt` に含みます。Zstandard は BSD License で使います。
