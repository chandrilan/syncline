# fdroidserver from the Debian packages; used only by the F-Droid workflow (.github/workflows/fdroid.yml)
FROM debian:trixie-slim
RUN apt-get update \
 && apt-get install -y --no-install-recommends fdroidserver apksigner aapt default-jdk-headless \
 && rm -rf /var/lib/apt/lists/* \
 && mkdir -p /opt/android-sdk   # fdroidserver insists on the folder, it needs no SDK here
WORKDIR /data
ENV HOME=/tmp ANDROID_HOME=/opt/android-sdk
ENTRYPOINT ["fdroid"]
