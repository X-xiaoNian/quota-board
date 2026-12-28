#!/usr/bin/env bash
set -euo pipefail

# Strip non-interactive early-return guard from ~/.bashrc so non-interactive
# shells sourcing ~/.bashrc via BASH_ENV pick up exported toolchain paths.
if [ -f "$HOME/.bashrc" ]; then
  sed -i '/case \$- in/,/esac/d' "$HOME/.bashrc" 2>/dev/null || true
else
  touch "$HOME/.bashrc"
fi

# 1. Install OpenJDK 17 (required by AGP 8.7.3 & project Java 17 target)
if [ ! -d /usr/lib/jvm/java-17-openjdk-amd64 ]; then
  sudo DEBIAN_FRONTEND=noninteractive apt-get update -qq
  sudo DEBIAN_FRONTEND=noninteractive apt-get install -y -qq openjdk-17-jdk-headless unzip
fi

# 2. Install Gradle 8.10.2 (matches build.ps1 and AGP 8.7.3 requirement >= 8.9)
GRADLE_VERSION="8.10.2"
GRADLE_DIR="$HOME/.local/gradle-${GRADLE_VERSION}"
if [ ! -x "${GRADLE_DIR}/bin/gradle" ]; then
  mkdir -p "$HOME/.local"
  TMP_ZIP="$(mktemp /tmp/gradle-${GRADLE_VERSION}.XXXXXX.zip)"
  trap 'rm -f "$TMP_ZIP"' EXIT
  curl -fsSL "https://services.gradle.org/distributions/gradle-${GRADLE_VERSION}-bin.zip" -o "$TMP_ZIP"
  unzip -q -o "$TMP_ZIP" -d "$HOME/.local"
  rm -f "$TMP_ZIP"
  trap - EXIT
fi

# 3. Persist environment variables idempotently in ~/.bashrc
append_if_missing() {
  local line="$1"
  grep -qxF "$line" "$HOME/.bashrc" || echo "$line" >> "$HOME/.bashrc"
}

append_if_missing 'export JAVA_HOME=/usr/lib/jvm/java-17-openjdk-amd64'
append_if_missing 'export ANDROID_HOME=/opt/android-sdk'
append_if_missing 'export ANDROID_SDK_ROOT=/opt/android-sdk'
append_if_missing 'export PATH="$HOME/.local/gradle-8.10.2/bin:$JAVA_HOME/bin:$ANDROID_HOME/cmdline-tools/latest/bin:$ANDROID_HOME/platform-tools:$PATH"'

# 4. Route Maven Central via Google's GCS mirror to avoid HTTP 429 rate-limits on cloud VMs
mkdir -p "$HOME/.gradle/init.d"
cat <<'EOF' > "$HOME/.gradle/init.d/maven-central-mirror.gradle"
def mirrorUri = URI.create("https://maven-central.storage-download.googleapis.com/maven2/")

beforeSettings { settings ->
    settings.pluginManagement.repositories.all { repo ->
        if (repo instanceof MavenArtifactRepository && repo.url.toString().startsWith("https://repo.maven.apache.org/maven2")) {
            repo.url = mirrorUri
        }
    }
    settings.dependencyResolutionManagement.repositories.all { repo ->
        if (repo instanceof MavenArtifactRepository && repo.url.toString().startsWith("https://repo.maven.apache.org/maven2")) {
            repo.url = mirrorUri
        }
    }
}

allprojects {
    buildscript {
        repositories.all { repo ->
            if (repo instanceof MavenArtifactRepository && repo.url.toString().startsWith("https://repo.maven.apache.org/maven2")) {
                repo.url = mirrorUri
            }
        }
    }
    repositories.all { repo ->
        if (repo instanceof MavenArtifactRepository && repo.url.toString().startsWith("https://repo.maven.apache.org/maven2")) {
            repo.url = mirrorUri
        }
    }
}
EOF

# 5. Verify toolchain in current shell
export JAVA_HOME=/usr/lib/jvm/java-17-openjdk-amd64
export ANDROID_HOME=/opt/android-sdk
export ANDROID_SDK_ROOT=/opt/android-sdk
export PATH="$HOME/.local/gradle-8.10.2/bin:$JAVA_HOME/bin:$ANDROID_HOME/cmdline-tools/latest/bin:$ANDROID_HOME/platform-tools:$PATH"

java -version
gradle --version
