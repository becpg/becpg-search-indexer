# Licences de becpg-search-indexer (#35261)

Vérification du 16/12/2026, avant la première distribution de l'indexeur (SaaS et on-premise).

## Origine du code

- Le dépôt est un fork de `Alfresco/alfresco-community-search` (GitHub), l'édition communautaire de
  l'indexeur Elasticsearch/OpenSearch qu'Alfresco (Hyland) a publiée en septembre 2026 sous
  **LGPL v3** (`LICENSE.txt`, pom parent `alfresco-search-community-parent`, en-têtes « This file is
  part of the Alfresco software… GNU Lesser General Public License »). L'édition Enterprise
  (`alfresco-elasticsearch-connector`) n'est pas utilisée : aucun artefact Enterprise ni dépôt
  Maven privé dans les poms.
- Les modules d'origine gardent leur en-tête Alfresco : ce sont des fichiers modifiés, la LGPL v3
  impose d'en conserver les mentions et d'indiquer les modifications (commentaires `beCPG:` et
  historique git).
- Le module `becpg-search-indexer-extensions` est du code beCPG : en-tête « Copyright (C) 2026
  beCPG », LGPL v3 (contrôlé par `license-maven-plugin`, `check-file-header`, dans son pom).

## Ce que l'on distribue

| Élément | Licence | Remarque |
|---|---|---|
| Indexeur (modules Alfresco modifiés + extensions beCPG) | LGPL v3 | Sources à fournir à qui reçoit le binaire : le dépôt et ses tags suffisent (dépôt public ou sur demande pour l'on-premise) |
| Dépendances embarquées (Spring Boot, client OpenSearch…) | Voir `ATTRIBUTION-NOTICE.MD`, généré par `scripts/generate-notice.py` | Le build échoue sur une licence non admise (`add-third-party`, `failOnMissing`, liste Alfresco des licences admises) |
| Pilote MySQL `mysql-connector-j` (image `becpg-search-indexer`, `/opt/becpg/lib`) | GPL v2 avec *Universal FOSS Exception* | L'exception autorise sa distribution avec une œuvre sous licence libre comme la LGPL v3 ; il reste un jar séparé, non modifié, téléchargé depuis Maven Central à la construction de l'image. Alternative sans GPL : le pilote MariaDB Connector/J (LGPL 2.1), à valider sur MySQL 8 |
| Image `becpg-opensearch` (OpenSearch 2.19 + plugins sécurité, Index Management, `repository-gcs`) | Apache 2.0 | Image officielle `opensearchproject/opensearch` ; NOTICE d'OpenSearch conservé dans l'image |

## Points de vigilance

- **Pas de mélange avec du code Enterprise** : ne rien recopier de `alfresco-elasticsearch-connector`
  ni des images Enterprise d'Alfresco (licence propriétaire).
- **Reversement à Alfresco** : les correctifs génériques des modules d'origine peuvent repartir vers
  `alfresco-community-search` (PR, CLA Hyland à signer) ; les extensions beCPG restent chez beCPG.
- **Marques** : « Alfresco » et « OpenSearch » sont des marques ; les images et la documentation
  parlent de « becpg-search-indexer » et de « becpg-opensearch », sans laisser croire à un produit
  Alfresco ou OpenSearch officiel.
- **Distribution on-premise** : livrer avec l'image le texte de la LGPL v3 (`LICENSE.txt`), le
  NOTICE et l'adresse des sources correspondant au tag livré.
