
name: Build Signed Release APK

on:
  push:
    branches: [ main ]
  workflow_dispatch:

permissions:
  contents: read

jobs:
  build-release:
    runs-on: ubuntu-latest

    steps:
      # 1. Checkout source
      - name: Checkout repository
        uses: actions/checkout@v7

      # 2. Setup Java 17
      - name: Set up JDK 17
        uses: actions/setup-java@v6
        with:
          distribution: temurin
          java-version: '17'
          cache: gradle

      # 3. Setup Gradle 8.9
      - name: Set up Gradle
        run: |
          if [ -f "./gradlew" ]; then
            chmod +x gradlew
            echo "GRADLE_CMD=./gradlew" >> "$GITHUB_ENV"
            echo "Using repository Gradle wrapper"
          else
            echo "gradlew not found - downloading Gradle 8.9..."

            curl -fsSL \
              https://services.gradle.org/distributions/gradle-8.9-bin.zip \
              -o "${RUNNER_TEMP}/gradle-8.9-bin.zip"

            unzip -q "${RUNNER_TEMP}/gradle-8.9-bin.zip" \
              -d "${RUNNER_TEMP}"

            chmod +x "${RUNNER_TEMP}/gradle-8.9/bin/gradle"

            echo "GRADLE_CMD=${RUNNER_TEMP}/gradle-8.9/bin/gradle" \
              >> "$GITHUB_ENV"

            "${RUNNER_TEMP}/gradle-8.9/bin/gradle" --version
          fi

      # 4. Check required GitHub secrets
      - name: Verify signing secrets
        env:
          RELEASE_KEYSTORE_BASE64: ${{ secrets.RELEASE_KEYSTORE_BASE64 }}
          KEYSTORE_PASSWORD: ${{ secrets.KEYSTORE_PASSWORD }}
          KEY_ALIAS: ${{ secrets.KEY_ALIAS }}
          KEY_PASSWORD: ${{ secrets.KEY_PASSWORD }}
        run: |
          set -euo pipefail

          for var in \
            RELEASE_KEYSTORE_BASE64 \
            KEYSTORE_PASSWORD \
            KEY_ALIAS \
            KEY_PASSWORD
          do
            if [ -z "${!var}" ]; then
              echo "::error::GitHub secret $var is missing or empty"
              exit 1
            fi
          done

          echo "All required signing secrets are present."

      # 5. Decode keystore
      - name: Decode release keystore
        env:
          RELEASE_KEYSTORE_BASE64: ${{ secrets.RELEASE_KEYSTORE_BASE64 }}
        run: |
          set -euo pipefail

          KEYSTORE="${RUNNER_TEMP}/release.jks"

          printf '%s' "$RELEASE_KEYSTORE_BASE64" \
            | tr -d '[:space:]' \
            | base64 --decode > "$KEYSTORE"

          if [ ! -s "$KEYSTORE" ]; then
            echo "::error::Decoded keystore is empty"
            exit 1
          fi

          echo "Keystore decoded successfully."
          echo "Keystore size: $(stat -c%s "$KEYSTORE") bytes"

      # 6. Validate keystore password and alias
      - name: Validate keystore and signing alias
        env:
          KEYSTORE_PASSWORD: ${{ secrets.KEYSTORE_PASSWORD }}
          KEY_ALIAS: ${{ secrets.KEY_ALIAS }}
        run: |
          set -euo pipefail

          KEYSTORE="${RUNNER_TEMP}/release.jks"

          echo "Checking keystore format, password and alias..."

          keytool -list \
            -keystore "$KEYSTORE" \
            -storepass "$KEYSTORE_PASSWORD" \
            -alias "$KEY_ALIAS"

          echo "Keystore and alias validation passed."

      # 7. Build signed release APK
      - name: Build Signed Release APK
        env:
          KEYSTORE_PATH: ${{ runner.temp }}/release.jks
          KEYSTORE_PASSWORD: ${{ secrets.KEYSTORE_PASSWORD }}
          KEY_ALIAS: ${{ secrets.KEY_ALIAS }}
          KEY_PASSWORD: ${{ secrets.KEY_PASSWORD }}
        run: |
          set -euo pipefail

          "$GRADLE_CMD" assembleRelease --no-daemon

      # 8. Verify APK exists
      - name: Verify Release APK
        run: |
          set -euo pipefail

          APK_DIR="app/build/outputs/apk/release"

          if [ ! -d "$APK_DIR" ]; then
            echo "::error::Release APK directory not found"
            exit 1
          fi

          APK=$(find "$APK_DIR" -maxdepth 1 \
            -type f -name "*.apk" \
            ! -name "*-unsigned.apk" \
            | head -n 1)

          if [ -z "$APK" ]; then
            echo "::error::Signed release APK not found"
            exit 1
          fi

          echo "Release APK generated successfully:"
          ls -lh "$APK"

      # 9. Verify APK signature
      - name: Verify APK signature
        env:
          ANDROID_HOME: ${{ runner.temp }}/android-sdk
        run: |
          set -euo pipefail

          SDK="${ANDROID_HOME}"

          if [ ! -d "$SDK/build-tools" ]; then
            SDK="${ANDROID_SDK_ROOT:-$ANDROID_HOME}"
          fi

          APKSIGNER=$(find "$SDK/build-tools" \
            -name apksigner \
            -type f \
            | sort -V \
            | tail -n 1)

          if [ -z "$APKSIGNER" ]; then
            echo "::error::apksigner not found"
            exit 1
          fi

          APK=$(find app/build/outputs/apk/release \
            -maxdepth 1 \
            -type f -name "*.apk" \
            ! -name "*-unsigned.apk" \
            | head -n 1)

          "$APKSIGNER" verify --verbose "$APK"

          echo "APK signature verification passed."

      # 10. Upload APK artifact
      - name: Upload Signed Release APK
        uses: actions/upload-artifact@v7
        with:
          name: personal-music-player-release
          path: app/build/outputs/apk/release/*.apk
          if-no-files-found: error
          retention-days: 14

      # 11. Cleanup secrets from runner filesystem
      - name: Remove keystore from runner
        if: always()
        run: |
          rm -f "${RUNNER_TEMP}/release.jks"
          rm -f "${RUNNER_TEMP}/gradle-8.9-bin.zip"
