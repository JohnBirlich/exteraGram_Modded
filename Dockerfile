FROM debian:bookworm-slim

ENV DEBIAN_FRONTEND=noninteractive
ENV JAVA_HOME=/usr/lib/jvm/java-17-openjdk-amd64
ENV ANDROID_HOME=/usr/local/android-sdk-linux
ENV ANDROID_CMDLINE_TOOLS_URL=https://dl.google.com/android/repository/commandlinetools-linux-11076708_latest.zip
ENV ANDROID_VERSION=36
ENV ANDROID_BUILD_TOOLS_VERSION=36.0.0
ENV ANDROID_NDK_VERSION=29.0.14206865
ENV ANDROID_NDK_HOME=${ANDROID_HOME}/ndk/${ANDROID_NDK_VERSION}
ENV PATH=${PATH}:${ANDROID_HOME}/cmdline-tools/latest/bin:${ANDROID_HOME}/platform-tools:${ANDROID_NDK_HOME}

RUN apt-get update && apt-get install -y --no-install-recommends \
    ca-certificates \
    curl \
    git \
    openjdk-17-jdk \
    python3 \
    python3-pip \
    unzip \
    && rm -rf /var/lib/apt/lists/* \
    && ln -sf /usr/bin/python3 /usr/bin/python3.11

RUN mkdir -p "${ANDROID_HOME}/cmdline-tools" /root/.android && \
    cd /tmp && \
    curl -fL "${ANDROID_CMDLINE_TOOLS_URL}" -o commandlinetools.zip && \
    unzip -q commandlinetools.zip && \
    mv cmdline-tools "${ANDROID_HOME}/cmdline-tools/latest" && \
    rm commandlinetools.zip

RUN yes | sdkmanager --sdk_root="${ANDROID_HOME}" --licenses && \
    sdkmanager --sdk_root="${ANDROID_HOME}" \
        "build-tools;${ANDROID_BUILD_TOOLS_VERSION}" \
        "platforms;android-${ANDROID_VERSION}" \
        "platform-tools" \
        "ndk;${ANDROID_NDK_VERSION}"

WORKDIR /home/source

CMD mkdir -p /home/source/TMessagesProj/build/outputs/apk /home/gradle && \
    tar -C /home/source \
        --exclude=./.git --exclude=.cxx --exclude=build --exclude=.gradle --exclude=./local.properties \
        -cf - . | tar -C /home/gradle -xf - && \
    cd /home/gradle && \
    chmod +x ./gradlew && \
    ./gradlew assembleLiteAndFullAfatRelease --no-daemon --stacktrace && \
    cp -R /home/gradle/TMessagesProj/build/outputs/apk/. /home/source/TMessagesProj/build/outputs/apk/
