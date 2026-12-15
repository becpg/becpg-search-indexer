# Multi-instance indexer: design

Status: design; steps 1 and 2 of the plan, the per-instance admin API, the `TENANT` field and the namespace prefixes
read from the repository are implemented (lot L1, see section 15). Scope: one `becpg-search-indexer` process per cell that indexes
about 20 Alfresco repositories (one MySQL 8 database each) into one OpenSearch index per repository,
with about 20 worker threads shared fairly between them.

All class names below were checked against the fork (Alfresco Search Community 5.11, Spring Boot 4.2,
Spring Batch 6.1) and against `alfresco-database-connector` 1.8.0 (bytecode only). Items that could not
be verified are listed in "Open questions".

---

## 1. Upstream wiring as it is today

The app is a single Spring Boot context built by `org.alfresco.elasticsearch.batchindexing.BatchIndexingApp`
(`@SpringBootApplication(scanBasePackages = "org.alfresco.elasticsearch.batchindexing", exclude = DataSourceAutoConfiguration)`
plus `@Import` of `StandaloneReindexNodeRole`, `ElasticsearchReindexByDateJobConfig`, `ElasticsearchReindexByIdJobConfig`,
`PrefixNamespaceConfig`, `RetryBackOffConfig`, `DataSourcesConfig`, `ElasticsearchDatasourceBatchConfig`,
`MetadataRepositoryConfig`, `RepositoryDescriptorItemWriter`). Everything is a singleton bound to one repository.

| Concern | Upstream bean / class | Driven by | Scope in a multi-instance process |
|---|---|---|---|
| Repository DB pool | `DataSourcesConfig#dataSource` (Hikari, `spring.datasource.*`, `maximumPoolSize=20`) | `spring.datasource.url/username/password` | **per instance** |
| Repository tx manager | `DataSourcesConfig#transactionManager` (`@Primary`) + Boot `TransactionTemplate`, `JdbcTemplate` | the DataSource | per instance |
| DB access | `MetadataRepositoryConfig#metadataRepository`: `MetadataRepositoryCachingDecorator(retry(MetadataRepositoryTransactionDecorator(DatabaseConfig.createDbSpecificRepo(...))))` | `DatabaseProperties` (`@Value`: `spring.datasource.url`, `alfresco.dbType`, `alfresco.reindex.pathCacheSize`, `alfresco.cache.timeout.seconds`, `alfresco.reindex.whereInClauseLimit`) | per instance (holds the child-assoc LRU and tag caches) |
| Spring Batch job repository | `DataSourcesConfig#getDataSource` (`batchDataSource`, HSQLDB `jdbc:hsqldb:mem:batch`), `#jobRepository` (retry proxy), `ElasticsearchDatasourceBatchConfig` (schema script) | `spring.batch.datasource.*` | per instance (see 7.4: it grows without bound today) |
| Jobs and steps | `ElasticsearchReindexByDateJobConfig#reindexByDateJob/#reindexByDateStep/#reindexByDateItemReader` (step-scoped, `fromTime`/`toTime` job parameters) | `alfresco.reindex.batchSize/pageSize/...` | per instance |
| Processing pipeline | `SharedBatchProcessingConfig#processors` (`CompositeItemProcessor`), `#pathResolver`, `#reindexTaskExecutor` (`ThreadPoolTaskExecutor`, `concurrentProcessors`) | `ReindexingCoreProperties` | per instance |
| Writers | `BatchIndexingBatchConfig#writer` (composite via `ReindexWriterComposer`), `#contentTransformDirectWriter` (`writeConcurrency`), `ReindexWriterConfig` | `ElasticsearchProperties#indexName` | per instance (index name is read from `ElasticsearchProperties` by `ElasticSearchUpdateOperationsImpl`, `ReindexPathFieldsBuilder`, `ContentRequestBuilder`, `AbstractElasticsearchRequestBuilder`, cascade services, `WatermarkBootstrap`) |
| Content text | `ContentTransformConfig#contentTransformClient` (`WebClient` on `alfresco.repository.url` + `/service/api/solr/textContent`, header `X-Alfresco-Search-Secret`) | `alfresco.repository.url`, `alfresco.content.transform.*` | per instance |
| Accepted media types | `AcceptedContentMediaTypeCacheConfig` / `AcceptedContentMediaTypesCache` | `alfresco.accepted-content-media-types-cache.base-url` | per instance (transform config of that repository) |
| Namespace prefixes | `PrefixNamespaceConfig` (map loaded from `alfresco.reindex.prefixes-file`, mutable via `setPrefixUriMap`) | file | per instance (custom client models differ) |
| Continuous loop | `ContinuousReindexingConfig#continuousReindexingService` -> `ContinuousReindexingService` (own single-thread `ScheduledExecutorService` named `continuous-reindex`, one job at a time, catch-up loop, exponential backoff) | `alfresco.reindex.continuous.*` | per instance |
| Watermark | `ElasticsearchWatermarkStore` (index `alfresco.reindex.continuous.watermarkIndexName`, fixed doc id `reindexByDate-watermark`, optimistic concurrency on `_seq_no`), `WatermarkBootstrap` | | per instance |
| Dead letters | `DeadLetterConfig` (`DlqWriter`, `DlqReader`, 8 listeners) on `alfresco.reindex.dead-letter.indexName` | | per instance |
| Health | `ContinuousReindexingMonitor` (a `HealthIndicator`, wired into the liveness group by name) | | per instance state, **process** liveness |
| Metrics | `MetricsBeansConfig`, `ContinuousReindexingMetrics` on the Boot `MeterRegistry` | | per instance (meter names would collide in one registry) |
| OpenSearch client | `SearchEngineRestClientConfigurations` (`@ConditionalOnMissingBean(OpenSearchClient.class)`) | `spring.elasticsearch.*` | **shared** |
| Mediation filter, content-indexing filter | `FilteringConfig`, `ContentIndexingFilterConfig` | files | shared or per instance (cheap, keep per instance) |

