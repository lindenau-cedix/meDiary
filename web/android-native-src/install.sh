#!/usr/bin/env bash
# install.sh — merges the native meDiary widget sources from
# web/android-native-src/ into the Capacitor Android project (web/android).
#
# Prerequisites:
#   1. `npm install` in web/ has run
#   2. `npx cap add android` (or `npm run cap:android`) has run —
#      web/android/app/src/main/ exists
#   3. ANDROID_HOME is set (for the later `gradlew assembleDebug`)
#
# The script is idempotent: it can run any number of times, on a fresh
# scaffold and on one that an earlier version already patched.

set -euo pipefail

HERE="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
WEB="$(cd "$HERE/.." && pwd)"
ANDROID="$WEB/android"
ANDROID_MAIN="$ANDROID/app/src/main"

# --- Sanity checks --------------------------------------------------

if [ ! -d "$ANDROID_MAIN" ]; then
  cat <<EOF >&2
[widget-install] FEHLER: $ANDROID_MAIN existiert nicht.

Bitte zuerst die Android-Plattform anlegen:

    cd $WEB
    npm install
    npx cap add android          # oder: npm run cap:android

Danach dieses Skript erneut laufen lassen.
EOF
  exit 1
fi

MANIFEST="$ANDROID_MAIN/AndroidManifest.xml"
if [ ! -f "$MANIFEST" ]; then
  echo "[widget-install] FEHLER: $MANIFEST fehlt." >&2
  exit 1
fi

# --- 1. Kotlin sources (widget + Capacitor bridge plugin) ------------

WIDGET_SRC="$HERE/app/src/main/java/app/mediary/widget"
BRIDGE_SRC="$HERE/app/src/main/java/app/mediary/bridge"
AUTH_SRC="$HERE/app/src/main/java/app/mediary/auth"
CHECKIN_SRC="$HERE/app/src/main/java/app/mediary/checkin"
DST="$ANDROID_MAIN/java/app/mediary"

mkdir -p "$DST/widget" "$DST/bridge" "$DST/auth" "$DST/checkin"
cp "$WIDGET_SRC"/*.kt "$DST/widget/"
cp "$BRIDGE_SRC"/*.kt "$DST/bridge/"
cp "$AUTH_SRC"/*.kt "$DST/auth/"
cp "$CHECKIN_SRC"/*.kt "$DST/checkin/"
# The first version sent the intake straight from a broadcast receiver;
# the dialog replaced it.
rm -f "$DST/widget/SampleSendReceiver.kt"
# Our MainActivity registers the app's own Capacitor plugins (the scaffold's
# empty Java class does not), so it replaces the scaffold's file.
cp "$HERE/app/src/main/java/app/mediary/MainActivity.kt" "$DST/MainActivity.kt"
rm -f "$DST/MainActivity.java"
echo "[widget-install] Kotlin-Quellen kopiert"

# --- 2. XML resources -------------------------------------------------

mkdir -p "$ANDROID_MAIN/res/xml" "$ANDROID_MAIN/res/layout" \
         "$ANDROID_MAIN/res/drawable" "$ANDROID_MAIN/res/values-de"
cp "$HERE/app/src/main/res/xml/sample_widget_info.xml" "$ANDROID_MAIN/res/xml/"
cp "$HERE/app/src/main/res/xml/fast_widget_info.xml" "$ANDROID_MAIN/res/xml/"
cp "$HERE/app/src/main/res/layout/widget_sample.xml" "$ANDROID_MAIN/res/layout/"
cp "$HERE/app/src/main/res/layout/activity_widget_config.xml" "$ANDROID_MAIN/res/layout/"
cp "$HERE/app/src/main/res/layout/activity_intake_dialog.xml" "$ANDROID_MAIN/res/layout/"
cp "$HERE/app/src/main/res/layout/activity_fast_widget_config.xml" "$ANDROID_MAIN/res/layout/"
cp "$HERE/app/src/main/res/drawable/widget_background.xml" "$ANDROID_MAIN/res/drawable/"
cp "$HERE/app/src/main/res/drawable/widget_preview.xml" "$ANDROID_MAIN/res/drawable/"
# Standalone file: only widget strings, so it is copied as a whole.
cp "$HERE/app/src/main/res/values-de/strings.xml" "$ANDROID_MAIN/res/values-de/strings.xml"
echo "[widget-install] XML-Ressourcen kopiert"

# --- 3. strings.xml / colors.xml: widget_* entries replace ------------

merge_resources() {
  python3 - "$1" "$2" "$3" <<'PYEOF'
import sys, re, pathlib
src, dst, tag = sys.argv[1], sys.argv[2], sys.argv[3]
src_doc = pathlib.Path(src).read_text(encoding="utf-8")
dst_path = pathlib.Path(dst)
dst_doc = dst_path.read_text(encoding="utf-8") if dst_path.exists() else "<resources>\n</resources>\n"
pattern = re.compile(r'[ \t]*<%s\s+name="((?:widget|checkin)_[^"]+)"[^>]*>.*?</%s>[ \t]*\n?' % (tag, tag), re.S)
# Drop whatever widget_* entries the destination has (ours or from an
# earlier version), then add the current ones — so values stay in sync.
dst_doc = pattern.sub("", dst_doc)
entries, seen = [], set()
for m in pattern.finditer(src_doc):
    name = m.group(1)
    if name in seen:
        continue
    seen.add(name)
    entries.append("    " + re.sub(r"\s*\n\s*", " ", m.group(0).strip()))
if entries:
    dst_doc = dst_doc.replace("</resources>", "\n".join(entries) + "\n</resources>", 1)
dst_path.parent.mkdir(parents=True, exist_ok=True)
dst_path.write_text(dst_doc, encoding="utf-8")
print(f"[widget-install] {dst_path.parent.name}/{dst_path.name}: {len(entries)} widget_*-Einträge gesetzt")
PYEOF
}

merge_resources "$HERE/app/src/main/res/values/strings.xml" "$ANDROID_MAIN/res/values/strings.xml" string
merge_resources "$HERE/app/src/main/res/values/colors.xml" "$ANDROID_MAIN/res/values/colors.xml" color

# --- 4. AndroidManifest.xml: activities + provider receiver -----------

python3 - "$MANIFEST" <<'PYEOF'
import sys, re, pathlib
p = pathlib.Path(sys.argv[1])
doc = p.read_text(encoding="utf-8")
changed = False

# The send receiver of the first version is gone.
doc2 = re.sub(r'\n\s*<action android:name="app\.mediary\.widget\.ACTION_SEND_SAMPLE"\s*/>', '', doc)
if doc2 != doc:
    doc, changed = doc2, True

