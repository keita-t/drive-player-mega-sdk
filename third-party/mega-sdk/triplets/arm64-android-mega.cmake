# The SDK's own triplet, without the debug build of every library beside the one that is linked.
include("$ENV{MEGA_SDK_SOURCE}/cmake/vcpkg_overlay_triplets/arm64-android-mega.cmake")
set(VCPKG_BUILD_TYPE release)
# A triplet sees no more of the environment than it asks for.
set(VCPKG_ENV_PASSTHROUGH MEGA_SDK_SOURCE)