Facts that shape the design:

- `ContinuousReindexingService.TERMINATE_JVM` calls `System.exit(1)` on a watermark conflict and on
  `onUnresolvedNamespace=stop`. In a shared process one bad repository would kill the 19 others.
- The batch job repository is in-memory HSQLDB and nothing purges it: every poll launches a new
  `JobInstance` (`run.id = currentTimeMillis`). At a 30 s poll that is 2,880 job instances a day for
  one repository, about 57,600 a day for 20. `alfresco.metrics.reindex.max-retained-jobs` only caps meters.
- The connector selects nodes with `store.identifier = 'SpacesStore'` hard-coded in the private
  `SqlMetadataRepository$SqlNodeQueryBuilder.NODE_SELECT_TEMPLATE` (also in the archive sub-query).
  `DbType.mysql` maps to `SqlMetadataRepository`. `AlfrescoNode` carries `getProtocol()` but no store identifier.
- Spring Batch 6 `ChunkOrientedStep#setTaskExecutor` parallelises only the **processing** of the items of a
  chunk (`processChunkConcurrently`); read and write stay on the step thread.
- The metadata repository retry proxy (3 attempts, up to 30 s) plus Hikari `connectionTimeout` (30 s default)
  plus the chunk retry of `StepConfigurer` means a dead database can hold a thread for minutes.

## 2. Options for the per-instance bean graph

### A. One Spring Boot child context per instance (chosen)

Each instance gets its own `ConfigurableApplicationContext`, started with
`new SpringApplicationBuilder(BatchIndexingApp.class).web(WebApplicationType.NONE)` and an
`ApplicationContextInitializer` that:

1. puts a `MapPropertySource` named `becpg-instance-<id>` **first** in the environment (instance overlay, section 5);
2. registers the few shared singletons (`OpenSearchClient`, the fair scheduler, the content-fetch limiter,
   the status registry) with `beanFactory.registerSingleton(...)` so the upstream `@ConditionalOnMissingBean`
   back off and reuse them.

The child is **not** given a parent context. With a parent, autowiring by type also sees ancestor beans:
Boot creates `applicationTaskExecutor` (a `ThreadPoolTaskExecutor`), an `ObjectMapper`, transaction managers...
in the parent, and the upstream factory methods that inject `ThreadPoolTaskExecutor reindexTaskExecutor` or
`PlatformTransactionManager` would then rely on parameter-name fallback. Explicit singleton registration keeps
the shared surface to a whitelist.

Pros: reuses the upstream `@Configuration` classes untouched, so every upstream merge keeps working; each
repository is isolated (caches, pools, job repository, failures); stop = `context.close()`, which runs the upstream
destroy methods (`ContinuousReindexingService#destroy`, Hikari close). Cons: start time (estimated 2 to 4 s per
child, started 4 at a time) and memory per context (estimated 15 to 30 MB of bean metadata; classes are loaded
once because all children share the application class loader). Both are measured in step 0 of the plan.

### B. Manual factories

A beCPG `InstanceIndexerFactory` builds the ~60 objects by hand (data source, decorated metadata repository,
reader, processors, writers, step, job, watermark store, service).

Pros: lighter, no condition evaluation per instance. Cons: duplicates the wiring of `SharedBatchProcessingConfig`,
`ElasticSearchReIndexConfig`, `ReindexWriterConfig`, `BatchIndexingBatchConfig`, `DeadLetterConfig`,
`ContinuousReindexingConfig`, `ContentTransformConfig`, `CascadeConfig`, `DataSourcesConfig`; every upstream
release that adds a listener or a writer silently diverges; the beCPG extension beans of the other tracks
(associations, ACL cascade) would need a second, non-Spring registration path.

### Decision

Option A. Maintenance cost dominates: the fork tracks upstream, and option A turns the multi-instance feature
into ~10 beCPG classes beside upstream instead of a parallel copy of its wiring. The memory cost is bounded
and paid once per instance (section 8).

The single-instance mode stays the default: nothing changes when `becpg.indexer.multi-instance.enabled` is
false (default **false**, an exception to the "default enabled" rule because the switch changes the process
topology and the main class).

## 3. Process layout

```
BecpgMultiInstanceIndexerApp  (parent Boot app, web server, no Alfresco beans)
 |- InstanceRegistryLoader         reads /etc/becpg-indexer/instances.yaml, polls for changes
 |- InstanceLifecycleManager       diff -> start / stop / restart child contexts
 |- FairCyclePermits               global fair Semaphore(workers)
 |- ContentFetchLimiter            global Semaphore(maxConcurrentContentFetches)
 |- InstanceStatusRegistry         per-instance state for the status API, await API and web UI (other tracks)
 |- OpenSearchClient               the only OpenSearch client of the process
 `- child context "client-a"  = BatchIndexingApp graph + beCPG extensions + instance overlay
    child context "client-b"
    ...
