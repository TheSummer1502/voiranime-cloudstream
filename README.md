# VoirAnime — Extension CloudStream

Extension CloudStream francophone dédiée à **VoirAnime** (VF & VOSTFR), avec auto-résolution dynamique du domaine via `https://voirindex.com/`.

## Fonctionnalités
- **Auto-résolution du domaine** via `voirindex.com` (cache 30 min) + réécriture automatique des favoris en cas de changement d'adresse.
- **Accueil** : *Derniers épisodes*, *Derniers VOSTFR*, *Derniers VF*, *Nouveaux ajouts*.
- **Recherche** sur tout le catalogue VoirAnime.
- **Extraction multi-lecteurs en parallèle** (`VOE`, `StreamTape`, `StreamHide`, `Mail.ru`, `Filemoon`, `myTV`…).

## Utilisation dans CloudStream
1. Dans **CloudStream → Paramètres → Général → DNS sur HTTPS**, activer **Cloudflare (`1.1.1.1`)**.
2. Dans **Paramètres → Extensions → Ajouter un dépôt**, ajouter l'URL `repo.json` de la branche `builds` de ce dépôt. `https://raw.githubusercontent.com/TheSummer1502/voiranime-cloudstream/builds/repo.json`
3. Installer l'extension **VoirAnime**.
