# Changelog

Tutte le modifiche rilevanti al progetto **Portafoglio** saranno documentate in questo file.

Il formato è basato su [Keep a Changelog](https://keepachangelog.com/it/1.1.0/) e il progetto aderisce al [Semantic Versioning](https://semver.org/lang/it/).

## [Unreleased]

## [1.3.9] - 2026-12-11

### Added
- `HomeScreen`: mostrato il riepilogo mensile **Entrate / Uscite** specifico di ciascun conto direttamente dentro ogni `AccountCard`.

## [1.3.8] - 2026-12-11

### Added
- `MoreScreen` / `WalletViewModel`: aggiunto pulsante **Svuota tutti i movimenti** (con conferma) per ripulire il database prima di re-importare gli estratti conto.

## [1.3.7] - 2026-12-11

### Fixed
- `StatementImporter`: data priorità a `detectMapping(headers)` rispetto alla mappatura salvata per `accountId == 0L`, evitando che un vecchio profilo leggesse `mcc_code` (`5813`) come importo.

## [1.3.6] - 2026-12-11

### Fixed
- `StatementImporter`: rilevamento automatico di `Trade Republic` anche per i file CSV (`account_type` + `asset_class` + `counterparty_iban`).
- `WalletViewModel`: incluso il segno reale dei giroconti (`signedAmountCents`) nel calcolo del saldo attuale del conto.

## [1.3.5] - 2026-12-11

### Fixed
- `StatementImporter` / `WalletViewModel`: aggiornamento automatico del saldo attuale del conto al termine dell'importazione (da `SALDO FINALE` del PDF o dal delta dei movimenti importati).

## [1.3.4] - 2026-12-11

### Added
- `StatementImporter`: riconoscimento automatico della banca dal contenuto del file (es. `Trade Republic`, `Fineco`, `Intesa Sanpaolo`, `UniCredit`, `Revolut`, ecc.).
- `MoreScreen` / `WalletViewModel`: aggiunto dialogo di anteprima pre-import con conteggio Entrate/Uscite/Giroconti, campo modificabile **Conto di riferimento** e pulsante **Carica movimenti**.

## [1.3.3] - 2026-12-11

### Fixed
- `StatementImporter`: supporto completo per estratti conto PDF multi-riga (es. Trade Republic) con date italiane (`21 ago 2025`), estrazione importo prima del saldo e riconoscimento giroconti `RABESCO MICHELE`.

## [1.3.2] - 2026-12-11

### Fixed
- `MainActivity`: usato `ActivityResultContracts.OpenDocument()` con `androidx.fragment:fragment-ktx:1.8.5` per risolvere `IllegalArgumentException` sul selettore file.

## [1.3.1] - 2026-12-11

### Fixed
- `MoreScreen`: protetto il selettore file estratti conto con `runCatching` per evitare crash.

### Changed
- `WalletViewModel` / `MoreScreen`: aggiunta opzione **+ Auto dal file** per creare/riutilizzare automaticamente il conto dal nome del file al primo import.
- Rimossa la lettura notifiche bancarie da `AndroidManifest.xml` e `MoreScreen.kt`.

## [1.3.0] - 2026-12-11

### Changed
- Rimossa completamente l'integrazione Enable Banking (`EnableBankingClient`, UI e deep link).

### Added
- `StatementImporter`: importatore estratti conto multi-banca per **CSV**, **Excel (`.xlsx`)** e **PDF (`.pdf`)** con auto-rilevamento colonne, mappatura salvabile per conto, deduplicazione e riconoscimento automatico dei **giroconti** (`TransactionType.TRANSFER`).
- `AnalyticsScreen`: aggiunta card **Analisi Obiettiva** con tasso di risparmio, confronto spese col mese precedente ed esclusione esplicita dei giroconti tra conti.

## [1.2.10] - 2026-12-10

### Fixed
- `MainActivity` / `MoreScreen`: registrato `pemPickerLauncher` direttamente su `MainActivity` (`registerForActivityResult`) per evitare `IllegalArgumentException` di `rememberLauncherForActivityResult` in Compose.

## [1.2.9] - 2026-12-10

### Fixed
- `MoreScreen`: il fallback del selettore file `.pem` ora usa `StartActivityForResult` (`pemFallbackPicker`) invece di `startActivity`, così il file selezionato viene effettivamente ricevuto e letto.

## [1.2.8] - 2026-12-10

### Fixed
- `MoreScreen`: estrazione UUID dell'`Application ID` anche da `uri.lastPathSegment` e con match parziale su `DISPLAY_NAME`.

## [1.2.7] - 2026-12-10

### Fixed
- `MoreScreen`: auto-compilazione dell'`Application ID` dal nome del file `.pem` quando il file è nominato `<uuid>.pem` (formato standard Enable Banking).

## [1.2.6] - 2026-12-10

### Fixed
- `MoreScreen`: aggiunto fallback `ACTION_GET_CONTENT` senza `CATEGORY_OPENABLE` e dettaglio eccezione se il selettore file non si apre.

## [1.2.5] - 2026-12-10

### Fixed
- `MoreScreen`: usato `ActivityResultContracts.GetContent()` (`*/*`) per il selettore file `.pem` (allineato a `jsonFilePicker`), risolvendo il mancato avvio su alcuni dispositivi.

## [1.2.4] - 2026-12-10

### Fixed
- `AppUpdater`: aggiunto fallback su `github.com/.../releases/latest` (`Accept: application/json`) quando `api.github.com` risponde `403` per rate-limit IP.
- `MoreScreen`: sostituito `Intent.createChooser(ACTION_OPEN_DOCUMENT)` con `ActivityResultContracts.OpenDocument()` per caricare correttamente il file `.pem`.
- `MoreScreen`: reso reattivo lo stato della sessione Enable Banking attiva (`activeSessionId` / `activeInstName`) al termine del collegamento.

## [1.2.3] - 2026-12-10

### Fixed
- Aggiunto header `User-Agent` alle richieste verso `api.github.com` in `AppUpdater` per risolvere l'errore `403`.

## [1.2.2] - 2026-12-10

### Added
- Opzione **"Il browser non reindirizza? Incolla URL/codice"** in **Banche & Impostazioni** per completare il collegamento Enable Banking anche se il browser non apre automaticamente l'app.

## [1.2.1] - 2026-12-10

### Fixed
- Aggiunto pulsante **Incolla PEM** dagli appunti e chooser per il selettore file `.pem` in **Banche & Impostazioni**.

## [1.2.0] - 2026-12-10

### Added
- **Aggiornamento in-app** in **Banche & Impostazioni**: controlla l'ultima release su GitHub, scarica l'APK e avvia l'installazione direttamente dall'app.

## [1.1.4] - 2026-12-10

### Fixed
- Selettore file `.pem` con fallback `ACTION_OPEN_DOCUMENT` → `ACTION_GET_CONTENT` e messaggi espliciti se manca Application ID o chiave PEM.

## [1.1.3] - 2026-12-10

### Fixed
- Risolto il crash all'apertura del selettore file per `.pem` e `.json` passando a `ActivityResultContracts.GetContent()` con gestione errori.

## [1.1.2] - 2026-12-10

### Fixed
- Aggiornato il Redirect URL di Enable Banking a `https://portafoglio.app/callback` (con supporto intent-filter HTTPS in `AndroidManifest.xml`) poiché Enable Banking non accetta schemi custom.

## [1.1.1] - 2026-12-10

### Fixed
- **Backup JSON** ed **Esporta CSV** ora creano e salvano realmente i file `.json` / `.csv` tramite il selettore file di sistema (`CreateDocument`) invece di `ACTION_SEND`.

## [1.1.0] - 2026-12-10

### Changed
- Sostituita l'integrazione GoCardless con **Enable Banking PSD2** (gratuito in Restricted Production Mode per uso personale) con autenticazione JWT RS256 e caricamento chiave `.pem`.

## [1.0.1] - 2026-12-10

### Added
- Supporto alla firma persistente degli APK tramite secrets GitHub (`ANDROID_KEYSTORE_BASE64`) per consentire aggiornamenti in-place senza perdita dati.
- Pubblicazione automatica dell'APK ad ogni push su `main` come artifact CI e pre-release `latest`.
- Blocco app con biometria/PIN, ripristino backup JSON, `WorkManager` per pagamenti pianificati, persistenza preferenze con `DataStore`, trend 6 mesi e deduplicazione notifiche.

### Fixed
- Arrotondamento preciso dei centesimi, calcolo budget settimanali, intestazione data a cavallo d'anno e delimitatore import CSV.

### Added
- Sicurezza: cifratura delle credenziali GoCardless con `EncryptedSharedPreferences` (`androidx.security:security-crypto`) e disabilitazione del backup automatico in `AndroidManifest.xml`.
- Deep link `portafoglio://callback` su `MainActivity` per riaprire automaticamente l'app e sincronizzare dopo il consenso bancario GoCardless.
- Esportazione dello schema Room (`exportSchema = true` in `app/schemas`) per gestire le migrazioni future.
- Ottimizzazione release con R8 (`isMinifyEnabled = true`, `isShrinkResources = true`) e regole in `proguard-rules.pro`.
- Workflow CI `.github/workflows/ci.yml` (test unitari e lint su push/PR) e nuovi test unitari in `BankNotificationParserTest`.
- Gestione centralizzata del versioning in `version.properties` (`VERSION_MAJOR`, `VERSION_MINOR`, `VERSION_PATCH`, `VERSION_CODE`).
- Task Gradle di versioning in `gradle/versioning.gradle.kts` (`printVersion`, `bumpPatch`, `bumpMinor`, `bumpMajor`).
- Visualizzazione della versione dell'app (`BuildConfig.VERSION_NAME` e `BuildConfig.VERSION_CODE`) nella schermata Impostazioni.

## [1.0.0] - 2026-12-09

### Added
- Prima release dell'app Android **Portafoglio** (Jetpack Compose, Room, Material 3).
- Gestione conti, movimenti, categorie personalizzabili e pianificazione budget.
- Auto-sync delle transazioni tramite listener delle notifiche bancarie.
- Integrazione Open Banking PSD2 tramite GoCardless.
- Esportazione CSV, backup JSON e importazione movimenti da CSV.