```

New code, all in `becpg-search-indexer-extensions`, package `fr.becpg.search.indexer.multiinstance`:

| Class | Role |
|---|---|
| `BecpgMultiInstanceIndexerApp` | parent `@SpringBootApplication(scanBasePackages = "fr.becpg.search.indexer.multiinstance")`, excludes `BecpgIndexerAutoConfiguration` and `DataSourceAutoConfiguration` so no Alfresco bean lands in the parent |
| `InstanceDefinition` (record) | one registry entry, validated |
| `InstanceRegistryParser` | YAML -> `List<InstanceDefinition>`, validation, per-entry SHA-256 fingerprint |
| `InstanceRegistryLoader` | polls the file (default 30 s), parses, publishes a diff |
| `InstanceRegistryDiff` (record) | added / removed / changed ids |
| `InstanceLifecycleManager` | applies a diff; bounded parallel start; graceful stop |
| `InstancePropertyOverlay` | `InstanceDefinition` -> `Map<String, Object>` of upstream properties |
| `InstanceContextFactory` | builds a child with `SpringApplicationBuilder`, the overlay and the shared singletons |
| `FairJobLauncherPostProcessor` | child `BeanPostProcessor`: wraps the `JobLauncher` bean (section 6) |
| `InstanceCircuitBreaker` | CLOSED / OPEN / HALF_OPEN per instance, DB probe |
| `InstanceTerminationAction` | replaces `TERMINATE_JVM` (section 9, upstream change U1) |
| `JobRepositoryPurgeListener` | child `JobExecutionListener`: deletes finished job instances (section 7.4) |
| `LimitedContentTransformClient` | subclass of `ContentTransformClient` that takes a permit of `ContentFetchLimiter` |
| `InstanceMdcTaskDecorator` | puts `instance=<id>` in the SLF4J MDC on executor threads |
| `InstanceStatusRegistry` | read model for the status track |

The child keeps the normal `BecpgIndexerAutoConfiguration` (associations, ACL cascade and other tracks),
plus `InstanceChildConfiguration` (the post processors and listeners above), registered through
`SpringApplicationBuilder#sources`.

## 4. Instance registry

### 4.1 File

Mounted from a Kubernetes Secret (it carries passwords and shared secrets) at
`becpg.indexer.multi-instance.registry-file=/etc/becpg-indexer/instances.yaml`.

```yaml
defaults:
  indexPrefix: becpg-                # main index = <indexPrefix><id> unless index is set
  repositoryUrlTemplate: http://{id}-alfresco:8080/alfresco
  overrides:                         # whitelisted upstream properties, applied to every instance
    alfresco.reindex.batchSize: 500
instances:
  - id: client-a                      # [a-z0-9][a-z0-9-]{0,39}; part of index names, MDC and URLs
    enabled: true
    db:
      url: jdbc:mysql://mysql-client-a:3306/alfresco?useSSL=true
      username: alfresco
      password: "..."                # or passwordFile: /etc/becpg-indexer/secrets/client-a-db
    repository:
      url: http://client-a-alfresco:8080/alfresco
      sharedSecret: "..."
    index: becpg-client-a             # optional; must match the repository's search subsystem index (or alias)
    stateIndex: alfresco-reindex-state   # optional; only to adopt the watermark of an existing single-instance run
    tenants: none                    # none | all (section 10)
    overrides:
      alfresco.reindex.continuous.maxGapAge: 0
```

Validation (`InstanceRegistryParser`): unique ids; id pattern; JDBC URL starts with `jdbc:mysql:`; index names
lower case and unique across instances; overrides restricted to a whitelist (`alfresco.reindex.batchSize`,
`pageSize`, `concurrentProcessors`, `alfresco.reindex.continuous.*` except `watermarkIndexName`,
`alfresco.content.transform.timeout`, `writeConcurrency`, `alfresco.content-indexing.filter.*`,
`alfresco.reindex.prefixes-file`); a key outside the whitelist rejects the entry, not the file.
Secrets never reach logs or the status API: `InstanceDefinition#toString` masks them.

### 4.2 Hot reload

- Kubernetes updates a mounted Secret by swapping the `..data` symlink, which `WatchService` does not report
  reliably. The loader therefore **polls** (default every 30 s): read, hash the whole file, stop if unchanged.
- Parse failure or invalid file: keep the running set, log one error, expose `registry.lastError` in the status API.
  An invalid entry is skipped; the other entries apply.
- Diff by id with a fingerprint of the normalised entry:
  - added -> start a child;
  - removed or `enabled: false` -> stop: `ContinuousReindexingService#stop()` (cancels the schedule, lets the
    running cycle end), wait for the instance's cycle permit to be released (timeout 2 min), `context.close()`;
  - changed -> stop then start. The watermark lives in OpenSearch, so a restart resumes where it stopped.
- Indices of a removed instance are **not** deleted; deletion is an explicit admin action.
- Starts run at most 4 in parallel (`becpg.indexer.multi-instance.start-parallelism`). A child that fails to start
  is marked `FAILED_TO_START` and retried with backoff (1 min doubling to 30 min); it never blocks the others.

## 5. Per-instance properties (overlay)

`InstancePropertyOverlay` produces, for instance `<id>`:

| Property | Value | Why |
|---|---|---|
| `spring.datasource.url/username/password` | registry | repository DB |
| `alfresco.dbType` | `mysql` | no URL sniffing |
| `spring.datasource.hikari.pool-name` | `db-<id>` | logs, metrics |
| `spring.datasource.hikari.maximumPoolSize` | `3` | 1 reader + 2 processing threads (see 7.2) |
| `spring.datasource.hikari.minimumIdle` | `0` | idle instances hold no connection |
| `spring.datasource.hikari.idleTimeout` | `60000` | |
| `spring.datasource.hikari.connectionTimeout` | `5000` | fail fast so the breaker decides, not Hikari |
| `spring.datasource.hikari.initializationFailTimeout` | `-1` | a child must start while its DB is down |
| `spring.datasource.hikari.readOnly` | `true` | the indexer never writes the repository DB |
| `spring.batch.datasource.url` | `jdbc:hsqldb:mem:batch-<id>` | isolated job repository |
| `spring.batch.datasource.hikari.maximumPoolSize` | `2` | |
| `elasticsearch.indexName` | `index` or `<indexPrefix><id>` | |
| `alfresco.reindex.continuous.watermarkIndexName` | `stateIndex` or `becpg-indexer-state-<id>` | section 7.1 |
| `alfresco.reindex.dead-letter.indexName` | `becpg-indexer-dlq-<id>` | |
| `alfresco.repository.url` | registry or template | content text endpoint |
| `alfresco.content.transform.sharedSecret` | registry | |
| `alfresco.accepted-content-media-types-cache.base-url` | `<repository.url>/../transform/config` or registry | to confirm per deployment |
| `alfresco.reindex.jobName` | empty | continuous mode, never one-shot |
| `alfresco.reindex.concurrentProcessors` | `2` | |
| `alfresco.reindex.batchSize` / `pageSize` | `500` | halves the chunk memory (section 8) |
| `alfresco.reindex.pathCacheSize` | `5000` | child-assoc LRU of the connector |
| `alfresco.content.transform.writeConcurrency` | `4` | bounded again globally by `ContentFetchLimiter` |
| `spring.main.web-application-type` | `none` | only the parent serves HTTP |
| `spring.application.name` | `becpg-indexer-<id>` | |
| `becpg.indexer.multi-instance.enabled` | `false` | the child is a normal single-instance graph |
| `becpg.indexer.instance-id` | `<id>` | read by the beCPG beans of the child (MDC, status) |

