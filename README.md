# Varians for Oxygen 0.24.0

Extension pour Oxygen XML Editor 29 de bureau, sous licence [Apache 2.0](LICENSE).
Elle synchronise les passages TEI avec les images de plusieurs témoins, en modes Text et Author.
Le développement a bénéficié d’une assistance par IA générative.

## Installation

Extraire le kit d’installation, ouvrir Installer.html et suivre les indications.
Pour un premier essai hors ligne, ouvrir demonstration/Deux-temoins.xml et choisir
**Varians → Suivre la TEI active**. Voir le [guide](Guide-Varians-Oxygen-0.24.0.txt).
Le paquet est expérimental et sans certificat éditeur Oxygen.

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

Pour reconstruire les trois archives, installer lxml et un JDK 21. Préparer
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
