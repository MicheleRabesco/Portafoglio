# Portafoglio

App Android per la gestione delle finanze personali (Jetpack Compose, Room, Material 3) con auto-sync da notifiche bancarie, collegamento Open Banking PSD2 (GoCardless), import/export CSV e backup JSON.

## Versioning

Il progetto segue il [Semantic Versioning](https://semver.org/lang/it/) (`MAJOR.MINOR.PATCH`) e il formato [Keep a Changelog](https://keepachangelog.com/it/1.1.0/).

La sorgente unica della versione è [version.properties](version.properties), letta automaticamente da [app/build.gradle.kts](app/build.gradle.kts) ed esposta in app tramite `BuildConfig.VERSION_NAME` e `BuildConfig.VERSION_CODE` (visibile in **Banche & Impostazioni**).

### Comandi disponibili

Con **PowerShell** (Windows):
```powershell
# Mostra la versione corrente
.\scripts\version.ps1 -Action status

# Incrementa patch / minor / major (aggiorna version.properties e CHANGELOG.md)
.\scripts\version.ps1 -Action bump -Part patch
.\scripts\version.ps1 -Action bump -Part minor -Commit -Tag
```

Con **Gradle** (definiti in [gradle/versioning.gradle.kts](gradle/versioning.gradle.kts)):
```powershell
gradle printVersion
gradle bumpPatch
gradle bumpMinor
gradle bumpMajor
```

### Release automatica

Il workflow [release.yml](.github/workflows/release.yml) viene eseguito automaticamente al push di un tag `v*.*.*` (`git push origin main --tags`), esegue i test unitari, compila l'APK e pubblica la GitHub Release.