Registry `defaults.overrides` then `instances[].overrides` are applied last.

## 6. Shared threads and fair scheduling

### 6.1 Cycle level: fair permits around the job launch

Each child keeps its upstream `ContinuousReindexingService` and its own `continuous-reindex` thread (20 mostly
sleeping threads; cheap). Fairness is added where the work starts: `FairJobLauncherPostProcessor` wraps the child's
`JobLauncher` bean in a JDK proxy that implements all the bean's interfaces and intercepts `run(Job, JobParameters)`:

1. if `InstanceCircuitBreaker` is OPEN: throw `InstanceUnavailableException` at once. Upstream
   `handleCycleFailure` then backs off (`pollingInterval * 2^n`, capped by `maxPollingInterval`, 5 min). No permit is taken.
2. if HALF_OPEN: probe the DB (`SELECT 1`, query timeout 3 s, on the instance `DataSource`); failure -> OPEN again.
3. `FairCyclePermits.acquire()`: a `java.util.concurrent.Semaphore(workers, true)`. The fair semaphore is FIFO, so
   when more instances are ready than permits, they are served in arrival order. A repository in catch-up
   re-acquires a permit for every chunk (upstream loops `runCycle` per `maxWindow` chunk with a
   `catchUpPollingInterval` sleep), so it goes back to the end of the queue after each chunk and cannot starve the others.
4. set MDC `instance=<id>`, delegate, record the outcome in the breaker and in `InstanceStatusRegistry`, release.

`workers` (`becpg.indexer.multi-instance.workers`, default 20) caps the number of jobs running at once. With 20
instances and 20 permits every instance has its own slot; the permits matter when a cell grows past the pool or
during a mass catch-up after an OpenSearch outage.

No upstream change is needed for this: the proxy is applied by a `BeanPostProcessor`, and a bean that also
implements `JobOperator` keeps that interface.

### 6.2 Item level

The upstream step uses `reindexTaskExecutor` for concurrent processing of a chunk. Per instance it stays a small
`ThreadPoolTaskExecutor` (`concurrentProcessors=2`, core threads time out), which bounds the process to
`instances x 2` processing threads and matches the Hikari pool of 3. `InstanceMdcTaskDecorator` is set on it by
a `BeanPostProcessor` before initialisation.

A single shared processing pool was considered and rejected: the bean must stay a `ThreadPoolTaskExecutor`
(that is the injected type in `ElasticsearchReindexByDateJobConfig#reindexByDateStep`), and a shared queue gives
no better fairness than the per-cycle permits.

### 6.3 Content fetch

`ContentTransformDirectWriter` fetches up to `writeConcurrency` texts in parallel, each up to
`maxResponseSizeMb` (10 MB). `LimitedContentTransformClient` (overrides `transformContent(Long)`) takes a permit of
the global `ContentFetchLimiter` (default 24) so the process never holds more than 24 texts in flight whatever the
number of busy instances. It replaces the `contentTransformClient` bean through a child configuration that
declares the same bean name (bean overriding is enabled upstream).

### 6.4 OpenSearch down

OpenSearch is shared: when it is down, every instance fails and backs off on its own, which is acceptable
(upstream behaviour, capped at 5 min). The status API reports one cluster-level error instead of 20.

## 7. Per-instance state in OpenSearch and in memory

### 7.1 Index naming

| Index | Name | Created by |
|---|---|---|
| Main | `<indexPrefix><id>`, default `becpg-<id>`; must equal the index (or alias) configured in that repository's search subsystem | the repository (mapping `dynamic: false`) |
| Watermark | `becpg-indexer-state-<id>` | `ElasticsearchWatermarkStore#ensureIndexExists` (hidden) |
| Dead letters | `becpg-indexer-dlq-<id>` | `DlqWriter#ensureIndexExists` |

Per-instance state and DLQ indices were chosen over one shared index because the watermark document id is the
package-private constant `ElasticsearchWatermarkStore.WATERMARK_DOC_ID` and `DlqReader` drains a whole index:
sharing would need upstream changes in both. Cost: 2 single-shard hidden indices per instance (40 primaries for 20
instances), far below the default `cluster.max_shards_per_node` of 1000. Add an index template `becpg-indexer-*`
with `number_of_shards: 1` and the cluster replica policy, because `ensureIndexExists` only sets `hidden`.
Removing an instance = deleting `becpg-<id>`, `becpg-indexer-state-<id>`, `becpg-indexer-dlq-<id>`.

Migration of the POC (single instance on `alfresco-reindex-state`): set `stateIndex: alfresco-reindex-state` for
that instance once, or copy the watermark document to the new index before switching.

### 7.2 DB pool of 3

Reader: one connection per page query. Processing: `ReindexEventPathAdderProcessor` and the beCPG association
processor call the metadata repository from the 2 processing threads. ACL cascade (other track) runs on the cycle
thread between jobs. Total 3. A larger `concurrentProcessors` override must raise `maximumPoolSize` too; the parser
enforces `maximumPoolSize >= concurrentProcessors + 1`.

