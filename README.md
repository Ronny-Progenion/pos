# Tunes POS Scan Android App

Native Android WebView app voor handheld gebruik van de Tunes POS scan workflow.

## Features
- Start direct op de POS scan pagina.
- Fullscreen/immersive kiosk gedrag.
- Scherm blijft actief tijdens gebruik.
- Pull-to-refresh.
- Camera + bestand upload voor webformulieren.
- Alleen TunesStore links blijven in-app; externe links openen extern.

## Project
- Package: `nl.tunesstore.posscan`
- URL config: `app/build.gradle.kts` via `POS_BASE_URL`

## Build lokaal
1. Installeer Android Studio Iguana+ of command line tools.
2. Open map `android-app` in Android Studio.
3. Laat Gradle sync draaien.
4. Kies `Build > Generate Signed Bundle / APK`.
5. Maak een `AAB` voor Play Store upload.

## Play Store checklist
- Privacy policy URL toevoegen in Play Console.
- App icon en feature graphic vervangen door definitieve assets.
- Test op handheld scanner device (camera + scanner keyboard input).
- Controleer permissie-melding voor camera op eerste gebruik.

## Tip voor productie
- Maak een extra build flavor voor staging URL en productie URL.
