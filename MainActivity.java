name: Build Elite Viewer
on:
  workflow_dispatch:
  push:
    branches: [main]
permissions:
  contents: write
jobs:
  build:
    runs-on: ubuntu-24.04
    steps:
      - uses: actions/checkout@v4
      - name: Prepare Elite Viewer 62 source
        run: |
          set -euo pipefail
          ZIP=$(ls FreeViewTV-v[0-9]*.zip | sort -V | tail -n 1)
          test -f MainActivity.java
          grep -q 'Elite Viewer 62' MainActivity.java
          cp MainActivity.java "$RUNNER_TEMP/MainActivity.java"
          unzip -o "$ZIP" -d project
          TARGET=$(find project/app/src -name MainActivity.java -print -quit)
          test -n "$TARGET"
          cp "$RUNNER_TEMP/MainActivity.java" "$TARGET"
          printf '\nandroid.useAndroidX=true\n' >> project/gradle.properties
          python3 - <<'PY'
          from pathlib import Path
          import re
          p = Path('project/app/build.gradle')
          if not p.exists(): p = Path('project/app/build.gradle.kts')
          s = p.read_text()
          s,n = re.subn(r'(versionCode\s*=?\s*)(\d+)',lambda m:m[1]+str(max(62,int(m[2])+1)),s)
          s,v = re.subn(r'(versionName\s*=?\s*)["\x27][^"\x27]+["\x27]',r'\g<1>"62.0"',s)
          if not n or not v: raise SystemExit('Version configuration missing')
          p.write_text(s)
          manifest = Path('project/app/src/main/AndroidManifest.xml')
          m = manifest.read_text()
          m,n = re.subn(r'(<application\b[^>]*?android:label\s*=\s*)"[^"]*"', r'\g<1>"Elite Viewer"', m, count=1, flags=re.S)
          if not n: raise SystemExit('Application label missing')
          manifest.write_text(m)
          PY
      - uses: actions/setup-java@v4
        with:
          distribution: temurin
          java-version: '17'
      - name: Check Android SDK
        run: test -d "$ANDROID_HOME/platforms/android-35"
      - uses: gradle/actions/setup-gradle@v4
        with:
          gradle-version: '8.9'
      - name: Build APK
        run: gradle -p project assembleDebug
      - name: Permanent APK signing
        env:
          SIGNING_BUNDLE: ${{ secrets.FREEVIEW_SIGNING }}
        run: |
          set -euo pipefail
          test -n "$SIGNING_BUNDLE"
          export SIGNING_PASSWORD="$(printf '%s\n' "$SIGNING_BUNDLE" | head -n 1 | tr -d '\r')"
          echo "::add-mask::$SIGNING_PASSWORD"
          KEY="$RUNNER_TEMP/freeview-signing.p12"
          trap 'rm -f "$KEY"' EXIT
          printf '%s\n' "$SIGNING_BUNDLE" | tail -n +2 | tr -d '\r\n ' | base64 -d > "$KEY"
          APK_SIGNER=$(find "$ANDROID_HOME/build-tools" -name apksigner | sort -V | tail -n 1)
          "$APK_SIGNER" sign --ks "$KEY" --ks-key-alias freeview --ks-pass env:SIGNING_PASSWORD --out FreeViewTV.apk project/app/build/outputs/apk/debug/app-debug.apk
          "$APK_SIGNER" verify FreeViewTV.apk
      - name: Verify APK version
        run: |
          AAPT=$(find "$ANDROID_HOME/build-tools" -name aapt | sort -V | tail -n 1)
          "$AAPT" dump badging FreeViewTV.apk > apk-info.txt
          grep "versionName='62.0'" apk-info.txt
      - uses: actions/upload-artifact@v4
        with:
          name: FreeViewTV-v62
          path: FreeViewTV.apk
      - uses: softprops/action-gh-release@v2
        with:
          tag_name: v62
          name: Elite Viewer 62
          files: FreeViewTV.apk
          make_latest: true
        env:
          GITHUB_TOKEN: ${{ secrets.GITHUB_TOKEN }}
