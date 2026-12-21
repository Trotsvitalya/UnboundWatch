# UnboundWatch

[English](README.md) · [Українська](README.uk.md) · [Español](README.es.md) · [Deutsch](README.de.md) · **Français** · [Polski](README.pl.md)

**Précaution pour la version 0.3.1** — Une X20 a redémarré après réception de la météo et de notifications. Si cela vous arrive, laissez ces deux fonctions désactivées. Chaque connexion commence en lecture seule. Le transfert exige une connexion compatible et la taille maximale des messages communiquée par la montre.

Dans la version **0.3.2**, l’onglet **Montre** permet de mémoriser l’autorisation des commandes et de maintenir la connexion en arrière-plan. Ouvrez **Montre → Appareil photo**, gardez l’aperçu ouvert et appuyez sur le déclencheur de la X20. Activez la reprise du transfert dans **Alertes**.

Dans la version **0.3.3**, **Montre → Météo** propose un intervalle de 30, 60 ou 180 minutes. Les alertes disposent de règles par application et d’heures silencieuses. L’accueil affiche l’état de la connexion. L’appareil photo propose un retardateur de 3 ou 10 secondes. Les marches restent sur le téléphone et peuvent être exportées en GPX depuis **Santé**.

Dans la version **0.3.4**, **Montre → Cadrans** permet de lire les emplacements installés et de vérifier le cadran actif après un changement. On peut aussi ouvrir des aperçus locaux et examiner les en-têtes BIN. Voir les [notes sur les cadrans X20](docs/watch-faces.md).

Dans la version **0.3.5**, un fichier BIN local peut être installé sur une variante X20 compatible avec la plateforme JieLi. Connectez la montre puis ouvrez **Montre → Cadrans → Fichiers de cadran locaux**. L’application vérifie la variante, le modèle et la taille des blocs avant le transfert. Voir les [notes de compatibilité](docs/watch-faces.md).

La version **0.3.6** rétablit les catégories et les aperçus du catalogue MoYoung actuel pour la X20.

Dans la version **0.3.7**, vous pouvez choisir un cadran MoYoung, télécharger son BIN dans l’application et l’installer après vérification de la compatibilité.

La version **0.3.8** gère les X20 qui renvoient la taille de bloc dès la première vérification. La montre doit encore confirmer son modèle de cadran avant le transfert du BIN.

La version **0.3.9** lit les modèles JieLi et la taille maximale des paquets lorsque l’ancienne requête renvoie une réponse vide.

La version **0.3.10** reprend l’intervalle de 20 ms d’Iowofit entre les fragments et indique pourquoi le transfert du cadran s’arrête.

La version **0.3.11** ajoute une frise des phases dans **Santé → Sommeil**. Touchez une phase pour voir son horaire et sa durée, ou parcourez les nuits synchronisées. Elle corrige aussi l’ordre des octets de la somme de contrôle envoyée par le X20 de révision `JLQFNIPC1.0` lors de l’installation d’un cadran.

La version **0.3.12** demande jusqu’à six nuits précédentes à la montre et affiche le détail des phases du sommeil et des mesures. Dans **Santé**, lisez l’intervalle de la montre pour régler les mesures programmées du pouls ou de la SpO₂ si elle les prend en charge. Synchronisez les mesures enregistrées pour les voir dans les graphiques.

La version **0.3.13** affiche les mesures et les intervalles de sommeil directement sur le repère sélectionné. Sur la révision JieLi du X20 signalée, l’installation depuis le catalogue envoie l’identifiant du cadran après le contrôle CRC, active son emplacement et relit les deux valeurs.

La version **0.3.14** ajoute dans **Montre → Cadrans** un éditeur avec aperçu rond, couleur et position de l’heure et deux champs facultatifs. L’application vérifie le format indiqué par la X20 avant le transfert. **Montre → Appels Bluetooth** ouvre les paramètres d’association Android.

**0.3.17** ajoute une échelle, le maximum et la moyenne aux graphiques de Santé. Les objectifs quotidiens de pas et de calories fixent le haut de leurs graphiques.

**0.3.16** propose un accueil graphite avec l’état de la connexion, la batterie et un graphique des pas du jour. L’écran de sommeil permet de choisir une nuit et de toucher les phases sur le graphique. Le studio de cadrans regroupe le fond, la composition et le texte dans des onglets et garde le bouton d’installation sur la X20 en bas.

La version **0.3.15** ajoute des fonds prédéfinis, le déplacement et le zoom, la rotation de 90°, l’assombrissement, une bordure colorée et des couleurs personnalisées. Sélectionnez une image dans l’aperçu d’un GIF pour l’utiliser comme fond sur la X20.

UnboundWatch 0.3 est une application Android indépendante pour la Blackview X20. La synchronisation Bluetooth, les graphiques et l’historique fonctionnent hors ligne sans compte. La météo, le catalogue de cadrans, la recherche de mises à jour et Home Assistant utilisent le réseau.

**Essai sur la montre** — La version précédente a affiché la batterie et les pas sur une X20 sous `MOY-J602-2.0.0`. Les nouvelles commandes, les unités et la configuration initiale restent à vérifier.

## Essayer l’application

1. Sur Android 8 ou plus récent, conservez l’appairage, arrêtez Iowolite et réveillez la montre. Touchez **Rechercher ma montre**, autorisez le Bluetooth et choisissez votre X20. Sur Android 8 à 11, activez la localisation.
2. **Synchroniser** lit les pas et la batterie. **Santé** affiche la dernière mesure de chaque période. La distance, les calories et le sommeil restent expérimentaux.
3. Pour vérifier les relevés, laissez les commandes expérimentales désactivées. Consultez les informations de l’appareil dans **Montre**.
4. **Alertes** transfère les notifications des applications sélectionnées après autorisation. **Plus** regroupe la langue, les thèmes, la synchronisation facultative toutes les cinq minutes, les sauvegardes et le diagnostic.

## Données

Les mesures restent dans SQLite sur le téléphone. Utilisez JSON pour la restauration et CSV pour l’analyse. Les fichiers exportés contiennent des données personnelles. Le réseau est utilisé à votre demande. La vérification transmet l’adresse Bluetooth et la version à MoYoung. L’application n’installe aucun micrologiciel.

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

[Feuille de route](ROADMAP.md) · [Protocole](docs/protocol.md) · [Tests sur la montre](docs/device-tests.md) · [0.3](docs/0.3.md)