### 7.3 Caches

All caches are per child and bounded: connector child-assoc LRU (`pathCacheSize`, 5000), tag map (whole
`cm:taggable` set of the repository; small for beCPG), `AcceptedContentMediaTypesCache`, path caches of the writers.
`CacheInvalidationListener` stays per child.

### 7.4 Spring Batch job repository purge (mandatory)

`JobRepositoryPurgeListener` (`JobExecutionListener#afterJob`, child bean) deletes every finished `JobInstance`
of `reindexByDate` except the last 5 with `JobRepository#deleteJobInstance` (default method in Batch 6). The
upstream `ContinuousReindexingService` only reads the returned `JobExecution`, never the repository history, so
purging is safe. `ResourcelessJobRepository` was rejected: it keeps a single job instance and the DLQ drain and
by-id jobs may run beside the continuous job.

This leak also exists in single-instance mode; the listener is useful there too and is not tied to the
multi-instance switch (`becpg.indexer.job-repository-purge.enabled`, default true).

## 8. Memory budget (estimates, to measure in step 0)

| Item | Per instance | 20 instances |
|---|---|---|
| Child context (bean definitions, condition report, proxies) | 15-30 MB | 300-600 MB |
| HSQLDB job repository, purged | < 5 MB | < 100 MB |
| Hikari pool of 3 + MySQL driver buffers | 2-5 MB | 40-100 MB |
| Connector caches (5000 child assocs, tags) | 5-15 MB | 100-300 MB |
| Chunk in flight (500 nodes with properties, ACL, paths, bulk JSON) | 10-25 MB when busy | 200-500 MB if all busy |
| Content texts in flight | global cap 24 x 10 MB | 240 MB worst case |
| Parent (Boot web, OpenSearch client, registry, status) | | 150-250 MB |
| **Total heap** | | **~1.2-2.1 GB** |

Recommendation: `-Xmx3g`, container `mem_limit` 4 GiB, `-XX:+UseG1GC`, `-XX:MaxMetaspaceSize=256m` (classes are
shared by all children). Step 0 replaces these estimates with measured numbers; if a child exceeds 40 MB of
retained heap at idle, revisit option B for the heaviest parts only.

## 9. Failure isolation

### 9.1 Circuit breaker per instance

`InstanceCircuitBreaker`, driven by the job outcomes seen in the `JobLauncher` proxy:

- CLOSED -> OPEN after 3 consecutive failed cycles whose cause chain contains a connectivity error
  (`java.sql.SQLTransientConnectionException`, `org.springframework.jdbc.CannotGetJdbcConnectionException`,
  `java.net.ConnectException`, `java.sql.SQLNonTransientConnectionException`).
- OPEN for a cooldown of 1 min, doubling to 15 min; no permit, no thread held.
- HALF_OPEN: the next launch probes the DB; success -> CLOSED, failure -> OPEN with the next cooldown.
- Non-connectivity failures (mapping error, bulk rejection) do not open the breaker; upstream backoff handles them
  and the DLQ records them.

The pod liveness must not depend on any instance: one dead database must never restart the indexing of 19 others.
The parent liveness group contains `livenessState` and a `multiInstanceSchedulerHealth` indicator that reports DOWN
only when no instance has started or finished a cycle for `stuckThreshold` while at least one instance is CLOSED.
The upstream `continuousReindexingMonitor` stays inside each child and feeds the per-instance status.

### 9.2 Termination

`ContinuousReindexingService` takes a `Runnable terminationAction`; the upstream config passes `TERMINATE_JVM`.
In a child it becomes `InstanceTerminationAction`: mark the instance `STOPPED_FATAL` with the reason (watermark
conflict, or unresolved namespace with `onUnresolvedNamespace=stop`), close the child context on another thread,
never call `System.exit`. A registry change for that instance restarts it.

A watermark conflict means two writers on the same instance. Deploy the indexer with
`strategy: Recreate` (never two pods of the same cell at once).

## 10. Alfresco multi-tenancy

Verified in `alfresco-community-repo` tag `26.3.0.128`, `repository/src/main/java/org/alfresco/repo/tenant/MultiTServiceImpl.java`:
tenant stores are named by prefixing the identifier with `@<tenant>@` (`SEPARATOR = "@"`, `getName(StoreRef)`),
so tenant nodes live in `workspace://@acme@SpacesStore` and `archive://@acme@SpacesStore` in the **same** database
as the default domain. The search side already knows a `TENANT` field (`QueryConstants.FIELD_TENANT = "TENANT"`),
and `SOLRTrackingComponentImpl` derives the tenant from the store (ACLs from the ACL change set).

Consequence for the indexer: the connector query hard-codes `store.identifier = 'SpacesStore'`, so **tenant nodes
are never indexed** today. Design:

- Unit of indexing stays the Alfresco instance (one DB, one pool, one main index, one watermark). Tenants of an
  instance share them; they are rarely large enough to justify their own cursor.
- `tenants: all` in the registry switches the child's `metadataRepository` bean to
  `BecpgMySqlMetadataRepository extends SqlMetadataRepository`, overriding the protected
  `getNodeQueryBuilder()` with a `TenantAwareNodeQueryBuilder implements SqlMetadataRepository.NodeQueryBuilder`
  whose store predicate is `(store.identifier = 'SpacesStore' or store.identifier like '@%@SpacesStore')`
  (the template is private, so the builder re-implements the select, about 200 lines; the archive sub-query
  matches the archive store of the same tenant). The bean is redeclared under the upstream name
  `metadataRepository` with the same decorator chain as `MetadataRepositoryConfig`.
- `TenantFieldProcessor` (appended to the `processors` chain by the processors track) writes `TENANT` = tenant
  domain, or empty for the default domain. `AlfrescoNode` has no store identifier, so the tenant is resolved by
  primary key: `select s.identifier from alf_node n join alf_store s on s.id = n.store_id where n.id = ?`, with an
  LRU keyed by node id. The lookup is skipped entirely when the instance has no tenant store
  (`select count(*) from alf_store where identifier like '@%'` at start and every hour).
