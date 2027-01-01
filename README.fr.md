# Balise Piéton (`Pedestrian Beacon`)

[English](README.md) | **Français** | [العربية](README.ar.md)

Application Android légère et autonome pour transformer le flash LED de votre smartphone en **balise de visibilité nocturne pour piéton** (Android 7.0+ / API 24 → Android 15 / API 35, sans dépendances externes).

## Fonctionnalités (v1.7)

- **Bouton d'allumage fixe en haut** avec halo lumineux animé et pastille d'état en direct, au-dessus de **2 onglets** (*Contrôle* / *Paramètres*).
- **Fréquence & modes lumineux :**
  - Mode **Fixe** ou clignotement réglable de **1 Hz à 15 Hz** (curseur, boutons `−`/`+`, préréglages `Fixe`, `2 Hz`, `5 Hz`, `10 Hz`).
  - Mode **Double flash** (rythme balise vélo / aviation pour une meilleure visibilité tout en limitant la chauffe de la LED).
  - Mode **SOS** en Morse (`··· --- ···`).
- **Puissance & durée d'éclair :**
  - Utilise automatiquement la puissance maximale matérielle de la LED (avec réglage par paliers sur Android 13+ si exposé par l'appareil).
  - Curseur **Durée de l'éclair** (`10 %` à `90 %`) compatible avec tous les téléphones (clignotement standard et Double flash).
- **Accès rapide :**
  - **Widget d'écran d'accueil** (`ON/OFF`, statut en direct, boutons `−`/`+` fréquence).
  - **Tuile Paramètres rapides** Android (*Quick Settings Tile*, accessible même depuis l'écran verrouillé).
  - **Secouer pour allumer / arrêter** avec 3 niveaux de force (*Douce*, *Moyenne*, *Forte* anti-poche).
  - **Allumage automatique** optionnel à l'ouverture de l'app.
  - **Boutons Volume** : appui court (`±1 Hz`), appui long (`ON/OFF`).
  - **Mode Écran noir** (économie batterie OLED, double appui pour revenir).
- **Arrière-plan & protection :**
  - Service d'arrière-plan avec notification active (bouton **ARRÊTER**).
  - **Minuteur d'arrêt automatique opérationnel** (`Off`, `5`, `10`, `15`, `30`, `60 min`) avec compte à rebours en direct (`MM:SS`).
  - **Coupure sécurité batterie paramétrable** (`5 %` à `50 %`, ignorée en charge).
- **Thèmes & Multilingue :**
  - Apparence **Sombre**, **Clair** ou **Système** (synchronisée automatiquement avec le widget).
  - **7 langues** : English (repli par défaut), Français, العربية (RTL complet), Español, Português, Deutsch, Italiano.

## Structure du projet

```text
app/src/main/
├── AndroidManifest.xml
├── java/com/balisepieton/flash/
│   ├── MainActivity.java          # Interface 2 onglets, boutons Volume, animations, décompte
│   ├── StrobeController.java      # Pilotage LED Camera2 (Hz, durée d'éclair, Double flash, SOS)
│   ├── StrobeService.java         # Service Foreground, minuteur, sécurité batterie, notification
│   ├── BaliseWidgetProvider.java  # Widget d'écran d'accueil
│   ├── BaliseTileService.java     # Tuile Paramètres rapides Android
│   ├── ShakeDetector.java         # Détection de secousses (3 niveaux de sensibilité)
│   ├── ThemeHelper.java           # Gestion thèmes Sombre / Clair / Système
│   └── LocaleHelper.java          # Gestion multilingue + RTL
└── res/
    ├── drawable/                  # Icônes vectorielles et formes stylisées
    ├── layout/                    # activity_main.xml, widget_balise.xml
    ├── mipmap-*/                  # Icônes de lancement adaptatives et PNG
    ├── values*/                   # Traductions (EN, FR, AR, ES, PT, DE, IT) et thèmes
    └── xml/                       # balise_widget_info.xml
```

## Compiler l'APK

Prérequis : JDK 11+ et Android SDK (`build-tools` 35.0.0 + `platforms/android-35`).

```bash
export ANDROID_HOME=/chemin/vers/android-sdk
./build_apk.sh
```

Le script compile, aligne, signe et vérifie `BalisePieton.apk` à la racine du projet (un keystore local est généré automatiquement dans `build/balise-release.jks` s'il n'existe pas).

## CI/CD & Releases automatiques

Ce dépôt utilise GitHub Actions pour la vérification continue et la publication automatique des APK :

- **Pull Requests (`main` / `release`) & pushs sur `main`** (`.github/workflows/ci-verify.yml`) : vérifie les ressources XML et la parité des 7 traductions (`./scripts/verify_project.sh`), compile un APK d'aperçu et le téléverse en *Artifact* téléchargeable.
- **Merge d'une PR (ou push) sur la branche `release`** (`.github/workflows/release.yml`) : compile et signe l'APK de production via les GitHub Secrets (`ANDROID_KEYSTORE_BASE64`, `ANDROID_KEYSTORE_PASSWORD`, `ANDROID_KEY_ALIAS`, `ANDROID_KEY_PASSWORD`), calcule le prochain tag depuis `AndroidManifest.xml` (auto-incrément `v1.7` → `v1.7.1` → `v1.7.2` si le tag existe déjà) et publie automatiquement la **GitHub Release** avec `BalisePieton-v<version>.apk` et `SHA256SUMS.txt`.

## Note de sécurité

Usage destiné à signaler votre présence en tant que piéton la nuit : évitez de viser directement les yeux des conducteurs.