entries = [
    (
        "app.mediary.widget.SampleWidgetConfigActivity",
        """    <activity
        android:name="app.mediary.widget.SampleWidgetConfigActivity"
        android:exported="true"
        android:label="@string/widget_config_label"
        android:theme="@style/Theme.AppCompat.Light.DarkActionBar" />
""",
    ),
    (
        "app.mediary.widget.IntakeDialogActivity",
        """    <activity
        android:name="app.mediary.widget.IntakeDialogActivity"
        android:exported="false"
        android:excludeFromRecents="true"
        android:noHistory="true"
        android:label="@string/widget_dialog_label"
        android:theme="@style/Theme.AppCompat.Light.Dialog" />
""",
    ),
    (
        "app.mediary.checkin.EffectCheckinAlarmReceiver",
        """    <receiver
        android:name="app.mediary.checkin.EffectCheckinAlarmReceiver"
        android:exported="false" />
""",
    ),
    (
        "app.mediary.widget.FastWidgetConfigActivity",
        """    <activity
        android:name="app.mediary.widget.FastWidgetConfigActivity"
        android:exported="true"
        android:label="@string/widget_fast_config_label"
        android:theme="@style/Theme.AppCompat.Light.DarkActionBar" />
""",
    ),
    (
        "app.mediary.widget.FastWidgetProvider",
        """    <receiver
        android:name="app.mediary.widget.FastWidgetProvider"
        android:exported="true"
        android:label="@string/widget_fast_label">
        <intent-filter>
            <action android:name="android.appwidget.action.APPWIDGET_UPDATE" />
        </intent-filter>
        <meta-data
            android:name="android.appwidget.provider"
            android:resource="@xml/fast_widget_info" />
    </receiver>
""",
    ),
    (
        "app.mediary.widget.SampleWidgetProvider",
        """    <receiver
        android:name="app.mediary.widget.SampleWidgetProvider"
        android:exported="true"
        android:label="@string/widget_label">
        <intent-filter>
            <action android:name="android.appwidget.action.APPWIDGET_UPDATE" />
        </intent-filter>
        <meta-data
            android:name="android.appwidget.provider"
            android:resource="@xml/sample_widget_info" />
    </receiver>
""",
    ),
]
for marker, block in entries:
    if marker not in doc:
        # The scaffold nests <application>'s children at eight spaces; match it.
        indented = "".join(("    " + line if line.strip() else line) + "\n" for line in block.splitlines())
        doc = re.sub(r"\n[ \t]*</application>", "\n" + indented + "    </application>", doc, count=1)
        changed = True

# Effect check-in notifications (Android 13+ asks for the permission at runtime).
if 'android.permission.POST_NOTIFICATIONS' not in doc:
    doc = re.sub(
        r"\n([ \t]*)<application\b",
        '\n    <uses-permission android:name="android.permission.POST_NOTIFICATIONS" />\n\n\\1<application',
        doc,
        count=1,
    )
    changed = True

# The Cloudflare Access browser sign-in comes back through this deep link.
DEEP_LINK = '''        <intent-filter>
            <action android:name="android.intent.action.VIEW" />
            <category android:name="android.intent.category.DEFAULT" />
            <category android:name="android.intent.category.BROWSABLE" />
            <data android:scheme="mediary" android:host="access-callback" />
        </intent-filter>
'''
if 'android:host="access-callback"' not in doc:
    # The scaffold writes the activity name relative (".MainActivity").
    m = re.search(r'<activity\b[^>]*android:name="(?:\.|app\.mediary\.)MainActivity"[^>]*>(.*?)</activity>', doc, re.S)
    if m:
        doc = doc[:m.start(1)] + m.group(1).rstrip() + "\n" + DEEP_LINK + doc[m.end(1):]
        changed = True
    else:
        print("[widget-install] WARNUNG: MainActivity nicht gefunden — Deep-Link nicht eingefügt")

