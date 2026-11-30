#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")"
: "${ANDROID_JAR:?Set ANDROID_JAR to Android SDK 37 android.jar}"
: "${ANDROID_BUILD_TOOLS:?Set ANDROID_BUILD_TOOLS to Android SDK build-tools 37.0.0}"
: "${KOTLIN_HOME:?Set KOTLIN_HOME to the standalone Kotlin compiler directory (2.2.21)}"
: "${CLOCK_STORE_PASS:?Export CLOCK_STORE_PASS for this locally signed APK}"
export CLOCK_STORE_PASS
main=app/src/main
out=build
bt="$ANDROID_BUILD_TOOLS"
rm -rf "$out"
mkdir -p "$out/dex"
"$bt/aapt2" compile --dir "$main/res" -o "$out/res.zip"
python3 pack-audio.py "$main/assets" "$out/assets"
"$bt/aapt2" link -I "$ANDROID_JAR" --manifest "$main/AndroidManifest.xml" -A "$out/assets" -0 mp3 -0 ogg -0 wav -0 m4a -o "$out/unsigned.apk" "$out/res.zip"
"$KOTLIN_HOME/bin/kotlinc" "$main/java" -jvm-target 1.8 -classpath "$ANDROID_JAR" -d "$out/app.jar"
cat > "$out/keep.pro" <<'END'
-keep public class com.abrothers.islamicprime.QuranActivity { public <init>(); }
-keep public class com.abrothers.islamicprime.DuasActivity { public <init>(); }
-keep public class com.abrothers.islamicprime.KalmaActivity { public <init>(); }
-keep public class com.abrothers.islamicprime.ClockActivity { public <init>(); }
-keep public class com.abrothers.islamicprime.AzkarActivity { public <init>(); }
-keep public class com.abrothers.islamicprime.QiblaActivity { public <init>(); }
-keep public class com.abrothers.islamicprime.MainActivity { public <init>(); }
-keep public class com.abrothers.islamicprime.PrayerActivity { public <init>(); }
-keep public class com.abrothers.islamicprime.PrayerReceiver { public <init>(); }
-keep public class com.abrothers.islamicprime.ClockApp { public <init>(); }
-keep public class com.abrothers.islamicprime.AzanService { public <init>(); }
-keep public class com.abrothers.islamicprime.RecoveryJob { public <init>(); }
-keep public class com.abrothers.islamicprime.AnnouncementReceiver { public <init>(); }
-keep public class com.abrothers.islamicprime.MaintenanceReceiver { public <init>(); }
# Keep dead-code shrinking, but do not rewrite app control flow or rename symbols.
-dontoptimize
-keepattributes SourceFile,LineNumberTable,InnerClasses,EnclosingMethod,Signature
-dontwarn org.jetbrains.annotations.**
END
java -cp "$bt/lib/d8.jar" com.android.tools.r8.R8 --release --min-api 29 --lib "$ANDROID_JAR" --pg-conf "$out/keep.pro" --output "$out/dex" "$out/app.jar" "$KOTLIN_HOME/lib/kotlin-stdlib.jar"
zip -q -j "$out/unsigned.apk" "$out/dex"/classes*.dex
"$bt/zipalign" -f 4 "$out/unsigned.apk" "$out/aligned.apk"
key="${CLOCK_KEYSTORE:-talking-clock-signing.p12}"
if [[ ! -f "$key" ]]; then
    keytool -genkeypair -alias talkingclock -keyalg RSA -keysize 3072 -validity 10000 -storetype PKCS12 -keystore "$key" -storepass:env CLOCK_STORE_PASS -dname 'CN=Talking Clock App' -noprompt
fi
"$bt/apksigner" sign --ks "$key" --ks-key-alias talkingclock --ks-pass env:CLOCK_STORE_PASS --out "$out/Islamic-Prime.apk" "$out/aligned.apk"
"$bt/apksigner" verify --verbose "$out/Islamic-Prime.apk"
