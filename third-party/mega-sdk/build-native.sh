#!/usr/bin/env bash
#
# Builds the MEGA SDK for Android as the MEGA Storage uses it: one library (libmega.so) with the SDK, its Java bindings
# and everything they link, for one ABI, from the sources source.properties pins and the patches in patches/.
#
# `./thirdparty_build.sh mega-sdk build` runs this in the image of image/Dockerfile. It mounts
#   /recipe  this directory, read-only;
#   /work    .local_build/mega-sdk/work, which keeps the sources, vcpkg's downloads and the libraries vcpkg has built
#            between runs. out/ is recreated by every run.
# It leaves in /work/out:
#   jni/<abi>/libmega.so   the library, stripped;
#   java/                  the Java and Kotlin sources of the bindings, the generated ones included;
#   licenses/              the license files of the SDK and of each library linked;
#   build-info.txt         the pinned revisions, the options and the libraries.
#
# What is left out is what the Storage has no use for, by the SDK's own switches: folder synchronisation and backups
# (ENABLE_SYNC), chat (ENABLE_CHAT), the built-in HTTP and FTP servers (USE_LIBUV), and everything that would make or
# upload a thumbnail (FreeImage, FFmpeg, PDFium, MediaInfo). With them go the parts of the SDK that write to an account on
# their own account of a file. What a sign-in may still write is described in docs/architecture/storage-spi/mega.md.
set -euo pipefail

readonly RECIPE_DIR=/recipe WORK_DIR=/work ABI="${MEGA_SDK_ABI:-arm64-v8a}" JOBS="${MEGA_SDK_JOBS:-2}"
readonly SDK_DIR="$WORK_DIR/sdk" VCPKG_DIR="$WORK_DIR/vcpkg" BUILD_DIR="$WORK_DIR/build-$ABI" OUT_DIR="$WORK_DIR/out"
# The lowest Android the SDK supports (its README and its vcpkg triplets).
readonly ANDROID_API=28
source "$RECIPE_DIR/source.properties"

say() { printf '\n== %s\n' "$*"; }

# Bring [dir] to exactly [commit] of [repository], whatever an interrupted run left there.
fetch_source() {
    local dir="$1" repository="$2" commit="$3"
    if [ "$(git -C "$dir" rev-parse --verify --quiet HEAD 2>/dev/null)" != "$commit" ]; then
        rm -rf "$dir"
        git init --quiet "$dir"
        git -C "$dir" fetch --quiet --depth 1 "$repository" "$commit"
        git -C "$dir" -c advice.detachedHead=false checkout --quiet FETCH_HEAD
    fi
    [ "$(git -C "$dir" rev-parse HEAD)" = "$commit" ] || { echo "$repository did not give $commit" >&2; exit 1; }
}

digest() { sha256sum | cut -d' ' -f1; }