- The mapping is `dynamic: false`, so `TENANT` must be declared as a `keyword` in the index mapping created by the
  repository, and the query side must add the tenant filter. Without that filter, enabling `tenants: all` would
  leak documents across tenants through search: it stays off until the query side is confirmed.
- No custom `_routing`: one index per instance is already small, and tenant routing would create hot shards.

## 11. Minimal upstream changes vs additions

| # | Upstream class | Change | Needed for | Avoidable? |
|---|---|---|---|---|
| U1 | `org.alfresco.elasticsearch.batchindexing.config.ContinuousReindexingConfig#continuousReindexingService` | take `ObjectProvider<Runnable>` qualified `continuousReindexingTerminationAction`, default `ContinuousReindexingService.TERMINATE_JVM` (about 5 lines) | 9.2 | yes, by a child `BeanDefinitionRegistryPostProcessor` that rewrites the `continuousReindexingService` definition, but that depends on the factory method signature; U1 is cleaner and upstreamable |
| U2 | none in Java; distribution entry point | start `fr.becpg.search.indexer.multiinstance.BecpgMultiInstanceIndexerApp` when multi-instance: `java -cp app.jar -Dloader.main=... org.springframework.boot.loader.launch.PropertiesLauncher`, or a `Start-Class` switch in the distribution | 3 | yes if `PropertiesLauncher` reads the jar as built (to verify) |

Everything else is added beside upstream: the wrapping of `JobLauncher`, `reindexTaskExecutor` and
`contentTransformClient`, the purge listener, the tenant-aware repository and the per-instance property overlay all
go through `BeanPostProcessor`s, bean overriding (`spring.main.allow-bean-definition-overriding=true`, already set
upstream) and properties. Unchanged upstream classes: `ContinuousReindexingService`, `ElasticsearchWatermarkStore`,
`WatermarkBootstrap`, `DlqWriter`, `DlqReader`, `DataSourcesConfig`, `MetadataRepositoryConfig`,
`SharedBatchProcessingConfig`, `ElasticsearchReindexByDateJobConfig`, `BatchIndexingBatchConfig`,
`ContentTransformConfig`, `PrefixNamespaceConfig`, `BatchIndexingApp`.

Interfaces with the other tracks:

- Status API, await API and web UI live in the **parent** and read `InstanceStatusRegistry`
  (instance id, state, breaker state, watermark `lastSuccessfulToTimeEpochMs`, lag = now - watermark, last cycle
  counts, consecutive failures, DLQ count). In single-instance mode the same interface has one entry, so those
  tracks code against it from the start. `waitForIndex` takes an instance id.
- Admin actions (reindex by ids or date, DLQ drain) target one child and launch its job through the same fair
  `JobLauncher` proxy.
- Associations and ACL cascade beans run inside each child unchanged; they must read the instance id from
  `becpg.indexer.instance-id` if they log or report.
- Metrics: each child gets its own `SimpleMeterRegistry` (declared in `InstanceChildConfiguration`, never shared
  with the parent), so upstream meters do not collide; beCPG status does not use Prometheus.

## 12. Implementation plan

| Step | Content | Effort | Exit criterion |
|---|---|---|---|
| 0 | Spike: parent app + 2 children on the POC stack (two MySQL schemas), no fairness | 2 d | both index; heap per idle child and start time measured; decision A confirmed or revised |
| 1 | `InstanceDefinition`, `InstanceRegistryParser` (validation, whitelist, masking, fingerprint), `InstanceRegistryLoader` (polling), `InstanceRegistryDiff` + unit tests | 2 d | diff and validation fully unit tested |
| 2 | `InstancePropertyOverlay`, `InstanceContextFactory`, `InstanceLifecycleManager` (parallel start, graceful stop, start retry) + unit tests on the overlay | 3 d | add / remove / change an entry at runtime without touching the others |
| 3 | U1 upstream change + `InstanceTerminationAction` | 0.5 d | a forced watermark conflict stops one instance only |
| 4 | `FairJobLauncherPostProcessor`, `FairCyclePermits`, `InstanceCircuitBreaker` (state machine unit tested), DB probe, MDC | 3 d | a stopped MySQL opens the breaker, holds no thread, recovers alone |
| 5 | `JobRepositoryPurgeListener` | 1 d | HSQLDB row count stable over 24 h |
| 6 | `LimitedContentTransformClient`, `ContentFetchLimiter`, executor decorator | 1 d | never more than N texts in flight (unit test with a latch) |
| 7 | `InstanceStatusRegistry`, parent liveness indicator, per-child meter registry; hand-over to the status track | 2 d | status JSON lists every instance with lag and breaker state |
| 8 | Packaging: entry point (U2), Secret + Deployment `Recreate`, index template `becpg-indexer-*`, runbook | 1.5 d | deployable on a test cell |
| 9 | Load test: 20 schemas, one in full backfill, one DB stopped | 2 d | lag of the 18 healthy instances < 2 poll intervals during the backfill |
| 10 | Tenants (after the query side is confirmed): `BecpgMySqlMetadataRepository`, `TenantAwareNodeQueryBuilder`, `TenantFieldProcessor`, mapping | 5-8 d | tenant node found only by its tenant |

Phase 1 (steps 0 to 9): about 18 days. Phase 2 (tenants): 5 to 8 days.

## 13. Risks

