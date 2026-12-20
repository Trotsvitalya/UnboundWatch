# UnboundWatch

[English](README.md) · [Українська](README.uk.md) · [Español](README.es.md) · [Deutsch](README.de.md) · **Français**

Une application Android indépendante pour la Blackview X20, utilisable hors ligne. Cette version de développement recherche les appareils Bluetooth LE, affiche leurs services et demande le niveau de batterie. Elle peut aussi lire le nombre de pas sur les appareils compatibles.

**Premier essai sur une X20.** UnboundWatch a affiché le niveau de batterie et le nombre de pas d’une Blackview X20 équipée du micrologiciel `MOY-J602-2.0.0`. La précision des mesures, la reconnexion et la configuration initiale sans Iowolite restent à vérifier.

## Essayer l’application

1. Utilisez un téléphone sous Android 8.0 ou version ultérieure avec Bluetooth LE. Conservez l’appairage, arrêtez Iowolite et réveillez la montre.
2. Touchez **Rechercher ma montre**, autorisez l’accès aux appareils à proximité et sélectionnez votre X20. Sous Android 8 à 11, autorisez et activez la localisation pour la recherche.
3. Vérifiez le pourcentage et l’heure de lecture. **Actualiser** demande une nouvelle mesure. Si la caractéristique des pas est accessible, **Lire les pas (expérimental)** apparaît après la lecture de la batterie.
4. Le menu en haut à droite permet de changer de langue ou de revenir à celle du système.

L’application coupe la connexion BLE en arrière-plan. Elle conserve les mesures en mémoire vive, ne demande aucun accès à Internet et ne modifie aucun réglage de la montre. L’historique, le sommeil et la fréquence cardiaque ne sont pas encore synchronisés.

## Compilation et tests

Utilisez JDK 17, Android SDK Platform 34 et Build Tools 34.0.0. Définissez `ANDROID_HOME` ou indiquez `sdk.dir` dans `local.properties`. Le dépôt inclut Gradle Wrapper.

**Windows (PowerShell)**

```powershell
.\gradlew.bat assembleDebug testDebugUnitTest lintDebug
```

**Linux / macOS**

```sh
./gradlew assembleDebug testDebugUnitTest lintDebug
```

Le fichier APK de développement se trouve dans `app/build/outputs/apk/debug/app-debug.apk`.

[Feuille de route](ROADMAP.md) · [Protocole](docs/protocol.md) · [Tests sur la montre](docs/device-tests.md)
