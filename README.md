<p align="center"><img src="docs/icone.png" width="120" alt="Icône de Kansei : un cercle au pinceau et une plume"></p>

# Kansei

👉 **[Télécharger la dernière version](https://github.com/cedricconceicaopro-jpg/kansei/releases/latest)**

**Finis ce que tu commences.** Kansei transforme une tablette Android en atelier de manga : pas de distraction, un exercice à la fois, et une IA privée pour t'aider à finir tes histoires.

En japonais, *kansei* se dit aussi bien pour 完成, l'achèvement, que pour 感性, la sensibilité.

> **Version de test.** Kansei a été conçue pour une seule tablette, la Lenovo Legion Tab 3. Ailleurs, attends-toi à des défauts d'affichage, surtout sur téléphone. L'appli est en français.

## Aperçu

![Écran d'accueil de Kansei](docs/accueil.png)

## Ce que fait l'appli

- **Blocage des distractions.** Kansei remplace l'écran d'accueil et te ramène à ton travail si tu ouvres une appli non autorisée. Seules les applis de création, d'apprentissage et de productivité peuvent être autorisées.
- **Échauffement.** Environ 8 minutes de traits, d'ovales et de cubes, différents chaque jour.
- **Observation et construction.** 10 étapes pour simplifier un objet ou un corps en volumes, avec tes images de référence et des leçons YouTube en anglais.
- **Mes mangas.** 9 questions pour construire ton histoire, puis le suivi de chaque page. Un seul manga en cours à la fois.
- **Assistant.** Une IA (Gemma 4 E4B) pose des questions, critique, travaille les dialogues et corrige les textes, directement sur la tablette.
- **Mes progrès.** Un calendrier, un journal de dessins et une comparaison avant / après. Un jour passe au vert avec 15 minutes dans Clip Studio Paint et une photo de ton dessin.

## Ce qu'il te faut

| | |
|---|---|
| Android | 8.0 ou plus, processeur ARM 64 bits |
| Appareil | Une tablette de préférence |
| Clip Studio Paint | À installer séparément, nécessaire pour compter le temps de dessin |
| Assistant (facultatif) | Un appareil puissant, 12 Go de mémoire conseillés, 5 Go libres et le Wi-Fi pour télécharger 3,7 Go |

## Installation

1. Télécharge le fichier `.apk` dans les [Releases](../../releases). S'il n'y en a pas encore, il faut [compiler l'appli](#compiler-lappli).
2. Ouvre-le et autorise l'installation. Android affiche un avertissement, car l'appli ne vient pas du Play Store.
3. Ouvre Kansei et suis les deux étapes affichées :
   - choisir Kansei comme **écran d'accueil** ;
   - activer **Kansei – Blocage** dans les réglages d'**accessibilité**.
4. Touche **Choisir les applis** et coche Clip Studio Paint et tes autres outils.
5. Touche **Activer le blocage**.

**Android refuse l'accessibilité ?** Va dans Paramètres > Applications > Kansei > ⋮ > *Autoriser les paramètres restreints*, puis recommence. Le chemin varie selon la marque.

**Mise à jour :** désactive le blocage, puis installe la nouvelle version par-dessus l'ancienne.

## À savoir avant d'installer

- **Kansei bloque vraiment tes autres applis.** Pour en sortir, touche **Désactiver le blocage (test)** en bas de l'accueil, puis **Espace principal**.
- **Ne désinstalle pas l'appli sans réfléchir.** Tes dessins, tes histoires et ta progression sont seulement sur l'appareil, sans sauvegarde. La désinstallation les efface.
- **Ouvre Clip Studio depuis Kansei**, sinon le temps de dessin n'est pas compté.
- **L'IA peut se tromper.** Relis ses corrections et ses conseils.

### Désinstaller

1. Désactive le blocage.
2. Remets ton ancien écran d'accueil dans les réglages Android.
3. Désactive Kansei – Blocage dans l'accessibilité, puis désinstalle l'appli.

## Vie privée

- Pas de compte, pas de publicité, pas de statistiques.
- Tes histoires et tes dessins restent sur l'appareil. L'assistant fonctionne sans Internet une fois téléchargé.
- **Accessibilité :** ce service sert uniquement à savoir quelle appli passe au premier plan. Le contenu de l'écran n'est pas lu.
- **Internet :** il sert à télécharger le modèle de l'IA depuis Hugging Face et à lire les leçons. Les règles de YouTube s'appliquent quand tu regardes une vidéo.

## Compiler l'appli

Il faut un JDK 17 ou plus et le SDK Android 35.

```bash
./gradlew testDebugUnitTest   # tests
./gradlew assembleRelease     # app/build/outputs/apk/release/app-release.apk
```

L'appli est écrite en Kotlin avec Jetpack Compose. Une version que tu compiles est signée avec ta propre clé : elle ne s'installe pas par-dessus celle des Releases.

## Signaler un problème

Ouvre une [issue](../../issues) avec le modèle de ton appareil, ta version d'Android, ce que tu faisais et, si possible, une capture d'écran.

## Licence

Copyright © 2026 cedricconceicaopro-jpg

Kansei est un logiciel libre, sous licence [GNU GPL version 3](LICENSE). Tu peux l'utiliser, le modifier et le partager. Si tu distribues une version modifiée, tu dois aussi partager son code sous la même licence. L'appli est fournie sans aucune garantie.

La police et l'IA gardent leurs propres licences.

## Crédits

- Police [Zen Maru Gothic](https://fonts.google.com/specimen/Zen+Maru+Gothic), sous licence SIL Open Font License ([texte](app/src/main/assets/police-OFL.txt)).
- IA : [Gemma](https://ai.google.dev/gemma) avec [LiteRT-LM](https://github.com/google-ai-edge/LiteRT-LM), de Google.
- Les leçons vidéo appartiennent à leurs auteurs et sont lues sur YouTube.

Kansei n'est lié ni à Celsys (Clip Studio Paint), ni à Google, ni à YouTube.
