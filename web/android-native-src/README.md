# meDiary-Widgets — native Android-Quuelldateien

Dieses Verzeichnis enthält die nativen Quellen für die 1×1-Home-Screen-Widgets
von meDiary. **Ein Widget gehört genau einer Substanz.** Ein Tipp öffnet einen
Dialog mit Datum und Uhrzeit (beides auf „jetzt" voreingestellt) und der
Dosierung (aus DEFAULTS.md voreingestellt, frei editierbar). Erst „Speichern"
legt die Einnahme per `POST /api/intakes` an; ein Toast zeigt das Ergebnis.

**Wichtig:** Diese Dateien werden NICHT direkt von Capacitor verwendet.
Capacitor weiß nichts von einem Android-Widget — der Capacitor-Scaffold
besteht nur aus `MainActivity.java` und dem WebView-Setup. Die
Widget-Klassen müssen in `web/android/app/src/main/` ergänzt werden,
**nachdem** `cap add android` ausgeführt wurde.

## Was hier liegt

| Pfad | Zweck |
|---|---|
| `app/src/main/java/app/mediary/widget/IntakeDraft.kt` | Reine Logik: Zeitstempel, Request-Body, Substanz-Liste (ohne Android-Typen, unit-testbar) |
| `app/src/main/java/app/mediary/widget/ApiClient.kt` | OkHttp-Wrapper (POST /api/intakes, GET /api/substances) |
| `app/src/main/java/app/mediary/widget/SampleWidgetPrefs.kt` | SharedPreferences-Schema (eine Bindung pro Widget-ID) |
| `app/src/main/java/app/mediary/widget/SampleWidgetProvider.kt` | AppWidgetProvider (RemoteViews + Tap-PendingIntent auf den Dialog) |
| `app/src/main/java/app/mediary/widget/SampleWidgetConfigActivity.kt` | Konfigurations-Dialog beim Platzieren (Substanz wählen) |
| `app/src/main/java/app/mediary/widget/IntakeDialogActivity.kt` | Dialog beim Tipp: Datum, Uhrzeit, Dosierung, Speichern |
| `app/src/main/java/app/mediary/widget/FastWidgetProvider.kt` | AppWidgetProvider der Fast-Widgets (Klick → Broadcast) |
| `app/src/main/java/app/mediary/widget/FastWidgetReceiver.kt` | Ein Klick: `POST /api/intakes` mit der festen Dosis, Toast, Kachel aktualisieren |
| `app/src/main/java/app/mediary/widget/FastWidgetConfigActivity.kt` | Konfiguration: Substanz + Dosis pro Klick |
| `app/src/main/java/app/mediary/widget/FastWidgetPrefs.kt` | Bindungen der Fast-Widgets (`mediary_fast_widgets`) |
| `app/src/main/java/app/mediary/bridge/WidgetBridgePlugin.kt` | Capacitor-Plugin, das die API-URL aus dem WebView in die Prefs spiegelt |
| `app/src/main/java/app/mediary/bridge/EffectCheckinsPlugin.kt` | Capacitor-Plugin `EffectCheckins`: Alarme der Wirkungs-Checks, Benachrichtigungs-Berechtigung |
| `app/src/main/java/app/mediary/checkin/EffectCheckinSchedule.kt` | Reine Logik: wann ein `dueAt` (lokale Wanduhrzeit) fällig ist |
| `app/src/main/java/app/mediary/checkin/EffectCheckinScheduler.kt` | Ein Alarm pro offener Erinnerung (`setAndAllowWhileIdle`), Aufräumen per `sync` |
| `app/src/main/java/app/mediary/checkin/EffectCheckinAlarmReceiver.kt` | Alarm → Benachrichtigung |
| `app/src/main/java/app/mediary/checkin/EffectCheckinNotifier.kt` | Benachrichtigung mit Deep-Link `mediary://checkin/<id>` |
| `app/src/test/java/app/mediary/widget/IntakeDraftTest.kt` | JVM-Unit-Tests für `IntakeDraft` |
| `app/src/main/res/xml/sample_widget_info.xml` | AppWidgetProvider-Metadaten (1×1, Konfig-Activity) |
| `app/src/main/res/layout/widget_sample.xml` | RemoteViews-Layout (Substanzname + Dosis) |
| `app/src/main/res/layout/activity_widget_config.xml` | Config-Activity-Layout (Spinner) |
| `app/src/main/res/layout/activity_intake_dialog.xml` | Dialog-Layout (Datum, Uhrzeit, Dosierung) |
| `app/src/main/res/layout/activity_fast_widget_config.xml` | Config-Layout der Fast-Widgets (Substanz + Dosis) |
| `app/src/main/res/xml/fast_widget_info.xml` | AppWidgetProvider-Metadaten der Fast-Widgets |
| `app/src/main/res/drawable/widget_background.xml` | Rounded-Background-Form (Farbe zur Laufzeit) |
| `app/src/main/res/drawable/widget_preview.xml` | Vektor-Vorschaubild für den Widget-Picker |
| `app/src/main/res/values/strings.xml`, `values-de/strings.xml` | Widget-Strings (EN/DE) |
| `app/src/main/res/values/colors.xml` | Fallback-Farbe, wenn die Substanz keine hat |
| `manifest-fragment.xml` | Dokumentation der AndroidManifest-Einträge |
| `install.sh` | Idempotentes Kopier- + Merge-Skript |

Die Klassennamen (`SampleWidget*`) stammen aus der ersten Version und wurden
beibehalten, damit bereits gemergte Android-Projekte nicht zerbrechen.

## Ablauf

1. **Platzieren:** Home-Screen → Widgets → „meDiary" → Kachel auf den
   Home-Screen ziehen. Die Config-Activity fragt nach der Substanz
   (`GET /api/substances`, zeigt Name + Standarddosis).
2. **Tipp auf das Widget:** `IntakeDialogActivity` öffnet sich mit
   - Datum = heute, Uhrzeit = jetzt (je ein Button öffnet den System-Picker),
   - Dosierung = `defaultDose` der Substanz aus DEFAULTS.md. Der Dialog
     aktualisiert sie beim Öffnen aus der API; ist der Server nicht
     erreichbar, bleibt der zuletzt bekannte Wert stehen. Wer den Wert schon
     angefasst hat, bekommt ihn nicht mehr überschrieben.
3. **Speichern:** `POST /api/intakes` mit `{ substanceId, amount, takenAt }`.
   `takenAt` ist lokale Wanduhrzeit (`YYYY-MM-DDTHH:mm:ss`), Sekunden 00.
   Ein geleertes Dosis-Feld sendet `null` — dann greift serverseitig
   DEFAULTS.md. `Mit:`-Begleitsubstanzen werden wie in der App miterfasst.

## Install-Schritte (einmalig pro Maschine, danach Sync)

```bash
cd web
npm install
npx cap add android                 # einmalig pro Projekt (oder: npm run cap:android)
./android-native-src/install.sh     # idempotent — mehrfach laufen ok
npm run build
npm run cap:sync
cd android
ANDROID_HOME=/path/to/Android/Sdk ./gradlew :app:testDebugUnitTest :app:assembleDebug
adb install -r app/build/outputs/apk/debug/app-debug.apk
```

Das `install.sh` macht Folgendes (idempotent, auch auf einem schon gepatchten
Projekt):

1. Kopiert die Kotlin-Dateien nach `web/android/app/src/main/java/app/mediary/widget/`
   und das Bridge-Plugin nach `…/java/app/mediary/bridge/`; entfernt die
   `SampleSendReceiver.kt` der ersten Version.
2. Kopiert die XML-Ressourcen (inkl. `values-de/strings.xml`).
3. Ersetzt alle `widget_*`-Einträge in `values/strings.xml` und
   `values/colors.xml` durch die aktuellen (alte Werte werden entfernt).
4. Fügt Config-Activity, Dialog-Activity und Provider-Receiver in
   `AndroidManifest.xml` ein und entfernt die `ACTION_SEND_SAMPLE`-Action
   der ersten Version.
5. Ergänzt im Root-`build.gradle` das Kotlin-Plugin (1.9.10), in
   `app/build.gradle` das Plugin selbst, `kotlinOptions.jvmTarget = 17`
   (passend zu Capacitors Java-17) sowie OkHttp, kotlinx-coroutines und
   `org.json` für die Unit-Tests — jeweils nur, wenn noch nicht vorhanden.
6. Kopiert die Unit-Tests nach `web/android/app/src/test/java/app/mediary/widget/`.

## Fast-Widgets

Die zweite 1×1-Kachel heißt **„meDiary Fast"**: Beim Platzieren Substanz
wählen und die Dosis festlegen (vorbelegt mit dem Wert aus DEFAULTS.md, frei
editierbar; leer = der Server nimmt die Standarddosis). Jeder Klick
protokolliert genau diese Dosis mit der aktuellen Uhrzeit — **ohne Dialog**:
`FastWidgetReceiver` schickt `POST /api/intakes` mit `takenAt = jetzt`, zeigt
einen Toast und die Kachel merkt sich die Uhrzeit des letzten Klicks
(„50 mg · ✓ 18:30"). Ein Klick = ein Eintrag; die Einnahme ist eine ganz
normale und in der App wie jede andere sichtbar. Datum/Uhrzeit lassen sich
bei Fast-Widgets nachträglich nur in der App ändern — für einen anderen
Zeitpunkt oder eine andere Dosis gibt es die Dialog-Widgets.

## Wirkungs-Checks (Benachrichtigungen)

Beim Erfassen einer Einnahme kann die App eine Erinnerung planen („Wirkung
später abfragen"). Die offenen Erinnerungen holt die Web-App vom Server
(`GET /api/effect-checkins?status=pending`) und übergibt sie an das native
Plugin `EffectCheckins` (`sync`): pro Erinnerung ein Alarm
(`EffectCheckinScheduler`, `setAndAllowWhileIdle`), der zur Zeit die
Benachrichtigung zeigt (`EffectCheckinNotifier`). Ein Tipp öffnet die App mit
`mediary://checkin/<id>`; das Capacitor-`App`-Plugin meldet das als
`appUrlOpen`, und die Web-App zeigt den Fragenbogen (`EffectCheckinSheet`).
Ab Android 13 fragt `requestPermission()` nach der
Benachrichtigungs-Berechtigung; ohne sie erscheint die Erinnerung nur in der
App. `dueAt` ist lokale Wanduhrzeit; die Umrechnung steht in
`EffectCheckinSchedule` (Unit-Tests).

## JS-Bridge

Auf der Web-Seite liegt `web/src/lib/widgetBridge.ts`. Es registriert
das native Plugin `WidgetBridge` als Capacitor-Plugin und exportiert
`setApiBase(url)`. `web/src/lib/api.ts` ruft `setApiBase()` nach
jedem `getApiBase()`/`setApiBase(...)` auf, sodass die Widgets die
API-URL kennen, sobald die App einmal geöffnet wurde.

Im Browser (nicht-APK) ist `Capacitor.Plugins` undefined — die
Funktion no-op'd dann still. So funktioniert `npm run dev` ohne
Android-Emulator.

## Cloudflare Access: Browser-Anmeldung

Die WebView-Requests der App sind Cross-Origin und tragen keine Cookies — an
Cloudflare Access kommen sie so nicht vorbei. Deshalb gibt es drei native
Bausteine:

1. **`AccessAuthPlugin` (`AccessAuth`)** — „Im Browser anmelden" in den
   Einstellungen öffnet `GET <api>/api/auth/access/handoff?state=…` in einem
   Custom Tab (echter Browser, jeder Identity-Provider funktioniert). Nach dem
   Login leitet der Server auf `mediary://access-callback?token=…&exp=…&state=…`
   weiter; die laufende Activity bekommt den Intent, das Plugin prüft den
   `state`, speichert das Token (AES-GCM, Schlüssel im Android Keystore) und
   löst den wartenden Aufruf. Wird der Tab ohne Login geschlossen, lehnt der
   Aufruf mit `cancelled` ab.
2. **`MediaryHttpPlugin` (`MediaryHttp`)** — ersetzt `fetch` in der App
   (`web/src/lib/nativeHttp.ts`): Anfragen laufen nativ, bekommen das Token als
   `Cookie: CF_Authorization=…` (plus `Cf-Access-Jwt-Assertion`) und folgen
   **keinen** Redirects — ein 302 zur Access-Login-Seite wird als 401 gemeldet.
   `stream` liefert SSE zeilenweise als Events (`streamChunk`/`streamEnd`/
   `streamError`).
3. **`ApiClient`** (Widgets) hängt dasselbe Token an; ohne Token fällt er auf
   den `CF_Authorization`-Cookie aus dem WebView-CookieManager zurück. Auch er
   folgt keinen Redirects mehr.

Ohne Cloudflare Access (Server direkt erreichbar) ändert sich nichts: Es wird
kein Token gespeichert, die Anfragen laufen unauthentifiziert.

Die App-eigenen Capacitor-Plugins (`WidgetBridge`, `AccessAuth`, `MediaryHttp`)
stehen nicht in `capacitor.plugins.json` — die CLI kennt nur Pakete aus
`node_modules`. `MainActivity.kt` registriert sie deshalb selbst und ersetzt
die leere `MainActivity.java` des Scaffolds.

Voraussetzung auf Server-Seite: `GET /api/auth/access/handoff` (siehe
`server/src/routes/auth.ts`) und — wie bei jedem Access-geschützten Host —
eine Access-Application, die den Hostnamen schützt.

## Endpoint-Wahl: `POST /api/intakes` (nicht `/text`)

Pro Widget wird genau **eine** Substanz gebunden — der `/text`-Endpunkt
löst mehrzeiliges Freitext-Parsing aus, das für Single-Substance-Einträge
unnötig ist. Wichtiger: `POST /api/intakes` ist **nicht** hinter
`requireCloudflareAccess` (nur `/text` ist es). Der Server löst
`Mit:`-Begleitsubstanzen und DEFAULTS-Standarddosis genauso auf wie der
in-app `submitInstant`-Button.

## Bekannte Limitationen

- **Kein Offline-Puffer.** Ohne Verbindung zum Server zeigt der Dialog
  einen Fehler; die Einnahme wird nicht zwischengespeichert.
- **App muss einmal offen gewesen sein**, damit das Widget die
  API-Base kennt. Vorher blockiert die Config-Activity das
  Speichern mit einem Hinweis.
- **Cookie-Expiry auf WebView-Destroy.** Bei niedrigem Speicher wird
  der WebView zerstört; nach Wiederherstellung muss die App einmal
  geöffnet werden, damit der `CF_Authorization`-Cookie neu gesetzt
  ist. Lokal-Deploys (`CF_ACCESS_DISABLED=true`) sind immun.
- **Kein Undo vom Widget aus.** Der in-app `Rückgängig`-Toast
  (`QuickEntryScreen.tsx`) ist die einzige Korrektur bei einem
  Mistap. Wird der verpasst, bleibt der Eintrag stehen (löschbar
  über die Verlauf-Liste).
- **Zeitzone.** `takenAt` ist die Wanduhrzeit des Geräts; der Server
  speichert sie unverändert (er erwartet Europe/Berlin).
