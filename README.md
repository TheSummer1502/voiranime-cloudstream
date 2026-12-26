# VoirAnime — Extension CloudStream

Extension CloudStream francophone dédiée à **VoirAnime** (VF & VOSTFR), avec **auto-résolution dynamique du domaine** via [`voirindex.com`](https://voirindex.com/).

## Fonctionnalités
- **Suivi automatique du domaine** : récupère l'URL active de VoirAnime depuis `https://voirindex.com/` (cache 30 min) et réécrit automatiquement les favoris si le site change d'adresse.
- **Page d'accueil complète (sans doublons)** : *Derniers VOSTFR*, *Derniers VF*, *Les plus populaires*, *Nouveaux animés*, *Sci-Fi*, *Thriller*, *Fantasy*, *Action (récents)*.
- **Jaquettes HD** avec gestion automatique des en-têtes `Referer` / `User-Agent`.
- **Recherche complète** sur tout le catalogue VoirAnime.
- **Extraction multi-lecteurs en parallèle** (flux directs HLS en priorité + lecteurs intégrés CloudStream en secours).

---

## Guide complet d'installation sur Android TV / Google TV

> **Astuce pratique :** installez l'application **Google TV** sur votre smartphone (connecté au même Wi-Fi que la télé) et utilisez sa **télécommande intégrée** pour copier-coller facilement les URLs ci-dessous sur la TV.

### 1. Installer Downloader et autoriser les sources inconnues
1. Sur votre TV Android TV / Google TV, ouvrez le **Google Play Store**.
2. Recherchez et installez **Downloader by AFTVnews** (icône orange).
3. Allez dans **Paramètres de la TV → Applications → Sécurité et restrictions → Sources inconnues**.
4. Activez l'autorisation pour **Downloader**.

### 2. Télécharger et installer CloudStream
1. Ouvrez **Downloader** sur la TV.
2. Dans la barre d'adresse, entrez le lien officiel de l'APK CloudStream *(version pre-release recommandée pour la compatibilité des extensions récentes)* :
   ```text
   https://github.com/recloudstream/cloudstream/releases/download/pre-release/app-prerelease-release.apk
   ```
   *(Alternative — dernière version stable : `https://github.com/recloudstream/cloudstream/releases/download/v4.9.1/4.9.1.apk`)*
3. Cliquez sur **Go**, attendez la fin du téléchargement, puis sélectionnez **Installer** et **Ouvrir**.

### 3. Configurer CloudStream (indispensable)
Ouvrez les **Paramètres (⚙️)** dans CloudStream et réglez ces 4 points :
1. **Mise en page** : sélectionnez **TV**.
2. **Général → DNS sur HTTPS** : sélectionnez **Cloudflare (`1.1.1.1`)** *(indispensable pour éviter les blocages DNS des FAI français sur VoirAnime)*.
3. **Général → Langue des fournisseurs** : cochez **Français**.
4. **Extensions** : activez **Mise à jour automatique des extensions**.

*(Conseil : fermez complètement CloudStream et rouvrez-le une fois le DNS Cloudflare activé afin qu'il s'applique aussi au chargement des jaquettes.)*

### 4. Ajouter le dépôt et installer l'extension VoirAnime
1. Dans CloudStream, allez dans **Paramètres (⚙️) → Extensions → Ajouter un dépôt**.
2. Saisissez :
   - **Nom** : `VoirAnime FR`
   - **URL du dépôt** :
     ```text
     https://raw.githubusercontent.com/TheSummer1502/voiranime-cloudstream/builds/repo.json
     ```
3. Ouvrez le dépôt **`VoirAnime FR`** qui vient d'apparaître.
4. Descendez sur la ligne **`VoirAnime`**, puis appuyez sur la **flèche droite (→)** de votre télécommande pour sélectionner l'**icône de téléchargement (⬇️)** tout à droite et appuyez sur **OK**.
   *(Une fois l'extension installée, l'icône ⬇️ devient une poubelle 🗑️.)*

### 5. Lancer un animé
1. Revenez sur l'écran d'accueil de **CloudStream** et sélectionnez la source **VoirAnime**.
2. Parcourez les catégories ou utilisez la **loupe (Recherche)**.
3. Si un lecteur vidéo pose problème sur un épisode, ouvrez le menu **Sources** pendant la lecture pour basculer sur un autre hébergeur disponible.

---

## Mettre à jour l'extension
Si la mise à jour automatique ne s'est pas encore déclenchée : ouvrez **Paramètres → Extensions → VoirAnime FR**, supprimez **VoirAnime** (🗑️), réinstallez-le (⬇️), puis redémarrez CloudStream.
