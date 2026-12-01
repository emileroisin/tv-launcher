# TV Launcher

Launcher sur mesure pour la TV Xiaomi (Google TV, Android TV 14), avec sa télécommande sur téléphone.

Le projet contient deux apps :

| Dossier | App | Installée sur |
|---|---|---|
| `app/` | **TV Launcher** : l'écran d'accueil | la TV |
| `remote/` | **Télécommande TV** : la télécommande | le téléphone Android |

## TV Launcher (version 0.2, design « Cinéma »)

App TV normale : elle ne remplace pas l'écran d'accueil Google. On l'ouvre depuis la liste des apps.

- Accueil façon générique de film : heure en Cormorant Garamond, salutation, date, météo, vignettage
- 6 apps épinglées en filigrane (logo blanc transparent) ; l'app sélectionnée s'agrandit et prend ses vraies couleurs, avec son nom et sa dernière ouverture
- En descendant : apps récemment ouvertes, toutes les applications
- Appui long ou touche Menu sur une app : épingler, déplacer, masquer, infos
- « + Ajouter une app » : réafficher une app masquée
- Fonds d'écran : images du dossier Download de la TV ou d'un dossier TVLauncher, une image différente à chaque ouverture, couleur d'accent tirée de l'image
- Les vraies bannières des apps installées
- Relais `tvlauncher://open?name=Netflix` : permet à la télécommande d'ouvrir n'importe quelle app
- Compagnon (service en arrière-plan) : sait ce qui est en lecture (titre, épisode, minute), met en pause ou relance, et affiche les réponses de l'IA par-dessus le film. Il répond à l'app téléphone sur le Wi-Fi (port 8765)

## Télécommande TV (version 0.2)

Elle parle à la TV avec le protocole Android TV Remote v2, le même que l'app Google TV officielle. La vraie télécommande n'est pas modifiée et continue de fonctionner.

- Association une seule fois avec le code à 6 caractères affiché sur la TV
- Recherche automatique de la TV sur le Wi-Fi, ou saisie de son adresse IP
- Croix directionnelle (maintenir pour défiler), OK, Retour, Accueil, Menu
- Volume, muet, lecture/pause, précédent/suivant, veille
- Pavé tactile : glisser pour naviguer, toucher pour OK
- Clavier : tape directement dans le champ de recherche actif de la TV
- Raccourcis vers tes apps (Stremio, Netflix, YouTube, Canal+, Prime Video, Crunchyroll, M6+, TF1+, Spotify, SoundCloud) et vers TV Launcher
- Reconnexion automatique, coupure quand l'app est en arrière-plan
- Onglet **IA** (Gemini, avec ta clé Google) :
  - « Pause et poser une question » : met le film en pause, tu poses ta question à la voix, l'IA répond sans spoiler en sachant où tu en es, et la réponse s'affiche aussi sur la TV
  - questions libres sur les films, séries, acteurs
  - « Trouve-moi un film… » : 4 propositions avec la plateforme où les regarder, ouverture en un toucher
  - photo de l'écran pour les détails visuels (Netflix, Prime et Canal+ bloquent les captures)
- Onglet **Réglages** : clé Gemini (gardée sur le téléphone uniquement), modèle, affichage sur la TV

Le code du protocole (`remote/src/main/java/com/emile/tvremote/atv/`) est en Kotlin presque pur, pour pouvoir être repris dans une future version iPhone.

## Compilation

Aucun outil à installer. À chaque envoi sur la branche `main`, GitHub compile les deux APK (onglet Actions) et les publie ici :

- `https://github.com/<compte>/<dépôt>/releases/latest/download/TVLauncher.apk`
- `https://github.com/<compte>/<dépôt>/releases/latest/download/Telecommande.apk`

Le dépôt doit être **public** pour télécharger ces liens sans se connecter à GitHub. Il ne contient aucune donnée personnelle. La clé de signature (`app/debug.keystore`) sert seulement à ce que chaque nouvelle version s'installe par-dessus l'ancienne.

## Installation

### Sur la TV
1. Installer **Downloader** (by AFTVnews) depuis le Play Store.
2. Paramètres > Applications > Sécurité et restrictions > Sources inconnues : autoriser **Downloader**.
3. Dans Downloader, taper le lien de `TVLauncher.apk`, puis Installer.
4. Ouvrir **TV Launcher** depuis la liste des apps. Accepter l'accès aux images.

### Sur le téléphone
1. Ouvrir le lien de `Telecommande.apk` dans le navigateur du téléphone.
2. Accepter l'installation depuis le navigateur quand Android le demande.
3. Ouvrir **Télécommande TV**, choisir la TV (ou saisir son IP), puis recopier le code affiché sur la TV.

Mise à jour : retélécharger l'APK, la nouvelle version remplace l'ancienne et garde les réglages.

Désinstallation : comme n'importe quelle app. Le launcher Google n'est jamais modifié.

## Activer l'IA (IA du foyer)

La clé Gemini est enregistrée **sur la TV**, jamais dans le code ni dans les APK (ils sont publics : une clé dedans serait volée en quelques heures). Les téléphones, y compris ceux des invités, envoient leurs questions à la TV sur le Wi-Fi, et c'est la TV qui interroge Gemini avec la clé.

1. Récupérer la clé sur [Google AI Studio](https://aistudio.google.com/apikey) (projet « TV Launcher »).
2. Dans Télécommande TV > Réglages, la coller puis **Enregistrer** : elle part sur la TV. Le téléphone ne la garde pas, sauf si tu actives l'option.
3. Les invités installent `Telecommande.apk`, associent la TV avec le code affiché, et l'onglet IA fonctionne directement.
4. Le compagnon doit être autorisé une fois depuis un PC avec ADB (il sert aussi à savoir ce qui passe et à répondre sur la TV) :

```
adb shell cmd notification allow_listener com.emile.tvlauncher/com.emile.tvlauncher.companion.NowPlayingService
adb shell appops set com.emile.tvlauncher SYSTEM_ALERT_WINDOW allow
```

Sans l'autorisation d'accès aux notifications, le compagnon ne démarre pas : il faut alors garder la clé sur le téléphone (option dans les Réglages) pour utiliser l'IA.

## Ajouter des fonds d'écran (en attendant l'envoi depuis la télécommande)

Envoyer les images sur la TV avec une app comme **Send Files to TV** : elles arrivent dans le dossier Download. Puis Réglages > Recharger les fonds d'écran.

## Licences

La police Cormorant Garamond (dossier `app/src/main/res/font`) est sous licence SIL Open Font License : voir `LICENCE-police-Cormorant.txt`.
