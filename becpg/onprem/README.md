# Recherche OpenSearch sur site (#35261)

`docker-compose.search.yml` ajoute la recherche OpenSearch à une installation beCPG sur site : un
OpenSearch à faible mémoire et l'indexeur beCPG en mode mono-instance. Il se pose **à côté** du
`docker-compose.yml` de beCPG et ne le modifie pas.

| Service | Rôle | Exposition |
|---|---|---|
| `becpg-opensearch` | index de recherche, sans plugin (image `becpg-opensearch-slim`, construite depuis `../images/opensearch-slim`) | aucun port publié, réseau `internal` seulement |
| `becpg-search-indexer` | lit la base beCPG et écrit l'index | interface d'administration sur `127.0.0.1:8095` seulement |

OpenSearch n'a ni plugin de sécurité ni port publié : seuls les conteneurs du réseau `internal` de
la pile beCPG le joignent. Ne jamais publier son port 9200.

## Budget mémoire

Mesuré sur le POC, une instance, pendant la campagne d'IT (datalists et fermetures indexées) :

| Pile | Mémoire utilisée |
|---|---|
| OpenSearch + indexeur | **1,70 Gio** |
| Solr (pour comparaison) | 1,54 Gio |

Limites posées par défaut : 1536 Mio pour OpenSearch (tas de 1 Gio), 768 Mio pour l'indexeur
(tas de 256 Mio), soit 2,3 Gio à réserver. Un tas de 768 Mio tient en mémoire (1,47 Gio) mais déclenche le disjoncteur d'OpenSearch sous charge (50 refus HTTP 429 pendant les IT, aucun avec 1 Gio). Les deux JVM rendent au système la mémoire native libérée
(`TrimNativeHeapInterval`, `MALLOC_ARENA_MAX=2`). Pendant la bascule, Solr et OpenSearch tournent
ensemble : prévoir les deux budgets jusqu'au retrait de Solr.

## Installation et bascule

Le dépôt crée l'index OpenSearch à son démarrage, et l'indexeur attend cet index : installation et
bascule vont donc ensemble. Jusqu'à la fin de la première indexation, la recherche de beCPG est
incomplète : basculer hors des heures ouvrées.

Dans le dossier de la pile beCPG (celui du `docker-compose.yml`) :

1. Copier `docker-compose.search.yml` dans ce dossier, et ajouter au `.env` de beCPG les lignes de
   `.env.example`. Docker Compose ne lit que le `.env` du dossier du projet : elles ne peuvent pas
   vivre dans un fichier à part. Générer les trois secrets par `openssl rand -hex 24`, renseigner
   `BECPG_SEARCH_INDEXER_VERSION`. `BECPG_DB_USER`, `BECPG_DB_PWD` et `SOLR_SHARED_SECRET` sont
   repris du `.env` existant. L'image beCPG de l'indexeur porte le pilote MySQL et les fichiers
   beCPG qu'il lit (`becpg/images/indexer` de ce dépôt) : rien d'autre à déposer.

2. Ajouter à `BECPG_EXTRA_PARAMS`, sur la même ligne, les options de la dernière ligne de
   `.env.example`. Elles remplacent le sous-système `solr6` par `elasticsearch`, nomment l'index
   `becpg`, activent la recherche exacte (`=champ:valeur`) sur les textes et gardent les points
   d'accès de suivi Solr (`search.solrTrackingSupport.enabled=true`), dont l'indexeur lit les
   modèles et qui laissent Solr à jour pour un retour arrière.

3. Vérifier la configuration fusionnée, puis démarrer : le dépôt redémarre avec ses nouvelles
   options, OpenSearch et l'indexeur démarrent.

   ```bash
   docker compose -f docker-compose.yml -f docker-compose.search.yml config -q
   docker compose -f docker-compose.yml -f docker-compose.search.yml up -d
   ```

4. Suivre l'indexation dans l'interface d'administration (voir « Administration ») : la recherche
   est complète quand le retard de l'instance tombe à zéro. Contrôler alors une recherche avancée
   et une recherche par code dans beCPG.

**Retour à Solr** : retirer les options de `BECPG_EXTRA_PARAMS` et relancer
`docker compose -f docker-compose.yml -f docker-compose.search.yml up -d becpg`. Le service `solr`
de beCPG continue de suivre le dépôt tant qu'il tourne : garder Solr pendant la période d'essai,
puis l'arrêter (`docker compose stop solr`) et retirer le service une fois la bascule validée.

## Réindexer

Toutes les commandes se lancent depuis le dossier de beCPG. Raccourci utilisé ci-dessous :

```bash
alias dcs='docker compose -f docker-compose.yml -f docker-compose.search.yml'
```

**Sur place, sans coupure** : réécrit tous les nœuds pendant que le planificateur est en pause,
l'index reste interrogeable. Depuis l'interface d'administration (compte `admin`, action
`reindex-from`), ou, curl demandant le mot de passe `BECPG_SEARCH_ADMIN_PASSWORD` :