| Risk | Impact | Mitigation |
|---|---|---|
| Child context heavier than estimated | heap > 3 GB for 20 instances | measure in step 0; trim child auto-configuration (exclude web, actuator, Jackson autoconfig); fall back to manual factories for the heaviest beans |
| A `@ConditionalOnMissingBean` that does not see a registered singleton (registered too late) | duplicate OpenSearch clients | register shared singletons in the initializer (before refresh); assert one client in a test |
| Upstream renames `JobLauncher` usage (Batch 6 deprecates it for `JobOperator`) | fairness proxy bypassed | the proxy intercepts both `JobLauncher#run` and `JobOperator#start`; a test fails if the service launches without a permit |
| Long catch-up window (`maxWindow=30m` holding a bulk import of 500k nodes) | one permit held for a long time | fine while permits >= instances; otherwise lower `maxWindow` for that instance through overrides |
| Retry layers stacking on a dead DB | threads held minutes before the breaker opens | `connectionTimeout=5s`; breaker counts cycles, not attempts |
| Two pods on the same cell during a rollout | watermark conflicts on every instance | `strategy: Recreate`; conflict stops the instance, not the JVM |
| Index name mismatch between repository and indexer | searches miss new documents | set `alfresco.reindex.continuous.requireAlfrescoIndex=true` per instance so a missing main index blocks that instance; the status API shows the index name next to the repository URL |
| Tenant documents visible across tenants | data leak | `tenants: all` refused unless `becpg.indexer.tenants.query-filter-confirmed=true` |
| Prefix map differs per instance (custom client models) | `UnresolvedNamespaceException` | per-instance `alfresco.reindex.prefixes-file` override; `onUnresolvedNamespace=filter` default keeps indexing; DLQ records the node |

## 14. Open questions

1. Is Alfresco multi-tenancy used on any beCPG instance? If not, step 10 is dropped.
2. Does the repository's search subsystem (beCPG side) filter on `TENANT`, and is `TENANT` in the index mapping?
3. With tenants, are QName namespace URIs stored in `alf_namespace` with or without the `@tenant@` prefix?
   (`MultiTServiceImpl` also prefixes namespaces for tenant dictionaries.) Not verified.
4. Does `/service/api/solr/textContent?nodeId=<dbid>` return content of a tenant node when called with the shared
   secret? Not verified.
5. Can two tenant stores contain the same node uuid (ACP import keeping uuids)? The document `_id` comes from
   `AbstractElasticsearchRequestBuilder#getIdFromEvent`; a collision would merge two documents.
6. Is the transform configuration (`alfresco.accepted-content-media-types-cache.base-url`) per repository or one
   transform service per cell?
7. Does `PropertiesLauncher` with `-Dloader.main` start the jar produced by the distribution module unchanged (U2)?
8. Real heap and start time per child (step 0).

## 15. Implementation status (lot L1)

### 15.1 What exists

| Piece | Classes | Notes |
|---|---|---|
| Registry | `InstanceRegistryParser`, `InstanceEntryParser`, `OverrideWhitelist`, `InstanceDefinition`, `InstanceFingerprint`, `InstanceRegistryLoader` | YAML of section 4.1 (SnakeYAML `SafeConstructor`); `passwordFile` and `sharedSecretFile` read secrets from separate files; polled every `poll-interval`, a broken file keeps the running set and is reported once; `tenants: all` is refused until step 10 |
| Children | `InstancePropertyOverlay`, `InstanceContextInitializer`, `SpringInstanceContextFactory`, `InstanceLifecycleManager`, `StartRetryPolicy` | overlay of section 5 plus `spring.jmx.enabled=false` and the sniffer off; the parent `OpenSearchClient` and `RestClient` are registered in every child; the child drops `LoggingApplicationListener`; starts and stops on `start-parallelism` threads, chained per id; failed starts retried 1 min doubling to 30 min |
| Parent | `BecpgMultiInstanceIndexerApp`, `MultiInstanceConfiguration` | serves the admin API and UI, overrides the upstream liveness group (`livenessState` only) |
| Admin API | `InstanceDirectory` (`SingleInstanceDirectory`, `MultiInstanceDirectory`), `InstanceStatusCollector`, `AdminApiController`, `AdminWebConfiguration` | see 15.3 |
| Tenant | package `tenant` | see 15.4 |
| Namespaces | package `namespace` | see 15.5 |

Smoke-tested on a laptop with the packaged jar and an unreachable MySQL and OpenSearch: the parent starts in 2.3 s, the child
reaches the upstream `ElasticsearchWatermarkStore` with the shared client, fails, is reported `FAILED_TO_START` with
the root exception class, and the liveness stays UP. Not run yet against a live stack (step 0 of the plan: heap per
child, start time).

Not done (later steps): fair permits and circuit breaker (step 4), `InstanceTerminationAction` and upstream change U1
(step 3: a watermark conflict in a child still calls `System.exit`), job repository purge (step 5), content fetch limiter
(step 6), per-child meter registry and MDC (step 7), packaging and Helm (step 8). The startup readiness gate
(`becpg.indexing.wait-for-mapping`, 30 min) blocks a lifecycle thread while the node index of a new instance does not
exist: keep `start-parallelism` above the number of instances created at once, or lower that timeout per instance.

### 15.2 Starting the multi-instance process

```
java -Dloader.main=fr.becpg.search.indexer.multiinstance.BecpgMultiInstanceIndexerApp \
     -Dloader.path=/opt/drivers -cp app.jar org.springframework.boot.loader.launch.PropertiesLauncher \
     --becpg.indexer.multi-instance.registry-file=/etc/becpg-indexer/instances.yaml
```

`PropertiesLauncher` starts the jar as built (open question 7 answered). Without that main class nothing changes: the
image still runs `BatchIndexingApp`, single instance, configured by `spring.datasource.*` and `elasticsearch.indexName`.

