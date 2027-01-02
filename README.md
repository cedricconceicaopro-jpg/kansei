<p align="center"><img src="docs/icone.png" width="120" alt="Icône de Kansei : un cercle au pinceau et une plume"></p>

# Kansei

👉 **[Télécharger la dernière version](https://github.com/cedricconceicaopro-jpg/kansei/releases/latest)**

**Finis ce que tu commences.** Kansei transforme une tablette Android en atelier de manga : pas de distraction, un exercice à la fois, et une IA privée pour t'aider à finir tes histoires.

En japonais, *kansei* se dit aussi bien pour 完成, l'achèvement, que pour 感性, la sensibilité.

> **Version de test.** Kansei a été conçue pour une seule tablette, la Lenovo Legion Tab 3. Ailleurs, attends-toi à des défauts d'affichage, surtout sur téléphone. L'appli est en français.

## Aperçu

![Écran d'accueil de Kansei](docs/accueil.png)

![Modèles 3D des poses rapides](docs/poses.png)

## Ce que fait l'appli

- **Blocage programmé.** Choisis des jours de la semaine ou une date dans le calendrier, puis les heures : la tablette se bloque et se débloque toute seule. Une notification te prévient 30 minutes avant. Sans séance programmée, rien n'est bloqué. Hors séance, le bouton Accueil ouvre ton accueil habituel, et Kansei s'ouvre avec son icône. Pendant une séance, il remplace l'écran d'accueil et te ramène à ton travail si tu ouvres une appli non autorisée. Seules les applis de création, d'apprentissage et de productivité peuvent être autorisées.
- **Échauffement.** Environ 8 minutes de traits, d'ovales et de cubes, différents chaque jour. Les étapes se cochent dans un panneau, au-dessus de ton appli de dessin.
- **Poses rapides.** Des séries de 30 secondes à 5 minutes pour le dessin de gestes, avec 37 poses en 3D (homme, femme ou mannequin en volumes) ou tes propres images. Tu peux tourner autour du modèle et afficher sa ligne d'action. Sur papier ou dans une petite fenêtre au-dessus de ton appli de dessin.
- **Observation et construction.** 10 étapes pour simplifier un objet ou un corps en volumes, avec tes images de référence et des leçons YouTube en anglais.
- **Mes cours.** Colle un passage de leçon ou tes notes : l'IA en fait, au choix, un résumé en français, un quiz ou un exercice pratique. Le site d'Udemy s'ouvre en version ordinateur, dans une fenêtre qui refuse tout autre site.
- **Mémoire.** Pose une question en français sur l'ensemble de tes fiches : la réponse indique la leçon utilisée. Tu peux aussi décrire ton niveau, ton objectif et la façon dont l'IA doit te répondre.
- **Sauvegarde.** Dans les réglages, enregistre toutes tes données dans un fichier .zip (sauf l'IA), puis restaure-les après une réinstallation ou sur une autre tablette. Le fichier n'est pas chiffré.
- **Mes mangas.** 9 questions pour construire ton histoire, puis le suivi de chaque page. Un seul manga en cours à la fois.
- **Assistant.** Une IA (Gemma 4 E4B) pose des questions, critique, travaille les dialogues et corrige les textes, directement sur la tablette.
- **Claude ou ChatGPT, en option.** Dans les réglages, chacun peut remplacer l'IA locale par un service en ligne, avec sa propre clé API. L'utilisation est facturée par le service choisi, et ses conditions s'appliquent : lis-les avant. Les clés sont chiffrées sur la tablette et ne sont pas dans les sauvegardes.
- **Espaces.** Manga est prêt. Anglais, Pixel art et Programmation sont en préparation : ils sont encore vides.
- **Mes progrès.** Un calendrier, un journal de dessins et une comparaison avant / après. Un jour passe au vert avec 15 minutes de dessin.

## Ce qu'il te faut

| | |
|---|---|
| Android | 8.0 ou plus, processeur ARM 64 bits |
| Appareil | Une tablette de préférence |
| Appli de dessin | À installer séparément, nécessaire pour compter le temps de dessin : Clip Studio Paint, ibis Paint, Krita, Infinite Painter, MediBang Paint, Sketchbook... |
| Assistant (facultatif) | Un appareil puissant, 12 Go de mémoire conseillés, 5 Go libres et le Wi-Fi pour télécharger 3,7 Go |

## Installation

1. Télécharge le fichier `.apk` dans les [Releases](../../releases). S'il n'y en a pas encore, il faut [compiler l'appli](#compiler-lappli).
2. Ouvre-le et autorise l'installation. Android affiche un avertissement, car l'appli ne vient pas du Play Store.
3. Ouvre Kansei et suis les deux étapes affichées :
   - choisir Kansei comme **écran d'accueil** ;
   - activer **Kansei – Blocage** dans les réglages d'**accessibilité**.
4. Touche **Choisir les applis** et coche ton appli de dessin et tes autres outils.
5. Touche **Programmer le blocage**, puis **Ajouter une séance**.

**Android refuse l'accessibilité ?** Va dans Paramètres > Applications > Kansei > ⋮ > *Autoriser les paramètres restreints*, puis recommence. Le chemin varie selon la marque.

**Mise à jour :** hors d'une séance de blocage, installe la nouvelle version par-dessus l'ancienne.

## À savoir avant d'installer

- **Kansei bloque vraiment tes autres applis, jusqu'à l'heure de fin.** Pendant une séance, le programme ne peut pas être modifié. Aucun bouton n'arrête la séance : commence par un essai de 10 minutes. En cas de bug, redémarre l'appareil en mode sans échec : les applis installées, dont Kansei, y sont coupées.
- **Ne désinstalle pas l'appli sans réfléchir.** Tes dessins, tes histoires et ta progression sont seulement sur l'appareil, et la désinstallation les efface. Fais d'abord une sauvegarde dans les réglages de Kansei et garde le fichier ailleurs.
- **Plusieurs applis de dessin ?** Choisis celle que « Dessiner » ouvre dans les **Réglages** de Kansei.
- **Ouvre ton appli de dessin depuis Kansei**, sinon le temps de dessin n'est pas compté.
- **Respecte les droits des cours.** Garde pour toi les textes copiés et vérifie les conditions du site.
- **L'IA peut se tromper.** Relis ses corrections et ses conseils.

### Désinstaller

1. Attends la fin de la séance de blocage, s'il y en a une.
2. Remets ton ancien écran d'accueil dans les réglages Android.
3. Désactive Kansei – Blocage dans l'accessibilité, puis désinstalle l'appli.

## Vie privée

- Pas de compte, pas de publicité, pas de statistiques.
- Tes histoires, tes fiches de cours et tes dessins restent sur l'appareil. L'IA locale fonctionne sans Internet une fois téléchargée.
- **IA en ligne (facultatif) :** si tu en actives une, tes questions, tes leçons, la fiche de ton manga et ta mémoire sont envoyées à l'entreprise choisie (Anthropic ou OpenAI) quand l'IA doit les lire. Tes dessins ne sont pas envoyés.
- **Accessibilité :** ce service sert à savoir quelle appli passe au premier plan, et à afficher les étapes de l'échauffement au-dessus de ton appli de dessin. Le contenu de l'écran n'est pas lu.
- **Internet :** il sert à télécharger le modèle de l'IA depuis Hugging Face, à lire les leçons, à afficher Udemy et, si tu l'actives, à joindre l'IA en ligne. Les règles de YouTube s'appliquent quand tu regardes une vidéo.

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
- IA : [Gemma](https://ai.google.dev/gemma) avec [LiteRT-LM](https://github.com/google-ai-edge/LiteRT-LM), de Google. En option : Claude (avec le [SDK Java d'Anthropic](https://github.com/anthropics/anthropic-sdk-java) (licence Apache 2.0)) et ChatGPT.
- Les leçons vidéo appartiennent à leurs auteurs et sont lues sur YouTube.

Kansei n'est lié ni à Celsys (Clip Studio Paint), ni à Google, ni à YouTube, ni à Udemy, ni à Pinterest, ni à Anthropic, ni à OpenAI.
