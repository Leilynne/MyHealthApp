FROM eclipse-temurin:17-jdk-jammy
RUN apt-get update && apt-get install --yes --no-install-recommends \
    ca-certificates curl unzip git coreutils \
    && rm -rf /var/lib/apt/lists/*
ENV ANDROID_HOME=/opt/android-sdk \
    ANDROID_SDK_ROOT=/opt/android-sdk \
    GRADLE_USER_HOME=/gradle-cache
ENV PATH="${ANDROID_HOME}/cmdline-tools/latest/bin:${ANDROID_HOME}/platform-tools:${PATH}"
RUN curl --fail --location --retry 3 --output /tmp/sdk.zip \
      https://dl.google.com/android/repository/commandlinetools-linux-13114758_latest.zip \
    && echo '7ec965280a073311c339e571cd5de778b9975026cfcbe79f2b1cdcb1e15317ee  /tmp/sdk.zip' | sha256sum --check - \
    && mkdir -p "${ANDROID_HOME}/cmdline-tools" \
    && unzip -q /tmp/sdk.zip -d "${ANDROID_HOME}/cmdline-tools" \
    && mv "${ANDROID_HOME}/cmdline-tools/cmdline-tools" "${ANDROID_HOME}/cmdline-tools/latest" \
    && rm /tmp/sdk.zip \
    && yes | sdkmanager --licenses >/dev/null \
    && sdkmanager 'platforms;android-35' 'build-tools;34.0.0' 'platform-tools'
WORKDIR /workspace