| Key | Default | Meaning |
|---|---|---|
| `becpg.indexer.multi-instance.registry-file` | `/etc/becpg-indexer/instances.yaml` | registry |
| `becpg.indexer.multi-instance.poll-interval` | `30s` | registry polling |
| `becpg.indexer.multi-instance.start-parallelism` | `4` | children started or stopped at once |
| `becpg.indexer.multi-instance.default-instance` | empty | instance behind `/await`, `/poke`, `/actions`; empty = the only instance when there is exactly one |
| `becpg.indexer.multi-instance.start-retry-initial-delay` | `1m` | first retry of a failed start |
| `becpg.indexer.multi-instance.start-retry-max-delay` | `30m` | longest retry delay |
| `becpg.indexer.multi-instance.stop-timeout` | `2m` | wait for the children at shutdown |
| `becpg.indexer.multi-instance.child-application-class` | `org.alfresco.elasticsearch.batchindexing.BatchIndexingApp` | graph started per instance |

Whitelisted overrides: `alfresco.reindex.batchSize`, `pageSize`, `concurrentProcessors`, `alfresco.reindex.continuous.*`
(not `watermarkIndexName`), `alfresco.content.transform.timeout`, `writeConcurrency`, `alfresco.reindex.prefixes-file`,
`alfresco.accepted-content-media-types-cache.base-url`, `alfresco.content-indexing.filter.*`, `becpg.indexing.*`,
`becpg.assoc.*`, `becpg.acl-tracking.*`, `becpg.namespaces.*`, `becpg.tenant.*`. Keys are compared in relaxed-binding
form, so `watermark-index-name` is refused too. The pool size follows `concurrentProcessors + 1` (at least 3).

### 15.3 Admin API

| Endpoint | Single instance | Multi-instance parent |
|---|---|---|
| `GET /becpg/api/v1/instances` | one entry, `RUNNING` | every registry entry with its state (`STARTING`, `RUNNING`, `FAILED_TO_START`, `STOPPING`), start error (exception class only), next retry, plus the registry health (`loadedAt`, `lastError`, `rejections`) |
| `GET /becpg/api/v1/instances/{inst}/status` | its status | that child's status; a child that does not run gets a placeholder with its state and error |
| `GET /becpg/api/v1/instances/{inst}/await` | as `/await` | 404 unknown, 503 not running |
| `POST /becpg/api/v1/instances/{inst}/poke`, `/actions` | as `/poke`, `/actions` | 404 unknown, 503 not running |
| `GET /becpg/api/v1/status` | unchanged | every instance, the ones that do not run as placeholders |
| `GET /await`, `POST /poke`, `POST /actions` | unchanged | the default instance; 404 when none can be chosen |

The single-instance id is `becpg.admin.instance-id` (default `default`). Authentication is unchanged
(`X-Becpg-Search-Secret` or Basic): in the parent one admin secret covers every instance.

Repository side (not changed by L1): `SearchIndexServiceImpl` calls `<becpg.search.indexer.url>/becpg/api/v1/await`.
Against a multi-instance indexer it must call `/becpg/api/v1/instances/<id>/await`, for instance with a new
`becpg.search.indexer.instance` property (blank = the current path). Until then a cell can only serve the repository of
its `default-instance` through `/await`.

### 15.4 Tenant field

Every node document gets `TENANT` (keyword): the tenant domain read from its store (`@acme@SpacesStore` -> `acme`), or
`_DEFAULT_` for the default domain. `_DEFAULT_` rather than the empty string: it is the value the Alfresco Solr indexes
give to their `TENANT` field, and an explicit term cannot be confused with a missing field in a `term` query.

- `TenantPostProcessor` wraps the upstream `writer` (chunk level: one `alf_node`/`alf_store` query per chunk, skipped
  entirely while `select count(*) from alf_store where identifier like '@%'` is 0, checked every
  `becpg.tenant.store-check-interval`, default `PT1H`) and the upstream `addTagsPostProcessor` (writes the field).
  The tenant travels as a transient node property removed before the document is built, so it never reaches `PROPERTIES`.
- `TENANT` is put in the node index mapping as `keyword` before the first write (`dynamic: false`); a refusal (field
  already mapped with another type) is logged once.
- Today the connector only reads `SpacesStore` stores (section 1), so every document gets `_DEFAULT_`. Documents written
  before this change have no `TENANT` until they are rewritten: the query side must treat a missing `TENANT` as the
  default domain, or the index must be rebuilt.
- Keys: `becpg.tenant.enabled` (true), `becpg.tenant.store-check-interval` (`PT1H`), `becpg.tenant.query-batch-size` (1000).

### 15.5 Namespace prefixes from the repository

No repository change was needed: the indexer uses the two search web scripts the Solr trackers use, guarded by the
Alfresco `SOLRAuthenticationFilter` with the same `X-Alfresco-Search-Secret` header as the content text
(`alfresco.content.transform.sharedSecret`):

- `POST <alfresco.repository.url>/service/api/solr/modelsdiff` with `{"models":[{"name","checksum"}...]}` answers the
  new, changed and removed models;
- `GET <alfresco.repository.url>/service/api/solr/model?modelQName={uri}name` answers the M2 XML of one model, whose
  `<namespaces>` give the URI/prefix pairs.

`NamespacePrefixRefresher` reads every model once every singleton exists (before the continuous indexing starts), merges
the pairs onto the prefix file (`alfresco.reindex.prefixes-file`, kept as fallback) and calls
`PrefixNamespaceConfig#setPrefixUriMap`. When the repository does not answer, a WARN says that indexing goes on with the
prefix file, and the read is retried every `retry-interval`; afterwards only the changed models are read every
`refresh-interval`. In multi-instance mode each child reads its own repository, so client models no longer need a
per-instance prefix file.

| Key | Default |
|---|---|
| `becpg.namespaces.from-repository` | `true` (needs `alfresco.repository.url`; the deprecated `alfresco.acs.url` is not used) |
| `becpg.namespaces.refresh-interval` | `10m` |
| `becpg.namespaces.retry-interval` | `1m` |
| `becpg.namespaces.timeout` | `10s` per request |

Not verified against a live repository (the POC stack was down): the request format comes from the Alfresco
`AlfrescoModelsDiff`/`AlfrescoModelGet` web scripts.
