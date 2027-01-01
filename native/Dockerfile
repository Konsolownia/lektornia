# docker build -t chiaki-android-build .   (accepts the Android SDK licences)
FROM ubuntu:24.04
RUN apt-get update && DEBIAN_FRONTEND=noninteractive apt-get install -y --no-install-recommends \
    openjdk-17-jdk-headless git curl unzip ca-certificates perl make gcc g++ patch pkg-config \
    python3 python3-protobuf python3-setuptools protobuf-compiler && rm -rf /var/lib/apt/lists/*
ENV ANDROID_HOME=/sdk ANDROID_SDK_ROOT=/sdk
RUN mkdir -p /sdk/cmdline-tools && curl -fsSL -o /tmp/c.zip https://dl.google.com/android/repository/commandlinetools-linux-11076708_latest.zip \
    && unzip -q /tmp/c.zip -d /tmp/c && mv /tmp/c/cmdline-tools /sdk/cmdline-tools/latest && rm /tmp/c.zip
RUN yes | /sdk/cmdline-tools/latest/bin/sdkmanager --licenses > /dev/null \
    && /sdk/cmdline-tools/latest/bin/sdkmanager --install "platforms;android-35" "build-tools;34.0.0" "cmake;3.22.1" "ndk;28.2.13676358" > /dev/null
