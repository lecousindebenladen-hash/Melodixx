# Melodix — version 1.3.1

Lecteur musical Android local-first en Kotlin et Jetpack Compose, optimisé pour Samsung Galaxy S26.

## Fonctionnalités incluses (v1.0.0)

- **Bibliothèque locale hors ligne (Room v3 + migrations 1→2 et 2→3)** : importation via le sélecteur Android (`ACTION_OPEN_DOCUMENT`) avec permissions persistantes, lecture des métadonnées et extraction/déduplication des pochettes JPEG dans l'espace privé de l'application.
- **Vérification d'intégrité des fichiers** : détection automatique au démarrage (et bouton manuel dans la Bibliothèque) des fichiers déplacés ou supprimés (`isAvailable`), avec passage automatique au morceau suivant en cas d'erreur de lecture.
- **Moteur audio Media3 / ExoPlayer (`PlaybackService`)** : lecture en arrière-plan, `WAKE_MODE_LOCAL`, gestion de la perte de focus et de la déconnexion audio, contrôle depuis la notification / écran verrouillé / Bluetooth, file d'attente interactive, aléatoire, répétition (aucune / file / morceau) et minuterie de veille.
- **Restauration de session (DataStore)** : conservation de la file d'attente, du morceau courant, de la position, du mode aléatoire et de la répétition au redémarrage.
- **Playlists, Favoris & Historique** : favoris, carrousel *Écoutés récemment*, création/renommage/suppression de playlists, réorganisation des morceaux et export M3U (`ACTION_CREATE_DOCUMENT`).
- **Recherche locale instantanée (`SearchIndex`)** : recherche hors ligne insensible aux accents et à la casse sur les morceaux, albums, artistes et playlists.

## Tests unitaires

`./gradlew testDebugUnitTest`


## Correctifs 1.3.1 — import audio depuis une photo

- L'import photo n'utilise plus les extraits de préécoute iTunes comme morceaux : ces extraits durent environ 30 secondes.
- Si le résultat YouTube n'est pas disponible pendant la recherche, l'installation relance une recherche yt-dlp au lieu d'enregistrer un extrait.
- L'extraction audio utilise un MP3 complet via FFmpeg.
- L'initialisation FFmpeg n'est plus silencieusement ignorée.
- Les fichiers téléchargés sont contrôlés (taille, lecture des métadonnées et cohérence de durée) avant insertion dans la bibliothèque.
- Les fichiers incomplets/inexploitables sont supprimés et les erreurs d'installation sont remontées à l'interface.
