# Varians for Oxygen 0.42.0

Images IIIF et autres images HTTPS

Lors du premier accès, vérifiez l’adresse affichée. « Toujours autoriser » mémorise le serveur pour tous vos projets Varians sur ce poste, y compris les futures ouvertures automatiques. « Refuser » bloque les demandes pour la session. « Actualiser les ressources » permet de reconsidérer un refus.

Dans Varians → Serveurs HTTPS autorisés…, sélectionnez une adresse puis cliquez sur « Révoquer l’autorisation ». Les prochains chargements de ce serveur sont bloqués. Pour redonner votre accord, utilisez « Actualiser les ressources » et rechargez l’image ou rouvrez le projet. Une image déjà visible peut rester à l’écran. Une requête déjà transmise ne peut pas être rappelée. Si plusieurs instances d’Oxygen sont ouvertes, redémarrez les autres pour y appliquer le changement.

Une autorisation couvre le nom exact du serveur et son port. Le port HTTPS standard 443 est implicite. Chaque sous-domaine, autre port ou serveur de secours demande son propre accord. Pour certaines images de Gallica, l’adresse effective est https://openapi.bnf.fr. Les redirections ne sont pas suivies. La liste enregistre uniquement les adresses de serveurs, sans chemins d’images ni paramètres, dans les préférences Java de l’utilisateur. Le plugin et Varians QA partagent ces préférences pour un même compte. La fermeture des vues et l’oubli d’un projet ne révoquent pas les serveurs. Les permissions de dossiers locaux supplémentaires restent temporaires.

Mémoriser une association sur ce poste

Après la mise à jour, sélectionnez une première fois « Associer un projet Varians… » puis project.xml. Varians mémorise le chemin du projet et des identifiants dérivés des chemins du fichier maître et de ses fragments dans les préférences Java de cet utilisateur. Les fichiers XML ne sont pas modifiés. La liste des serveurs autorisés est indépendante du projet.

À la prochaine ouverture d’un XML associé, les vues réapparaissent après vérification de son appartenance à l’édition. Si le projet est absent, déplacé, en cours de sauvegarde ou ambigu, il ne s’ouvre pas automatiquement. Pour choisir parmi plusieurs projets connus, utilisez « Reprendre le projet associé ». Après déplacement, associez le nouveau chemin. Pour retirer une ancienne association, ouvrez un XML connu et choisissez « Oublier l’association au projet… ». Cette commande oublie l’ensemble du projet sur ce poste, sans supprimer les fichiers.

« Fermer toutes les vues Varians » et « Arrêter le suivi » suspendent la réouverture des projets suivis, même après redémarrage. Pour reprendre sans choisir à nouveau project.xml, utilisez « Reprendre le projet associé ». Fermer la dernière vue d’un projet suivi pendant plus de 1,5 seconde suspend également la reprise. Utilisez la commande de fermeture groupée pour une suspension immédiate. Quitter Oxygen avec les vues ouvertes conserve la reprise automatique.

Fermer et rouvrir Varians

Varians → Fermer toutes les vues Varians arrête le suivi, réinitialise les permissions temporaires et ferme les panneaux, les mosaïques et les fenêtres détachées du plugin. Les documents restent ouverts. Pour conserver une disposition personnalisée, enregistrez-la avant de fermer les vues. La commande « Arrêter le suivi » laisse les panneaux en place. Au démarrage, Varians masque ses vues restaurées tant qu’aucune édition n’est activée. Changer d’onglet en cours de travail ne ferme pas la disposition.

Pour une TEI sans projet, choisissez « Suivre la TEI active ».

Test interactif avec Varians QA

Dans le profil de test, fermez les documents de travail et enregistrez la disposition. Choisissez Varians → Lancer la recette automatique… → Test local. Aucun lanceur externe ni accès réseau n’est nécessaire. Toutes les options commencent par les contrôles multifichiers et deux éditions fictives de 5 et 10 Mio en mode Author. Le parcours des panneaux suit. Les options de souris et de réseau restent facultatives. La fermeture groupée est désactivée pendant le test.

