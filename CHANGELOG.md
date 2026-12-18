# Changelog of becpg-search-indexer

beCPG releases of the indexer, newest last. Each block is written by `release.sh`: the commits between the
previous beCPG release tag and the new one. The images of a release are `becpg-search-indexer:<version>` and
`becpg-opensearch:<OpenSearch version>-<version>` (see "Images" in `README.md`).

## [ 1.0.0 ] - jeu. 17 déc 2026 17:31:19 CET

* InProgress #35261 - [Setup] Document the upgrades that need a reindex
* InProgress #35261 - [Bug] Index every locale of the multilingual properties so a characteristic is found by its name in any language
* InProgress #35261 - [Setup] Let the dev copy run an indexer image built from a given commit
* InProgress #35261 - [Setup] Let the semantic copy set the minimum k-NN similarity of the repository
* InProgress #35261 - [Feature] Clear the vectors of an entity whose embedding text is gone
* InProgress #35261 - [Setup] Turn the entity vectors on in the dev copy to try the hybrid search and the similar products in Share
* InProgress #35261 - [Setup] Point the POC indexer at the mounted MySQL driver hidden by the config mount
* InProgress #35261 - [Setup] Call the Sonar scanner by its full coordinates since the upstream parent does not declare it
* InProgress #35261 - [Feature] Report the closure backlog in the indexer status and document the backlog
* InProgress #35261 - [Bug] Queue the closure cascade entities beyond the budget in a durable backlog drained in the background
* InProgress #35261 - [Setup] Point the semantic copy at the moved slim OpenSearch image
* InProgress #35261 - [Bug] Keep the connections of the embedding stand-in alive and add the aspect queries of the end-to-end test
* InProgress #35261 - [Setup] Add the becpg_sem copy to test the semantic search end to end on the dev data
* InProgress #35261 - [Setup] Point the vector doc at the moved slim OpenSearch image
* InProgress #35261 - [Setup] Build, scan and publish becpg-opensearch-slim, the on-premise OpenSearch image, with the two other images
* InProgress #35261 - [Setup] Build and release the indexer from master, the single branch of the repository
* InProgress #35261 - [Setup] Put the beCPG copyright and LGPL v3 header on the files merged from the vector and model branches
* InProgress #35261 - [Feature] Vectorise the aspect texts built by the repository in a nested field next to the whole text
* InProgress #35261 - [Feature] Build the nested data list types from the content models of the repository and raise the nested field limit
* InProgress #35261 - [Setup] Try nested aspect vectors in the vector search POC
* InProgress #35261 - [Setup] Add the structured hybrid and similar raw material scripts to the vector search POC
* InProgress #35261 - [Bug] Read the repository models at once when a node holds a namespace the indexer does not know yet
* InProgress #35261 - [Bug] Accept a green cluster while the bench waits for yellow with one node down
* InProgress #35261 - [Setup] Add a three-node OpenSearch bench with transport and HTTPS from one cell CA, failover, scale-out and indexer truststore checks
* InProgress #35261 - [Setup] Build the slim OpenSearch image with the k-NN plugin on demand
* InProgress #35261 - [Setup] Add the vector search POC of the dev copy and document its results
* InProgress #35261 - [Feature] Add the labels of associations and data list rows to the entity text and an embed-backfill admin action
* InProgress #35261 - [Setup] Put the beCPG copyright and LGPL v3 header on the beCPG extensions and record the licence check of the fork
* InProgress #35261 - [Setup] Add the Cloud Build CI and delivery pipelines, Sonar declaration, image scan and release script
* InProgress #35261 - [Bug] Skip unreadable locale values instead of dropping the whole node
* InProgress #35261 - [Feature] Lower the await clock skew margin to 250 ms
* InProgress #35261 - [Bug] Hint the first page of a date window too
* InProgress #35261 - [Bug] Hint MySQL to read the node pages of a date window from its transactions
* InProgress #35261 - [Bug] Read the data lists of one entity in the acceptance script with guessContainer
* InProgress #35261 - [Bug] Add the phrase analyzers to an existing content index without dropping copy_to and meta
* InProgress #35261 - [Setup] Add the REST acceptance script of the dev copy
* InProgress #35261 - [Bug] Accept an ACL tracker within its polling interval as caught up and read the bench values in UTF-8
* InProgress #35261 - [Setup] Exclude survey and regulatory score lines from the flat index like the repository
* InProgress #35261 - [Setup] Test the node page hint installation through the real chain of connector decorators
* InProgress #35261 - [Bug] Reach the connector repository through the Spring AOP proxies of its retry decorator
* InProgress #35261 - [Bug] Hint the node pages through the connector named parameter template so that they stay in its transaction
* InProgress #35261 - [Bug] Install the MySQL node page hints once the JDBC template exists instead of in a post-processor it never reaches
* InProgress #35261 - [Bug] Hint MySQL to read the reindexByIds node pages in id order instead of sorting the whole remaining range
* InProgress #35261 - [Setup] Run the first full indexing of the dev copy with the one-shot reindexByIds job
* InProgress #35261 - [Bug] Write the bcrypt password rows of dev copy accounts that only had an MD4 password
* InProgress #35261 - [Setup] Create the missing local accounts of the dev copy and resume a load after its import
* InProgress #35261 - [Setup] Add the dev copy benchmark kit of the OpenSearch search
* InProgress #35261 - [Setup] Give OpenSearch a 1 GB heap in the low memory and on-premise profiles
* InProgress #35261 - [Bug] Retry a failed ACL tracking cycle after seconds instead of a doubled polling interval
* InProgress #35261 - [Bug] Trace deleted data list lines by LINE_ID and clear the beCPG fields of archived entities
* InProgress #35261 - [Setup] Add the Dockerfiles of the beCPG OpenSearch and indexer images
* InProgress #35261 - [Feature] Add the on-premise compose file of the OpenSearch search with its French guide
* InProgress #35261 - [Feature] Document the entity vectors and add a recall@k bench of the lexical, k-NN and hybrid searches
* InProgress #35261 - [Feature] Compute entity vectors asynchronously through becpg-ai and write them as k-NN fields, disabled by default
* InProgress #35261 - [Setup] Serve the content models to the POC indexer so that it reads the namespace prefixes from the repository
* InProgress #35261 - [Bug] Keep the referencing entity lookup of the closure cascade within the OpenSearch result window
* InProgress #35261 - [Setup] Enable the nested data lists and the closures in the POC indexer
* InProgress #35261 - [Feature] Document the multi-instance indexer, tenant field and repository namespace prefixes as implemented
* InProgress #35261 - [Feature] Nest data lists on entity documents and propagate line and composition changes by partial updates
* InProgress #35261 - [Feature] Pre-compute where-used, collection and specification closures of entities with recursive SQL
* InProgress #35261 - [Feature] Generate the data list line fields nested on entity documents from the beCPG models
* InProgress #35261 - [Feature] Read the namespace prefixes from the repository content models with the prefix file as fallback
* InProgress #35261 - [Feature] Write the Alfresco tenant of each node in a TENANT keyword field
* InProgress #35261 - [Feature] Serve the admin API per instance and keep the single-instance endpoints on the default instance
* InProgress #35261 - [Feature] Index several repositories from one indexer process through a hot reloaded instance registry
* InProgress #35261 - [Setup] Trim the native heap of OpenSearch and the indexer and lower the indexer heap to 256 MB in the low memory profile
* InProgress #35261 - [Setup] Lower the OpenSearch heap of the low memory POC profile to 768 MB
* InProgress #35261 - [Setup] Add a low memory profile to the search POC
* InProgress #35261 - [Bug] Hold indexing until the repository has installed the content index mapping
* InProgress #35261 - [Bug] Wake the ACL tracker on await instead of waiting for its 30 s polling
* InProgress #35261 - [Setup] Let the POC repository wait for the indexer through its await API
* InProgress #35261 - [Setup] Enable the write deduplication and the type exclusion in the POC indexer with a 30 s window overlap
* InProgress #35261 - [Feature] Trigger an indexing cycle on demand so that waiting for the index no longer waits for the polling delay
* InProgress #35261 - [Feature] Never index the data list item types the repository excluded from Solr
* InProgress #35261 - [Bug] Stop rewriting the nodes already indexed by an earlier continuous window
* InProgress #35261 - [Setup] Write bulks of 200 documents in the POC indexer to keep OpenSearch under its circuit breaker
* InProgress #35261 - [Setup] Add the OpenSearch and Solr comparison measures to the POC and poll every 2 s like the Solr test tracker
* InProgress #35261 - [Setup] Restart the POC indexer until the repository schema exists
* InProgress #35261 - [Setup] Enable the exact term search on text and mltext properties in the POC repository
* InProgress #35261 - [Setup] Give the POC OpenSearch 4 GB of heap and limit the concurrent content updates
* InProgress #35261 - [Bug] Raise the OpenSearch update script cache and compilation rate, exhausted by the upstream update scripts
* InProgress #35261 - [Bug] Log why the search engine refuses an ACL reindex
* InProgress #35261 - [Bug] Read only the needed index settings, the typed client cannot parse the Alfresco analyzers
* InProgress #35261 - [Setup] Size the POC OpenSearch and indexer from the first measures and configure the admin API
* InProgress #35261 - [Setup] Map the beCPG namespaces in the POC indexer and add the search IT runner
* InProgress #35261 - [Feature] Add the multi-instance and query side designs
* InProgress #35261 - [Feature] Add the status and await API and the admin web UI
* InProgress #35261 - [Security] Reindex the nodes whose ACL changed through an inherited permission
* InProgress #35261 - [Feature] Index peer associations as searchable keyword fields, with mapping registration and stale field cleanup
* InProgress #35261 - [Setup] Add the beCPG extensions module, auto-configured in the batch indexing application
* InProgress #35261 - [Setup] Add a POC stack running a beCPG repository on OpenSearch with this indexer
* [ACS-13661] bump tomcat to 11.0.30 (#118)
* [skip ci] Prepare next development version 5.11.0-A.7-SNAPSHOT


## [ 1.0.1 ] - jeu. 17 déc 2026 17:34:12 CET

* InProgress #35261 - [Setup] Drop the single-use m2 volume Cloud Build rejects in the delivery build
* [skip ci][Release]: Update CHANGELOG.md for 1.0.0 release


## [ 1.0.2 ] - jeu. 17 déc 2026 17:53:13 CET

* InProgress #35261 - [Security] Patch the system packages of the indexer image and move OpenSearch to 2.19.9
* [skip ci][Release]: Update CHANGELOG.md for 1.0.1 release


## [ 1.0.3 ] - Fri Dec 18 09:56:26 CET 2026

* InProgress #35261 - [Setup] Use scorecard-action 2.6.0, the 2.4.0 image is no longer pullable
* InProgress #35261 - [Setup] Add CodeQL and Scorecards, keep Dependabot to security alerts
* InProgress #35261 - [Setup] Build with mvn in the README, the repository has no wrapper
* InProgress #35261 - [Setup] Prepare the public release: beCPG README and notice, English licensing and on-premise guide, public images after a clean scan, internal bench moved out
* [Cleanup] Update dependencies of week 51 in becpg-search-indexer
* [Cleanup] Fix SonarQube issues of week 51 in becpg-search-indexer
* [skip ci][Release]: Update CHANGELOG.md for 1.0.2 release


## [ 1.0.4 ] - Fri Dec 18 10:07:08 CET 2026

* InProgress #35261 - [Bug] Skip the integration tests in the delivery build, failsafe 3.7 ignores skipTests
* [skip ci][Release]: Update CHANGELOG.md for 1.0.3 release


## [ 1.0.5 ] - Fri Dec 18 16:59:49 CET 2026

* InProgress #35261 - [Feature] Keep the k-NN plugin in the cell OpenSearch image for the hybrid search
* [skip ci][Release]: Update CHANGELOG.md for 1.0.4 release