# Bring the SDK's files to the pinned ones with the recipe's patches, touching none that are so already: nearly every
# source includes what is patched, and would be compiled again.
patch_sdk() {
    local record="$WORK_DIR/sdk.patched" patch
    [ "$(cat "$record" 2>/dev/null)" != "$(cat "$RECIPE_DIR"/patches/*.patch | digest) $(git -C "$SDK_DIR" diff HEAD | digest)" ] || return 0
    git -C "$SDK_DIR" checkout --quiet HEAD -- .
    for patch in "$RECIPE_DIR"/patches/*.patch; do
        git -C "$SDK_DIR" apply "$patch"
    done
    echo "$(cat "$RECIPE_DIR"/patches/*.patch | digest) $(git -C "$SDK_DIR" diff HEAD | digest)" >"$record"
}

export HOME="$WORK_DIR/home" VCPKG_DEFAULT_BINARY_CACHE="$WORK_DIR/vcpkg-cache" VCPKG_DOWNLOADS="$WORK_DIR/downloads"
export VCPKG_DISABLE_METRICS=1 VCPKG_MAX_CONCURRENCY="$JOBS" CMAKE_BUILD_PARALLEL_LEVEL="$JOBS"
mkdir -p "$HOME" "$VCPKG_DEFAULT_BINARY_CACHE" "$VCPKG_DOWNLOADS"
git config --global --add safe.directory '*'
# Read by triplets/.
export MEGA_SDK_SOURCE="$SDK_DIR"

say "Sources"
fetch_source "$SDK_DIR" "$MEGA_SDK_REPOSITORY" "$MEGA_SDK_COMMIT"
patch_sdk
fetch_source "$VCPKG_DIR" "$VCPKG_REPOSITORY" "$VCPKG_COMMIT"
[ -x "$VCPKG_DIR/vcpkg" ] || "$VCPKG_DIR/bootstrap-vcpkg.sh" -disableMetrics

say "Configuring for $ABI (the libraries the SDK links are built here)"
options=(
    -DCMAKE_BUILD_TYPE=Release
    -DANDROID_ABI="$ABI" -DANDROID_PLATFORM="android-$ANDROID_API" -DANDROID_SUPPORT_FLEXIBLE_PAGE_SIZES=ON
    -DVCPKG_ROOT="$VCPKG_DIR" -DVCPKG_HOST_TRIPLET=x64-linux-release -DVCPKG_OVERLAY_TRIPLETS="$RECIPE_DIR/triplets"
    -DENABLE_JAVA_BINDINGS=ON -DUSE_OPENSSL=ON
    -DENABLE_SYNC=OFF -DENABLE_CHAT=OFF -DUSE_LIBUV=OFF -DMEGA_USE_WSUPLOAD=OFF
    -DUSE_FREEIMAGE=OFF -DUSE_FFMPEG=OFF -DUSE_PDFIUM=OFF -DENABLE_MEDIA_FILE_METADATA=OFF -DUSE_READLINE=OFF
    -DENABLE_ISOLATED_GFX=OFF -DENABLE_SDKLIB_EXAMPLES=OFF -DENABLE_SDKLIB_TESTS=OFF
)
cmake --preset mega-android -G Ninja -S "$SDK_DIR" -B "$BUILD_DIR" "${options[@]}"

say "Building"
cmake --build "$BUILD_DIR" --target SDKJavaBindings --parallel "$JOBS"

say "Collecting"
library="$(find "$BUILD_DIR" -name libmega.so -type f | head -1)"
[ -n "$library" ] || { echo "the build left no libmega.so" >&2; exit 1; }
rm -rf "$OUT_DIR"
mkdir -p "$OUT_DIR/jni/$ABI" "$OUT_DIR/java" "$OUT_DIR/licenses"
toolchain="$ANDROID_NDK_HOME/toolchains/llvm/prebuilt/linux-x86_64/bin"
"$toolchain/llvm-strip" --strip-unneeded -o "$OUT_DIR/jni/$ABI/libmega.so" "$library"
cp -r "$SDK_DIR/bindings/java/nz" "$OUT_DIR/java/"
find "$BUILD_DIR/bindings/java/nz/mega/sdk" -name '*.java' -exec cp {} "$OUT_DIR/java/nz/mega/sdk/" \;
cp "$SDK_DIR/LICENSE" "$OUT_DIR/licenses/mega-sdk.txt"
# What the SDK carries in its own sources, and the C++ runtime that is linked in.
for part in ccronexpr/LICENSE csv/LICENSE http_parser/LICENSE-MIT utf8proc/LICENSE zxcvbn-c/LICENSE.txt; do
    cp "$SDK_DIR/third_party/$part" "$OUT_DIR/licenses/mega-sdk-$(dirname "$part").txt"
done
cp "$ANDROID_NDK_HOME/toolchains/llvm/prebuilt/linux-x86_64/NOTICE" "$OUT_DIR/licenses/llvm-ndk.txt"
installed="$(find "$BUILD_DIR/vcpkg_installed" -maxdepth 1 -type d -name '*-android-mega' | head -1)"
for port in "$installed"/share/*/copyright; do
    cp "$port" "$OUT_DIR/licenses/$(basename "$(dirname "$port")").txt"
done
{
    echo "MEGA SDK $MEGA_SDK_VERSION ($MEGA_SDK_COMMIT)"
    (cd "$RECIPE_DIR/patches" && printf 'patch %s\n' *.patch)
    echo "vcpkg $VCPKG_COMMIT"
    echo "ABI $ABI, Android API $ANDROID_API, NDK $(sed -n 's/^Pkg.Revision = //p' "$ANDROID_NDK_HOME/source.properties")"
    printf 'options:'; printf ' %s' "${options[@]}"; echo
    echo "libraries:"
    VCPKG_ROOT="$VCPKG_DIR" "$VCPKG_DIR/vcpkg" list --x-install-root="$BUILD_DIR/vcpkg_installed" | sed 's/^/  /'
    echo "needed:"
    "$toolchain/llvm-readelf" --dynamic "$OUT_DIR/jni/$ABI/libmega.so" | sed -n 's/.*(NEEDED).*\[\(.*\)\]/  \1/p'
    stat -c 'size: %s bytes' "$OUT_DIR/jni/$ABI/libmega.so"
} > "$OUT_DIR/build-info.txt"
cat "$OUT_DIR/build-info.txt"