Le fichier Retour-Varians-Oxygen-0.42.0-….json est enregistré dans un sous-dossier de Varians-Tests. Pour le copier, utilisez Varians → Retrouver un retour local… Le test du gestionnaire d’extensions reste séparé.


Extension pour Oxygen XML Editor 29 de bureau, sous licence [Apache 2.0](LICENSE).
Elle synchronise les passages TEI avec les images de plusieurs témoins, en modes Text et Author.
Le développement a bénéficié d’une assistance par IA générative.

## Installation

Extraire le kit d’installation, ouvrir Installer.html et suivre les indications.
Pour un premier essai hors ligne, ouvrir demonstration/Deux-temoins.xml et choisir
**Varians → Suivre la TEI active**. Voir le [guide](Guide-Varians-Oxygen-0.42.0.txt).
Le paquet est expérimental et sans certificat éditeur Oxygen.

## Deux paquets distincts pour Oxygen 29

Pour travailler sur une édition, utiliser le catalogue public ou Varians-Oxygen-0.42.0-installation.zip. Ce plugin ne comporte ni commande de recette, ni pilote de souris, ni lancement automatique de tests.

Pour tester sur un compte dédié sans autre Varians, extraire Varians-Oxygen-0.42.0-recette.zip et lire native/LISEZ-MOI.txt. Le descripteur recette/updateSite.xml installe Varians QA. Les deux profils utilisent le même identifiant et les mêmes vues. Désinstaller l’un avant d’installer l’autre. Les commandes de recette et de consultation des retours décrites ci-dessous concernent uniquement Varians QA. Le parcours automatique est local. Pour un essai HTTPS manuel, chaque serveur doit être autorisé. Le refus empêche la requête.

## Développement

Après clonage, activer le contrôle local avant tout commit avec
`git config core.hooksPath .githooks`. Le contrôle de l’index intervient avant le
commit local. La vérification GitHub intervient après transfert du code.
Travailler avec les seuls exemples fictifs fournis. Conserver les données de
recherche, les rapports réels et les archives historiques hors du dépôt.

Avec Python 3.11 ou supérieur et Node.js 20 ou supérieur, depuis la racine du dépôt propre, lancer

```sh
python3 guard.py
python3 guard.py --index
python3 -m unittest test_guard
node tests/site07.cjs installer/Installer.html
node tests/report14.cjs
```

