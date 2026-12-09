# Changelog

Tutte le modifiche rilevanti al progetto **Portafoglio** saranno documentate in questo file.

Il formato è basato su [Keep a Changelog](https://keepachangelog.com/it/1.1.0/) e il progetto aderisce al [Semantic Versioning](https://semver.org/lang/it/).

## [Unreleased]

### Added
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
