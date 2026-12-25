# What the MEGA SDK is built in: the packages and the NDK of the SDK's own recipe for Android
# (dockerfile/android-cross-build.dockerfile of its source), without the ones only MEGA's own servers need.
#
# The base image is fixed by its digest and the NDK by its hash. Ubuntu's packages are the ones of the day the image is
# made: they are tools of the build, and nothing of them is linked into what it makes.
FROM ubuntu:24.04@sha256:541f4bc68ba6724c7bbf055e3f8e9fd1be134f690a5521a22e7904249ed82f09

RUN apt-get --quiet=2 update && DEBIAN_FRONTEND=noninteractive apt-get --quiet=2 install --no-install-recommends \
        autoconf autoconf-archive automake build-essential ca-certificates cmake curl git libtool-bin linux-libc-dev \
        nasm ninja-build openjdk-21-jdk-headless pkg-config python3 swig unzip zip \
    && rm -rf /var/lib/apt/lists/*

RUN curl --fail --silent --show-error --location --output /tmp/ndk.zip \
        https://dl.google.com/android/repository/android-ndk-r27b-linux.zip \
    && echo '6fc476b2e57d7c01ac0c95817746b927035b9749  /tmp/ndk.zip' | sha1sum --check --status \
    && unzip -q /tmp/ndk.zip -d /opt && rm /tmp/ndk.zip
ENV ANDROID_NDK_HOME=/opt/android-ndk-r27b
