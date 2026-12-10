# Portafoglio

App Android per la gestione delle finanze personali (Jetpack Compose, Room, Material 3) con auto-sync da notifiche bancarie, collegamento Open Banking PSD2 (Enable Banking), blocco biometrico, budget/pagamenti pianificati, import/export CSV e backup/ripristino JSON.

## Installazione

### 1. Da APK su Android (consigliato)

1. Apri la sezione **Releases** del repository GitHub e scarica il file `app-debug.apk` dell'ultima versione (o della pre-release `latest`).
2. Sul dispositivo Android (Android 8.0 / API 26 o superiore), apri il file `.apk` scaricato.
3. Se richiesto, consenti l'installazione da origini sconosciute per il browser o il file manager usato e completa l'installazione.

> **Aggiornamenti:** gli APK generati su GitHub sono firmati con un keystore persistente, quindi le versioni successive si installano direttamente sopra quella esistente **senza perdere i dati**. Per ulteriore sicurezza è comunque disponibile **Backup JSON** / **Ripristina JSON** in **Banche & Impostazioni**.

### 2. Configurazione iniziale nell'app

- **Auto-Sync Notifiche Bancarie:** in **Banche & Impostazioni** tocca **Attiva Permesso Notifiche** e abilita l'accesso per *Portafoglio*.
- **Open Banking PSD2 (Enable Banking, gratuito per uso personale):**
  1. Crea un account sviluppatore su [enablebanking.com](https://enablebanking.com/) e registra un'applicazione in modalità Production/Restricted impostando come Redirect URL `https://portafoglio.app/callback`.
  2. In **Banche & Impostazioni → Open Banking PSD2 → 1. API & Banca**, inserisci l'**Application ID** e carica la chiave privata `.pem`.
  3. Seleziona la tua banca e completa l'autorizzazione dal browser.
- **Sicurezza:** in **Banche & Impostazioni → Aspetto** puoi attivare **Blocco con Biometria / PIN**.

### 3. Compilazione da sorgente (sviluppatori)

**Requisiti:** JDK 17, Android SDK (compileSdk 35, minSdk 26), Gradle 8.7+.

```powershell
# Esegui i test unitari
gradle testDebugUnitTest --no-daemon

# Esegui Android Lint
gradle lintDebug --no-daemon

# Compila l'APK debug
gradle assembleDebug --no-daemon
```

L'APK generato si trova in `app/build/outputs/apk/debug/app-debug.apk`.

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
