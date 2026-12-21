# UnboundWatch

[English](README.md) · [Українська](README.uk.md) · [Español](README.es.md) · [Deutsch](README.de.md) · **Français** · [Polski](README.pl.md)

Une application Android indépendante pour la **Blackview X20**. Connectez la montre en Bluetooth, consultez la batterie, l’activité et le sommeil, puis installez des cadrans. La synchronisation et l’historique local fonctionnent sans compte.

[**Télécharger l’APK**](https://github.com/Trotsvitalya/UnboundWatch/releases/download/v0.3.17-dev/UnboundWatch-0.3.17-dev.apk) · [Version 0.3.17](https://github.com/Trotsvitalya/UnboundWatch/releases/tag/v0.3.17-dev) · [Aperçus des écrans](docs/screenshots/README.md) · [Historique des versions](CHANGELOG.md)

## Fonctionnalités

- Batterie, pas, dernière synchronisation, reconnexion automatique, mode en arrière-plan et widget Android.
- Graphiques par jour, semaine, mois et année avec échelle, maximum et moyenne. Réglez les objectifs de pas et de calories dans **Plus → Objectif quotidien**.
- Écran de sommeil dédié avec historique des nuits. Touchez une phase pour afficher son heure et sa durée.
- Catalogue MoYoung, fichiers BIN locaux et studio de cadrans photo. Une image d’un GIF peut servir de fond.
- Notifications sélectionnées, météo, commandes multimédias, appareil photo, configuration des appels Bluetooth dans Android et marches GPS avec export GPX.

## Installation

1. Téléchargez l’APK dans **Assets**. Il faut Android 8 ou version ultérieure et Bluetooth Low Energy.
2. Conservez l’association existante, fermez l’autre application compagnon et ouvrez **Accueil → Trouver ma montre**. Sur Android 8–11, activez les services de localisation pour la recherche.
3. Sélectionnez la X20 et vérifiez la batterie et les pas. L’onglet Montre permet d’activer les commandes compatibles et d’installer les cadrans.

La lecture de la batterie et des pas ainsi que l’installation d’un cadran du catalogue et d’un cadran photo ont été testées sur une X20 avec `MOY-J602-2.0.0`. Les autres révisions et la première association nécessitent des tests supplémentaires.

## Compilation et tests

Utilisez le JDK 17, Android SDK Platform 34 et Build Tools 34.0.0. Configurez `ANDROID_HOME` ou `sdk.dir` dans `local.properties`. L’APK est généré dans `app/build/outputs/apk/debug/app-debug.apk`.

```powershell
.\gradlew.bat assembleDebug testDebugUnitTest lintDebug
```

```sh
./gradlew assembleDebug testDebugUnitTest lintDebug
```

[Guide d’installation](docs/installation.md) · [Données et autorisations](docs/privacy.md) · [Feuille de route](ROADMAP.md) · [Tests sur la montre](docs/device-tests.md) · [Contribuer](CONTRIBUTING.md) · [Signaler un problème](https://github.com/Trotsvitalya/UnboundWatch/issues/new/choose)
