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
4. Kies build variant:
	- `productionDebug` (aanbevolen voor dagelijks testen) of `productionRelease` voor `https://www.tunesstore.nl/pos-scan/`
	- `stagingDebug` of `stagingRelease` voor `https://www.tunesstore.nl/pos-scan/`
5. Voor Play Store upload: `Build > Generate Signed Bundle / APK` en gebruik `productionRelease`.

## Snelle test op scanner (aanbevolen)
1. Verbind scanner via USB en zet `USB debugging` aan.
2. In Android Studio: open `Build Variants` en kies `productionDebug` voor module `app`.
3. Klik `Run 'app'` en kies je scanner device.
4. Controleer na opstarten:
	- POS pagina opent op `https://www.tunesstore.nl/pos-scan/`
	- camera permissie verschijnt alleen bij camera gebruik
	- barcode scan input komt direct in het actieve veld
5. Bij een oude app op het device: verwijder de app en run opnieuw.

## Build via CLI
- Debug staging APK: `./gradlew :app:assembleStagingDebug`
- Debug productie APK: `./gradlew :app:assembleProductionDebug`
- Productie AAB: `./gradlew :app:bundleProductionRelease`

## Play Store checklist
- Privacy policy URL toevoegen in Play Console.
- App icon en feature graphic vervangen door definitieve assets.
- Test op handheld scanner device (camera + scanner keyboard input).
- Controleer permissie-melding voor camera op eerste gebruik.

## Tip
- Gebruik `productionDebug` voor dagelijkse tests op scanner hardware.