Pour reconstruire les quatre archives, installer lxml et un JDK 21. Préparer
un dossier SDK **extérieur** au dépôt avec les sept JAR Oxygen 29.0.0.0
listés dans sdk.sha256. Le fichier oxygen-29.0.0.0.jar est nommé api.jar,
les six autres prennent le nom de leur artefact sans version.
Consulter les [conditions du SDK](https://www.oxygenxml.com/sdk_agreement.html).
Exécuter `python3 build_plugin.py /chemin/vers/SDK`.
Les tests Swing se déroulent hors écran. Les paquets vérifiés sont écrits dans dist/.
Le contrôle visuel final se fait dans Oxygen sur un poste de travail.

## Révision des fichiers diffusables

public.sha256 énumère chaque entrée autorisée, à l’exception de lui-même.
Après examen du diff, mettre à jour uniquement les lignes des fichiers approuvés
avec leurs nouvelles empreintes SHA-256 calculées sur les octets du dépôt.
Pour ajouter un chemin, ajuster également la liste explicite de .gitignore.
Ne jamais régénérer le manifeste sur un répertoire de travail contenant des données privées.
Les archives sont assemblées à partir de la liste contrôlée. Les ressources et
classes du JAR doivent correspondre octet par octet aux fichiers attendus.
Un contrôle d’intégrité ne remplace pas la relecture des modifications du manifeste.
Voir aussi [les mentions de tiers](THIRD_PARTY_NOTICES.md).

## Interface multilingue

**Varians → Langue** propose les sept langues de Varians. Le premier lancement utilise la langue d’affichage de Java si elle est prise en charge, sinon le français. Une sélection manuelle s’applique au redémarrage d’Oxygen. Elle est locale au profil Java. Les menus, la barre de navigation, la mosaïque et les principales commandes des panneaux sont traduits. Les confirmations des tests, les avertissements et les principaux diagnostics suivent aussi la langue choisie. Les journaux, les erreurs internes et certains détails techniques conservent leur texte d’origine.

Chaque catalogue XML regroupe 15 chaînes partagées avec Varians et 160 chaînes propres à Oxygen. Sans argument, `python3 sync_i18n.py` vérifie les paramètres, les clés et l’empreinte des 105 libellés de l’instantané de Varians indiqué dans le script. Pour comparer à une nouvelle version, exécuter `python3 sync_i18n.py /chemin/vers/Varians/i18n`. L’option `--apply` met à jour les seules clés partagées après examen des différences. Relire le diff et comparer de nouveau au répertoire externe avant de remplacer la référence et le commit dans sync_i18n.py. Actualiser les empreintes des fichiers approuvés. Aucun accès au projet de l’utilisateur n’est nécessaire.

## Validation

Le [workflow GitHub Actions](https://github.com/MarjorieBurghart/Varians-plugin-for-Oxygen/actions/workflows/check.yml) vérifie les sources, les rapports simulés et les empreintes des sept JAR du SDK. Il compile avec Java 21 et exécute les tests Swing hors écran puis dans des fenêtres sur un écran virtuel Xvfb. Pour reproduire cette seconde étape sous Linux, lancer `VARIANS_DISPLAY_TEST=1 python3 build_plugin.py /chemin/vers/SDK`. Il produit les archives du plugin, de l’installation, de la recette et des sources. Les JAR Oxygen restent extérieurs aux livrables.

Pour le test distinct dans l’application installée, suivre la [procédure sur poste](native/LISEZ-MOI.txt). Sur Windows, lancer native/Test-Oxygen.cmd depuis le kit de recette extrait. Le lanceur emploie Node.js et appelle uniquement la recette locale. Les rapports ne sont jamais transmis automatiquement.

Pour exécuter aussi le contrôle du lecteur natif en local, lancer `node tests/native24.cjs`.

## Livraisons

Après contrôle de main, le workflow dépose les quatre archives et SHA256SUMS dans une Release publique. Il relit les pièces jointes avant de publier le brouillon. Une version déjà publiée est conservée. Le numéro de version des paquets et celui du tag avancent ensemble. Les anciennes archives privées de travail ne doivent jamais être ajoutées à la distribution.

## Contrôles 0.42.0

Sous Linux, prévoir Xvfb, xauth, une police japonaise (Noto CJK) et Google Chrome.
Lancer `python3 tests/web27.py` pour tester les deux pages hors ligne à deux largeurs.
Le test injecte uniquement une simulation dans des copies temporaires des pages.
Les commandes essentielles, l’état et le tableau suivent la langue choisie. Le journal
technique et le guide long restent en français. Le choix du navigateur est indépendant
de la langue du plugin. Les fenêtres Swing sont testées à 1280 × 800 (100 %) et
1920 × 1200 (200 %). Les assertions de largeur portent sur Suivre, Lignes et Page.
Les tests de navigation cliquent dans les deux folios fictifs B1 et B2.

RACCOURCIS DU PANNEAU TÉMOIN
Avec le focus dans le panneau, Alt + ↑ ou ↓ rejoint le jalon précédent ou suivant. Maintenir Alt et Maj et appuyer sur L pour cadrer les lignes, P pour la page entière, F pour activer ou suspendre le suivi, N pour changer de page associée, R pour réessayer après un échec et V pour examiner les alertes. Les raccourcis des commandes masquées sont inactifs. Si le système intercepte une combinaison, utiliser Tab puis Espace sur le bouton. Les raccourcis ne sont pas globaux dans Oxygen.

PARCOURS XINCLUDE 0.42.0
Le lanceur ouvre deux fragments inclus dans chapter.xml, lui-même inclus dans master.xml. Il vérifie sept positions en mode Text puis les sept mêmes en mode Author, avec retour au premier fragment dans chaque mode. Le témoin B passe de B1 à B2. A et C restent sur A1 et C1. C possède des identifiants distincts et réutilise une copie de l’image fictive de A.
Ne pas intervenir pendant le test. En cas d’interruption, vérifier les onglets temporaires. Le parcours classique sur un fichier unique suit ce contrôle. Toutes les options du menu de test incluent cette étape.
Le lanceur exige pour une nouvelle exécution 14 contrôles, dont sept par mode, deux fragments, deux niveaux et trois témoins dans multiFile. Un seul moniteur laisse le résultat global partiel. Le lecteur HTML vérifie ce champ et indique son absence dans les anciens rapports. Utiliser le lanceur ou node Oxygen.cjs --review suivi du chemin du JSON. Une relecture est identifiée par archived.

## Catalogue et cycle de vie

La [procédure native](native/LISEZ-MOI.txt) distingue les confirmations du gestionnaire Oxygen, les observations de la JVM et les contrôles du plugin. Les tests de paquet dans Actions utilisent le vrai kit précédent, un serveur HTTP local et des JVM isolées avec le SDK. Ils ne pilotent pas le gestionnaire de bureau.

Sur main, après la publication de la version, Actions prépare un site limité à index.html, updateSite.xml, au ZIP du plugin, aux empreintes et aux deux fichiers de licence et d’attribution. Le site est indépendant du catalogue officiel. Si nécessaire, activer Settings → Pages → GitHub Actions avec un compte habilité, puis relancer Varians checks via Run workflow sur main au commit de la version. Ne jamais sélectionner la racine du dépôt comme source. Le dépôt et les archives de version sont publics. Les bilans des utilisateurs doivent rester privés.

## 0.42.0 — Cycle de vie

Le lanceur Python reconnaît chaque nouvelle JVM par un identifiant éphémère transmis seulement à ses processus enfants. Il contrôle la fermeture des sessions, les requêtes HTTP, les deux versions publiques puis le profil de recette et l’absence de la classe après retrait. Le bilan local distingue les étapes incomplètes, les validations partielles et les parcours terminés. Les confirmations du gestionnaire restent manuelles. Voir [la procédure](native/LISEZ-MOI.txt).

Actions éprouve le diagnostic avec de véritables JVM sous Windows et Linux et des classes du SDK. Les scénarios du gestionnaire sont simulés. Une recette Oxygen indépendante demeure nécessaire.

SUIVI ET DIAGNOSTIC DES ALIGNEMENTS — 0.42.0

Le JSON peut désigner un témoin par son identifiant ou son sigle. Le libellé descriptif ne sert pas à l’identification. Les noms du témoin et du pivot peuvent manquer dans les métadonnées. Le format, sa version, la structure des pages et les liens restent contrôlés.

Si le panneau invite à vérifier l’identité du témoin ou du pivot, consulter le diagnostic. Les mentions witness_mismatch et pivot_mismatch signalent une discordance avec le projet. Le fichier associé par le projet reste utilisé. Vérifier la correspondance avant de s’appuyer sur les données. Une discordance du témoin de base affecte tous les panneaux.

Un ordre entier tel que 2.0 est accepté. Une fraction, une valeur non numérique ou un entier hors limites entraîne la mention invalid_order. La ligne est traitée comme si son ordre était absent. Les positions des erreurs JSON se comptent depuis 1 en unités UTF-16.

Après un changement d’éditeur en échec, revenir sur le fichier valide. En cas d’échec de l’indexation, le plugin réessaie après 1, 2, 4, 8, 16 puis 30 secondes au maximum. Une modification relance le suivi.

Choix des images par témoin (0.42.0, ticket nº 10 B2)

auto conserve les images du JSON, y compris les anciens blocs iiif. Un chemin file ou path est relatif au dossier de project.xml. Sans source déclarée, la TEI peut encore fournir une image.
none conserve les liens de texte mais masque les images et leurs zones cliquables dans les panneaux Varians. Cette option ne modifie ni les données ni l’affichage propre à Oxygen.
files associe les noms reconnaissables puis distribue les fichiers encore disponibles dans l’ordre déclaré. Sans alignement, les sauts de page du témoin permettent de parcourir les fichiers. Vérifiez cet ordre avant usage.
iiif utilise le manifeste disponible localement, sa sélection et les liens pageLink et ocrLink. Les surfaces sont numérotées avant sélection en ignorant les canevas sans image. Les identifiants de remplacement iiif-NNNN gardent le rang brut. Une association ambiguë laisse le panneau sans image et signale ambiguous_canvas. Ajoutez un pageLink explicite pour la résoudre. Avec localCopy, une copie indexée disponible est prioritaire. À défaut le panneau peut demander l’image distante. Le service IIIF a priorité sur une vignette directe. Un échec de décodage peut déclencher une demande pour l’image de secours, soumise au même contrôle d’accès. Le plugin ne télécharge pas le manifeste pendant la résolution. Si celui-ci manque, vérifiez manifest_unavailable et les sources du JSON. Une sélection impossible à contrôler est bloquée.

La recette 0.42.0 vérifie aussi le choix des images dans chacun des deux fragments. Les références graphiques TEI de cette copie de test sont volontairement erronées. A utilise la liste locale du projet, B un chemin fourni par son JSON et C une copie locale IIIF avec un premier canevas vide. Le rapport courant doit inclure imagePolicy avec la valeur true et imageHashes égal à 42. Chaque étape vérifie les empreintes des trois fichiers avant de poursuivre. Un rapport simulé ne valide pas Oxygen sur le poste.

TEXTES SYNCHRONISÉS À PART — 0.42.0

Associer le project.xml de l’édition. Le fichier maître et les parties incluses connues au moment de l’association partagent le même projet pendant la session. Si la liste des inclusions change, associer de nouveau le projet. Enregistrer les autres fragments avant un changement d’onglet. Seul le tampon actif remplace sa version sur disque.

Exemple pour une édition dont le témoin pivot est A. Le fichier s01.xml reste dans la numérotation commune. Le fichier s02.xml a son dossier alignments/s02/ contenant A.json et B.json. La présence d’au moins un fichier JSON suffit. Les noms de fichiers correspondent aux identifiants des témoins, pas à leurs sigles. Les lignes de s02.xml sont comptées séparément dès la première ligne. Les fragments inclus dans s02.xml héritent de ce segment, sauf si leur propre dossier leur donne une synchronisation indépendante.

Pour changer le pivot de s02, ajouter dans project.xml, au niveau de witnesses, la déclaration suivante dans Varians avant de recharger le projet.

<parts><part name="s02" base="B"/></parts>

Sans cette déclaration, le pivot de l’édition est conservé. Une déclaration seule ne crée pas de segment. La première déclaration complète d’un même nom est retenue. La première partie portant ce nom dans le parcours des inclusions utilise le dossier associé. Éviter les noms de fichiers identiques.

Dans Text ou Author, ouvrir la partie et placer le curseur après un jalon. Au changement de texte, le panneau utilise son pivot et ses correspondances. Un témoin sans alignement ni jalon utilisable affiche « Texte absent ». Les panneaux conservent leurs réglages. Le clic sur un lien renvoie aux positions du segment actif. Dans Author, le passage par le maître assemblé suppose que les jalons exposés par Oxygen correspondent à ceux de l’assemblage.

Diagnostic
• unknown_witness — fichier JSON sans témoin déclaré, ignoré.
• unknown_base — pivot inconnu, recours au pivot de l’édition.
• no_base_alignment — JSON du pivot absent pour le texte. Vérifier son dossier.
• unknown_part — déclaration sans partie correspondante.
• duplicate_name — deux chemins ont le même nom de partie.
• incomplete_part et duplicate_part — déclaration incomplète ou répétée, ignorée.

La recette automatique vérifie maintenant deux segments avec changement de pivot A/B. Elle contrôle les trois témoins, les positions de ligne et les liens inverses à chaque étape. Le bilan attendu contient segments égal à 2 et pivots égal à A/B dans multiFile.

### Vérifier la concordance avec Varians

La compilation rejoue tests/images35.json avec Images35.java. Les 77 cas fictifs conservent 228 cibles obtenues avec Varians Python (révision 1ead219). Ils comparent le chemin ou l’URL retenus pour une page entière, avant adaptation de la taille à l’écran. Ils couvrent les permutations de trois pages, les liens manuels et OCR, les services IIIF 1 à 3, les conflits, les sélections et les fichiers manquants. Les chemins locaux attendus sont relatifs au dossier du projet de test. Le test ne contacte aucun serveur d’images. Pour actualiser les références, rejouer les cas avec apply_witness_image_policy pour les sources locales et avec parse_manifest puis resolve_pages pour les canevas. Comparer les cibles de page_image_request sans recadrage. Examiner chaque différence avant de modifier les attentes.

### Réactivité en mode Author

Les mesures de la recette indiquent le nombre de captures Author et la durée maximale de copie du texte et de lecture des jalons sur le fil Swing, en millisecondes. Les contrôles SDK utilisent des nœuds simulés. Le délai après la dernière frappe est de 260 à 2 000 ms selon la taille du document et la durée observée. Le texte et les jalons restent capturés ensemble. Les empreintes des dépendances sont réutilisées si la taille, la date et l’identité du fichier sont stables. Après un remplacement externe qui conserve ces trois valeurs, utiliser Actualiser.

### Images de grande taille et compatibilité

Le plugin limite le décodage à 40 millions de pixels par image et réduit ce plafond si la mémoire disponible pour la JVM est faible. Le plafond de la source reste fixé à 80 millions de pixels. Un nouvel essai est possible après un échec de mémoire. Les coordonnées sans grille explicite suivent le pas de sous-échantillonnage.

Une version de projet inconnue est lue avec avertissement. Les types d’images sont insensibles à la casse. Une dimension décimale IIIF est tronquée. Un cache sans source est accepté, une source contradictoire reste refusée. Les adresses HTTP et les déclarations DOCTYPE restent bloquées. Pour plusieurs références facs, une seule cible explicitement attribuée à chaque témoin est requise. Une ambiguïté est signalée dans le diagnostic.


Recette de fin de cycle dans Oxygen 29

Réserver un compte de test vierge. Le cycle complet utilise les deux kits publics 0.41.0 et 0.42.0, puis Varians QA 0.42.0 après retrait du plugin courant. Inutile de lancer les anciennes recettes séparément. Les confirmations du gestionnaire d’extensions restent manuelles. Aucun projet de recherche n’est nécessaire.

Après les 14 étapes sur deux fragments, Varians QA crée deux éditions fictives dans son dossier de test. Il ouvre chacune en mode Author, relève 20 480 puis 40 960 jalons et ferme les exemplaires intacts. Les champs capture5Ms et capture10Ms mesurent une seule capture du texte et des ancres sur le fil de l’interface par fichier de 5 et 10 Mio. Ils excluent le temps d’ouverture et le calcul en arrière-plan. Une mesure supérieure à 100 ms signale un point à examiner. La temporisation adaptative réduit la fréquence des captures sans garantir leur durée.

Le bilan Retour-Varians-Cycle-0.42.0-….json dans Varians-Tests réunit les étapes du gestionnaire, les contrôles de la JVM, les compteurs Text et Author, les 42 vérifications d’images et les deux mesures. Il reste sur le poste. Si le parcours est interrompu, conserver le bilan incomplet. Les fichiers détaillés dans le sous-dossier Auto restent disponibles sur place. Un écran unique peut donner un résultat partiel. Les essais manuels facultatifs de souris et de réseau sont distincts.

### Construction et langues

Sous Linux, vérifier que la locale C.UTF-8 est installée puis exécuter les tests avec LC_ALL=C.UTF-8 et LANG=C.UTF-8. La JVM peut interpréter les noms de fichiers accentués avant de lire les options d’encodage du contenu. GitHub Actions fixe la locale Linux, lit la version de plugin/plugin.xml et reprend la version de départ de native/Cycle.py. Les numéros présents dans les exemples de retour, les guides et le lecteur des archives doivent rester cohérents à chaque publication. La vérification des catalogues couvre 248 clés par langue et les paramètres des messages. Les messages des bibliothèques et du système peuvent suivre la langue du poste.