if changed:
    p.write_text(doc, encoding="utf-8")
print("[widget-install] AndroidManifest.xml: " + ("aktualisiert" if changed else "nichts zu tun"))
PYEOF

# --- 5. Gradle: Kotlin plugin, OkHttp, coroutines, org.json (tests) ----

python3 - "$ANDROID/build.gradle" "$ANDROID/app/build.gradle" <<'PYEOF'
import sys, re, pathlib
root = pathlib.Path(sys.argv[1])
app = pathlib.Path(sys.argv[2])
KOTLIN = "1.9.10"

doc = root.read_text(encoding="utf-8")
if "kotlin-gradle-plugin" not in doc:
    m = re.search(r"classpath\s+['\"]com\.android\.tools\.build:gradle:[^'\"]+['\"]", doc)
    if m:
        line_start = doc.rfind("\n", 0, m.start()) + 1
        indent = re.match(r"[ \t]*", doc[line_start:m.start()]).group(0) or "        "
        doc = doc[:m.end()] + f"\n{indent}classpath 'org.jetbrains.kotlin:kotlin-gradle-plugin:{KOTLIN}'" + doc[m.end():]
    else:
        doc = (
            "buildscript {\n"
            "    repositories { google(); mavenCentral() }\n"
            f"    dependencies {{ classpath 'org.jetbrains.kotlin:kotlin-gradle-plugin:{KOTLIN}' }}\n"
            "}\n\n" + doc
        )
    root.write_text(doc, encoding="utf-8")
    print("[widget-install] build.gradle (root): Kotlin-Plugin ergänzt")

doc = app.read_text(encoding="utf-8")
changes = []
if "org.jetbrains.kotlin.android" not in doc:
    doc = doc.replace(
        "apply plugin: 'com.android.application'",
        "apply plugin: 'com.android.application'\napply plugin: 'org.jetbrains.kotlin.android'",
        1,
    )
    changes.append("Kotlin-Plugin")
# Java compiles against 17 (capacitor.build.gradle); Kotlin has to match.
if "kotlinOptions" not in doc:
    doc = doc.replace(
        "apply plugin: 'org.jetbrains.kotlin.android'",
        "apply plugin: 'org.jetbrains.kotlin.android'\n\n"
        "android {\n    kotlinOptions {\n        jvmTarget = '17'\n    }\n}",
        1,
    )
    changes.append("kotlinOptions")
deps = [
    ("com.squareup.okhttp3:okhttp", '    implementation "com.squareup.okhttp3:okhttp:4.12.0"'),
    ("androidx.browser:browser", '    implementation "androidx.browser:browser:1.7.0"'),
    ("org.jetbrains.kotlinx:kotlinx-coroutines-android", '    implementation "org.jetbrains.kotlinx:kotlinx-coroutines-android:1.7.3"'),
    ("org.json:json", '    testImplementation "org.json:json:20240303"'),
]
insert = "".join(line + "\n" for marker, line in deps if marker not in doc)
if insert:
    if "dependencies {" in doc:
        doc = doc.replace("dependencies {", "dependencies {\n" + insert, 1)
    else:
        doc = doc.rstrip() + "\n\ndependencies {\n" + insert + "}\n"
    changes.append("Dependencies")
if changes:
    app.write_text(doc, encoding="utf-8")
    print("[widget-install] app/build.gradle: " + ", ".join(changes))
PYEOF

# --- 6. Unit tests ----------------------------------------------------

for name in widget auth checkin; do
  test_src="$HERE/app/src/test/java/app/mediary/$name"
  [ -d "$test_src" ] || continue
  test_dst="$ANDROID/app/src/test/java/app/mediary/$name"
  mkdir -p "$test_dst"
  cp "$test_src"/*.kt "$test_dst/"
done
echo "[widget-install] Unit-Tests kopiert"

cat <<'EOF'

[widget-install] Fertig. Nächste Schritte:

    cd web
    npm run build            # tsc --noEmit + vite build
    npm run cap:sync         # kopiert dist/ + Plugin-Mapping nach android/
    cd android
    ANDROID_HOME=/path/to/Sdk ./gradlew :app:testDebugUnitTest :app:assembleDebug
    adb install -r app/build/outputs/apk/debug/app-debug.apk

Auf dem Gerät: App öffnen, Server-Adresse in den Einstellungen setzen und —
wenn der Server hinter Cloudflare Access steht — dort „Im Browser anmelden".
Dann Home-Screen → Widgets → „meDiary" → 1×1-Kachel auf den Homescreen
ziehen, Substanz wählen, speichern. Ein Tipp öffnet den Dialog mit
Datum/Uhrzeit (jetzt) und Dosierung (DEFAULTS.md) — erst „Speichern" legt
die Einnahme an.
EOF