```bash
curl -sf -u admin -X POST -H 'Content-Type: application/json' \
  -d '{"action":"reindex-from","fromTime":1}' http://127.0.0.1:8095/becpg/api/v1/actions
```

**À vide** (index abîmé, changement de mapping) : la recherche est incomplète jusqu'à la fin.

```bash
dcs stop becpg-search-indexer
dcs exec becpg-opensearch curl -sf -X DELETE \
  "http://localhost:9200/becpg,becpg-archive,alfresco-reindex-state,alfresco-reindex-dead-letter"
dcs restart becpg          # le dépôt recrée ses index
dcs start becpg-search-indexer
```

## Sauvegarde : snapshots sur disque

Les snapshots vont dans le volume `becpg_opensearch_snapshots`, ou dans le dossier de l'hôte
désigné par `BECPG_SEARCH_SNAPSHOT_DIR` (de préférence sous le dossier déjà sauvegardé du serveur).
L'image n'embarque pas Snapshot Management : la planification passe par la crontab de l'hôte.

Déclarer le dépôt de snapshots, une fois :

```bash
dcs exec becpg-opensearch curl -sf -X PUT http://localhost:9200/_snapshot/backup \
  -H 'Content-Type: application/json' \
  -d '{"type":"fs","settings":{"location":"/usr/share/opensearch/snapshots","compress":true}}'
```

Snapshot quotidien et purge au-delà de 14 jours (crontab de l'utilisateur qui exploite la pile,
`<dossier beCPG>` à remplacer) :

```cron
30 2 * * * cd <dossier beCPG> && docker compose -f docker-compose.yml -f docker-compose.search.yml exec -T becpg-opensearch curl -sf -X PUT "http://localhost:9200/_snapshot/backup/becpg-$(date +\%F)?wait_for_completion=true" -H 'Content-Type: application/json' -d '{"indices":"*,-.*","include_global_state":false}' >/dev/null
45 2 * * * cd <dossier beCPG> && docker compose -f docker-compose.yml -f docker-compose.search.yml exec -T becpg-opensearch curl -sf -X DELETE "http://localhost:9200/_snapshot/backup/becpg-$(date -d '14 days ago' +\%F)" >/dev/null
```

Les index d'état de l'indexeur font partie du snapshot : restauré, l'indexeur reprend à la marque
d'eau du snapshot et rattrape les transactions survenues depuis.

**Restaurer** :

```bash
dcs exec becpg-opensearch curl -sf "http://localhost:9200/_cat/snapshots/backup?v"
dcs stop becpg-search-indexer
dcs exec becpg-opensearch curl -sf -X DELETE \
  "http://localhost:9200/becpg,becpg-archive,alfresco-reindex-state,alfresco-reindex-dead-letter"
dcs exec becpg-opensearch curl -sf -X POST \
  "http://localhost:9200/_snapshot/backup/<snapshot>/_restore?wait_for_completion=true" \
  -H 'Content-Type: application/json' -d '{"indices":"*,-.*","include_global_state":false}'
dcs start becpg-search-indexer
```

Si le snapshot a plus de 24 heures, réécrire ensuite depuis sa date (action `reindex-from` avec
`fromTime` en millisecondes epoch) : l'indexeur ne remonte pas seul au-delà de 24 heures.

Sans snapshot, une réindexation à vide redonne le même index, en plus long : la base de beCPG reste
la source de vérité, la sauvegarde de la base suffit à reconstruire la recherche.

## Administration

L'interface de l'indexeur écoute sur `http://127.0.0.1:8095/becpg-admin/` du serveur seulement.
Depuis un poste : `ssh -L 8095:127.0.0.1:8095 <serveur>`, puis `http://localhost:8095/becpg-admin/`.
Deux comptes : `read` (consultation) et `admin` (actions), mots de passe du `.env`.

État d'OpenSearch :

```bash
dcs exec becpg-opensearch curl -sf "http://localhost:9200/_cluster/health?pretty"
dcs exec becpg-opensearch curl -sf "http://localhost:9200/_cat/indices?v"
```

## Points ouverts

- Les images `becpg-opensearch-slim` (`../images/opensearch-slim`) et `becpg-search-indexer`
  (`../images/indexer`) sont publiées par les builds du dépôt (`cloudbuild.yaml` sous le tag `master`,
  `cloudbuild.delivery.yaml` sur tag de release, `becpg-opensearch-slim` aussi sous la version d'OpenSearch,
  par exemple `2.19.1`). Avant la première livraison, `BECPG_OPENSEARCH_IMAGE` et `BECPG_SEARCH_INDEXER_IMAGE`
  désignent une image construite localement.
- Le contrôle de santé de l'indexeur suppose `curl` dans l'image de base Alfresco.
