# beCPG Search on OpenSearch - query side (Alfresco repository)

Status: design, not implemented. Scope: what has to change **inside the Alfresco repository** (Elasticsearch
search subsystem + beCPG core) so that the documents written by `becpg-search-indexer` can be queried the way
beCPG needs: associations as AFTS fields, tenant isolation, OpenSearch features beyond AFTS, and mapping ownership.

Sources read (line numbers refer to these exact revisions):

- Alfresco: `alfresco-community-repo`, tag `26.3.0.128`. Short prefix used below:
  `ES = repository/src/main/java/org/alfresco/repo/search/impl/elasticsearch`,
  `CTX = repository/src/main/resources/alfresco/subsystems/Search/elasticsearch/elasticsearch-community-context.xml`.
- beCPG: worktree `26.3.0` (commit `db652ce10c3`).
- opensearch-java: the repo pins `2.26.0` (`pom.xml` L119); API checked with `javap` on 2.21.0 and 3.11.0.

## 0. Key finding: almost everything can be done with bean overrides, not class copies

The search subsystem is a Spring child context (`core-services-context.xml` L1171-1179: bean `elasticsearch`,
category `Search`, type `elasticsearch`, instance id `elasticsearch`). `ChildApplicationContextFactory`
(L69, L135) also loads
`classpath*:alfresco/extension/subsystems/Search/elasticsearch/elasticsearch/*-context.xml` **after** the
subsystem's own files, so a beCPG context file there can redefine any bean id of `CTX`. Every hook we need is
a bean with a public, non-final class:

| Need | Bean id to override (`CTX` line) | Class used today |
| --- | --- | --- |
| Association fields in AFTS / Lucene | `aFTSQueryBuilder` (L272-278), `luceneQueryBuilder` (L325-329) | `AFTSQueryBuilder`, `LuceneQueryBuilder` |
| Facets / sort on associations (later) | `elasticsearchAggregationBuilder` (L296-301), `elasticsearchSortBuilder` (L250) | idem |
| Tenant filter | `aliveStateFilterBuilder` (L257) | `DefaultAliveStateFilterBuilder` |
| Extra DSL (nested, knn, aggs, search_after) | `searchRequestBuilderService` (L115-122) | `SearchRequestBuilderService` |
| Raw aggregations back to the caller | `elasticsearchResultSetBuilder` (L307-319) | `ElasticsearchResultSetBuilder` |
| Association / tenant mappings | new `DictionaryListener` bean + `indexConfigurationInitializer` (L57) | `ContentModelSynchronizer`, `IndexConfigurationInitializer` |

The context file lives in `becpg-core`:
`becpg-core/src/main/resources/alfresco/extension/subsystems/Search/elasticsearch/elasticsearch/becpg-search-context.xml`.
It is only read when the Elasticsearch subsystem starts, so Solr instances are unaffected.

`alfresco-patch` copies (section e) are the fallback only, for the one case a bean override cannot reach
(prefixed document `_id` in a shared index).

## a. AFTS on association fields

### a.1 Where a QName is resolved today

There are **two** resolution layers, both keyed on `DictionaryService.getProperty(QName)`:

1. **AFTS field resolution (data-model)** -
   `data-model/src/main/java/org/alfresco/repo/search/impl/parsers/AlfrescoFunctionEvaluationContext.java`
   `getLuceneFieldName` L321-411:
   - `@bcpg:suppliers` passes through untouched (L323-327: "Leave it to the query parser to expand").
   - `{http://www.bcpg.fr/model/becpg/1.0}suppliers` (L329-345) and `bcpg:suppliers` (L347-365) call
     `dictionaryService.getProperty`, find nothing, then `getDataType`, and **throw
     `FTSQueryException("Unknown property")`** (L343, L363).
   - This matters for beCPG: `AbstractBeCPGQueryBuilder.getCondContainsValue` (becpg-core,
     `fr/becpg/repo/search/impl/AbstractBeCPGQueryBuilder.java` L110-114) emits the full `{uri}local` form in
     FTS and `equalsQuery` (L253-255) prefixes it with `=`. So `andPropEquals(BeCPGModel.ASSOC_SUPPLIERS, ...)`
     fails before reaching the Elasticsearch code.
   - The context is created in `ES/query/language/afts/AFTSQueryBuilder.java` L95 with the `dictionaryService`
     injected into the `aFTSQueryBuilder` bean; `StoreRefStripper` builds another one with the adaptor's
     dictionary (`ES/query/StoreRefStripper.java`, constructor).

2. **Lucene-to-OpenSearch field mapping (repository)** - `ES/query/language/lucene/LuceneQueryParser.java`:
   - `getFieldQuery(String, String, boolean)` L231-343: special fields first, then the `default` branch
     L338-341: `getPropertyQuery(...)` → `datatypeDefinition(...)` → `luceneFieldQuery(fieldName, ...)` with the
     **raw** field name.
   - `propertyQuery` L938-951 is the single place that turns `@prefix:name` into the index field:
     L944 `matchPropertyDefinition(...)` (static, `data-model/.../search/impl/QueryParserUtils.java` L287-317:
     `dictionaryService.getProperty`, then a case-insensitive scan of `getAllProperties(null)`), L949
     `AlfrescoQualifiedNameTranslator.encode(name)` → `bcpg%3Asuppliers`.
   - For an association `matchPropertyDefinition` returns `null`, so the Optional is empty and the clause falls
     through to `luceneFieldQuery("@bcpg:suppliers", ...)`, which `QueryConverter.fromLuceneToElasticsearch`
     (`ES/query/language/lucene/QueryConverter.java` L68-96, L95) sends as a `query_string` on a field literally
     called `@bcpg:suppliers`: **no error, no hit**. Same for wildcard (L532+), prefix (L428+), range (L504+).
   - The same lookup is used by `isUntokenizedField` L387-396 (decides wildcard handling),
     `existsQuery` L879-892 / `isUnsetQuery` L855-877 (`ISNOTNULL`, `ISUNSET`), and by
     `AFTSQueryParserAdaptor.mapToEsFieldNameAndGetEsType` (`ES/query/language/afts/AFTSQueryParserAdaptor.java`
     L173-183) which decides whether `=` becomes an `_exact` sub-field query (L132-150, L199-202).
   - The parser and adaptor are created with `new` on every query (`AFTSQueryParserAdaptor` L104,
     `AFTSQueryBuilderContext` L68-72, `LuceneQueryBuilder` L61), so they cannot be replaced as beans.

### a.2 Design: an association-aware `DictionaryService` given to the query builders only

Instead of patching the two parsers, give the query-building beans a `DictionaryService` whose
`getProperty(QName)` answers for **peer associations** with a synthetic `PropertyDefinition` of type
`d:noderef`, multi-valued, `indexed=true`, tokenisation `FALSE`. Every code path above then treats
`bcpg:suppliers` exactly like an existing `d:noderef` property (for instance `pjt:tlResourcesAssocIndex`,
`projectModel.xml` L677-684), which the subsystem already maps to a `keyword` field
(`ES/contentmodelsync/field/mapper/predefined/SimpleFieldMapper.java` L44-51, `NODE_REF -> KEYWORD`).

New beCPG classes (package `fr.becpg.repo.search.elasticsearch`, in `becpg-core`):

- `AssociationPropertyDefinition implements PropertyDefinition` (22 methods): name = association QName,
  data type = `dictionaryService.getDataType(DataTypeDefinition.NODE_REF)`, `isMultiValued()` = `true`
  (or `assoc.isTargetMany()`), `isIndexed()` = `true`, `getIndexTokenisationMode()` = `FALSE`,
  `getContainerClass()` = `assoc.getSourceClass()`, titles delegated to the `AssociationDefinition`,
  constraints empty, `getModel()` delegated.
- `AssociationAwareDictionaryServiceFactory`: builds a JDK `java.lang.reflect.Proxy` over `DictionaryService`
  (34 methods) that intercepts **only** `getProperty(QName)`:
  property found → returned as is; else `getAssociation(qname)` is a non-child association and its QName is
  not excluded → cached `AssociationPropertyDefinition`; else `null`. Everything else is delegated, in
  particular `getAllProperties(...)` is **not** extended, so the `ALL` / `TEXT` expansions
  (`LuceneQueryParser.allFieldQuery` L916-931, L919) do not suddenly search 300 association fields.
  Cache: `ConcurrentHashMap<QName, PropertyDefinition>`, cleared from `afterDictionaryInit`.
- Bean wiring in `becpg-search-context.xml`: redefine `aFTSQueryBuilder` and `luceneQueryBuilder` with the
  same constructor args as `CTX` L272-278 / L325-329 except `dictionaryService` →
  `becpg.associationAwareDictionaryService`. Later: same for `elasticsearchAggregationBuilder` (facets on
  associations) and `elasticsearchSortBuilder` (it also calls `matchPropertyDefinition`, L29/L88), and for
  `cmisQueryBuilder` if CMIS ever needs it.

Resulting translations (index field `bcpg%3Asuppliers`, keyword, values are full node references):

| Query | Path | OpenSearch clause |
| --- | --- | --- |
| `@bcpg:suppliers:"workspace://SpacesStore/<uuid>"` | adaptor phrase path L189-207, untokenised so no `_exact` | `query_string` `bcpg%3Asuppliers:workspace\:\/\/SpacesStore\/<uuid>` (escaped by `LuceneQueryParser` L339, unescaped by OpenSearch) |
| `=bcpg:suppliers:"..."`, `={uri}suppliers:"..."` | `getLuceneFieldName` now resolves → `@...`; `isText` false (keyword) so plain field query L148 | same term |
| `@bcpg:suppliers:*` | `isUntokenizedField` true → `propertyWildcardQuery` L354-356 | `wildcard` |
| `ISNOTNULL:"bcpg:suppliers"`, `ISUNSET:...` | `existsQuery` L879-892 / `isUnsetQuery` L855-877 | term on `PROPERTIES` |

Contract with the indexer (to align with the indexer track):

- the field name is `AlfrescoQualifiedNameTranslator.encode("bcpg:suppliers")` = `bcpg%3Asuppliers`;
- values are full node references `workspace://SpacesStore/<uuid>`, same format as `d:noderef` properties
  (`StoreRefStripper` only strips the store for `cm:categories`, so we must not strip it);
- the association QName (prefix form, e.g. `bcpg:suppliers`) is added to the `PROPERTIES` keyword list when the
  association has at least one target, otherwise `ISNOTNULL` / `ISUNSET` are wrong;
- child associations are **not** indexed (22 in beCPG models, mostly containment); only peer associations
  (about 300 distinct names in beCPG models plus the Alfresco ones). At two fields per association (keyword +
  `_untokenized` alias, `ElasticsearchFieldMapping.withAlias` L100-106) that is roughly +700 fields on top of
  today's 2577, under the 7500 limit.

Why not the alternatives:

- Patching `LuceneQueryParser.propertyQuery` alone fixes `@bcpg:suppliers` but not `={uri}suppliers`, which
  is what `BeCPGQueryBuilder` generates; it would also need a copy of `AlfrescoFunctionEvaluationContext`
  (675 lines) and `AFTSQueryParserAdaptor` (425 lines) for the `=` handling: three large copies against one
  proxy.
- Generalising beCPG's existing "`<assoc>AssocIndex` property" trick (`EntityDictionaryServiceImpl.getAssocIndexQName`
  L441-445, `AdvSearchServiceImpl.replaceIndexedAssocs` L253-281) means a model change and a DB write per
  association; only `pjt:tlResourcesAssocIndex` exists today. The indexer can produce the same thing for free.

Payoff on the beCPG side: `AdvSearchServiceImpl.replaceIndexedAssocs` (L253-281) can rewrite every
`assoc_<prefix>_<name>_added` criterion into an index query when the ES subsystem is active, instead of the
DB walk in `ProductAdvSearchPlugin.buildAssociationsQueryFilter` / `getAssociationCandidateIds` (becpg-plm,
L155-187, L196-216, `associationService.getEntitySourceAssocs` L213) and the ID lists capped by
`MAX_QUERY_FILTER_IDS = 1000` (`AdvSearchServiceImpl` L73). This removes the "Slow advSearch query ...
Consider indexing assocs" case (`AdvSearchServiceImpl` L176).

Performance note: `AFTSQueryParserAdaptor.isText/isKeyword/isDate` call `EsTypeResolver.resolve`
(`ES/query/language/EsTypeResolver.java`), which issues a `GET _mapping/field` **per field clause, uncached**.
A `CachingEsTypeResolver` subclass (bean `esTypeResolver`, `CTX` L268-270) with a short TTL cache is worth adding
in the same step.

## b. TENANT

### b.1 How tenants flow today

- `SearchParameters.setExcludeTenantFilter` (data-model `SearchParameters.java` L1048-1059) is the only tenant
  knob; beCPG sets it to `false` (`BeCPGQueryBuilder.buildSearchParameters` L1468, also L1676 in `count()`).
- Solr honours it: `SolrQueryHTTPClient` L633-636 adds `fq={!afts}TENANT_FILTER_FROM_JSON` and the JSON body
  carries `tenantService.getCurrentUserDomain()` (L307, L392-399).
- The Elasticsearch subsystem ignores it completely: no `tenant` code anywhere under `ES`; `TENANT:` in a query
  is dropped with a warning (`LuceneQueryParser` L335-337 → `unsupportedField` L1207-1211, also L474, L573,
  L649); the index is chosen from the store protocol only (`ES/store/SearchStoreResolver.java` L71-80); results
  are rebuilt on `workspace://SpacesStore` + `hit.id()` (`ES/resultset/ElasticsearchResultSetBuilder.java`
  L145-159).
- beCPG runs Alfresco multi-tenancy on some instances (`alfresco-patch` copies `MultiTAdminServiceImpl`,
  `TenantRepositoryContainer`, `SOLRBecpgTenantFilter`), and the target puts ~20 instances in one cell.

### b.2 Design

The filter belongs where the `ALIVE` filter already is: every query (main query and filter queries, all
languages, standard and scroll strategies) goes through
`ElasticsearchFilterBuilder.getFTSQueryWithFilters` (`ES/query/filter/ElasticsearchFilterBuilder.java` L63-73),
which adds `aliveStateFilterBuilder.getAliveStateFilter(searchParameters)` as a `filter` clause (L70), and the
permission filter is applied on top of it (`ES/query/ElasticsearchQueryExecutor.java` L87-91).

- New `fr.becpg.repo.search.elasticsearch.TenantAwareAliveStateFilterBuilder extends AliveStateFilterBuilder`
  (`ES/query/filter/AliveStateFilterBuilder.java`, abstract, public):
  `getAliveStateFilter(sp)` = `bool { filter: [ aliveTermQuery(true), term { tenant: <value> } ] }`,
  the term omitted only when `sp.getExcludeTenantFilter()` is `true`.
- `<value>` = `TenantValueResolver`: `${becpg.search.tenant}` (instance id, from `alfresco-global.properties`)
  plus, when `AuthenticationUtil.isMtEnabled()`, `"@" + tenantService.getCurrentUserDomain()` for a non default
  domain. The exact format is a contract with the indexer, which derives it from its instance configuration and
  from the store identifier (`@domain@SpacesStore`).
- Wiring: redefine bean `aliveStateFilterBuilder` (`CTX` L257) in `becpg-search-context.xml`.
- Mapping: the `tenant` keyword field must exist (index is `dynamic: false`). Either the indexer adds it when it
  creates the index, or the repo does it: subclass `IndexConfigurationInitializer` (bean `CTX` L57,
  `ES/contentmodelsync/IndexConfigurationInitializer.java`) to merge `{"tenant":{"type":"keyword"}}` into the
  basic fields pushed by `ContentModelSynchronizer.loadBasicIndexMappingsOnStartup` (L231-264).
- `TENANT:` in user queries stays unsupported (good: users cannot widen the filter).

### b.3 Open point that decides between shared index and index per instance

A filter is not enough for a shared index. Upstream uses the node UUID as document `_id` (results:
`ElasticsearchResultSetBuilder` L148/L152, `HighlightsHandler` L71; queries: `LuceneQueryParser.ID_FIELD`
L155, `nodeRefTermQuery` L760-764). beCPG instances cloned from the same dump (demo, test copies of production)
share UUIDs, so in one index their documents **overwrite each other**. Options:

1. **Index (or alias) per instance** - `elasticsearch.index.name` per instance; the indexer writes to one index
   per instance. No `_id` change, no copy; the tenant term then only protects the MT domains. 20 small indices per
   cell is cheap for OpenSearch. A filtered alias per instance on a shared index is a variant for reads, but does
   not solve the `_id` collision.
2. **Shared index with `_id` = `<tenant>/<uuid>`** - needs copies of `ElasticsearchResultSetBuilder`
   (170 lines), `HighlightsHandler` (124) and `LuceneQueryParser` (1290, for `ID`, `sys:node-uuid`, `PARENT`,
   `ANCESTOR`, `PRIMARYPARENT` values) in `alfresco-patch`.

Recommendation: option 1, keep the tenant term as defence in depth (MT domains, misrouted writes).

## c. `BeCPGSearchParameters`: nested clauses, knn, aggregations, search_after

### c.1 Where the final request is built

```
SearchService.query(sp)
 └ ElasticsearchSearchService.query(SearchParameters)            ES/ElasticsearchSearchService.java L118-132
    └ DbOrIndexSwitchingQueryLanguage.executeQuery               same instance passed (L166, L250, L271)
       └ ElasticsearchQueryExecutor.executeQuery                 ES/query/ElasticsearchQueryExecutor.java L80-108
          ├ languageQueryBuilder.getQuery(sp)                    L85
          ├ elasticsearchFilterBuilder.getFTSQueryWithFilters    L87-88  (filter queries + ALIVE [+ tenant])
          ├ permissionQueryFactory.getQueryWithPermissionFilter  L90-91  (READER / DENIED)
          └ SearchStrategySelector.executeSearch                 ES/query/SearchStrategySelector.java L51-59
             ├ StandardSearchStrategy.executeSearch              ES/query/StandardSearchStrategy.java L74-107 (build L81, search L94)
             └ ScrollSearchStrategy.executeSearch                ES/query/ScrollSearchStrategy.java L96
                └ SearchRequestBuilderService.buildSearchRequest ES/query/SearchRequestBuilderService.java
                     L90-105 (from/size) and L121-136 (scroll), baseBuilder L153-158,
                     applyCommon L160-214  →  builder.build()  L213   <== final OpenSearch SearchRequest
```

`SearchRequestBuilderService.applyCommon` is private, but both `buildSearchRequest` methods are public and the
result `SearchRequest` has `toBuilder()` (checked with `javap` on opensearch-java 2.21.0 and 3.11.0; to confirm
on the pinned 2.26.0). So no copy is needed.

### c.2 Design

`fr.becpg.repo.search.BeCPGSearchParameters extends SearchParameters` (becpg-core):

- `List<Query> mustClauses`, `List<Query> filterClauses`, `List<Query> mustNotClauses` (opensearch-java
  `Query`, for `nested`, `terms`, `bool`, `has_child` if we ever use a join field);
- `KnnClause knn` (field, `float[]` vector, `k`, optional boost), record;
- `Map<String, Aggregation> aggregations` (named, not translated by Alfresco);
- `List<String> searchAfter` (2.x API is `List<String>`, 3.x is `List<FieldValue>`) and a mandatory tie-break
  sort field when set;
- `BeCPGSearchResponseSink sink` (callback receiving raw `Map<String, Aggregate>` and the last hit `sort`
  values).
- `copy()` is overridden to keep the extras (`SearchParameters.copy()` L211 returns a plain
  `SearchParameters`; `ElasticsearchFilterBuilder` L81 uses it only for filter queries, which is fine).

`fr.becpg.repo.search.elasticsearch.BeCPGSearchRequestBuilderService extends SearchRequestBuilderService`
(bean `searchRequestBuilderService`, `CTX` L115-122, same constructor args):

- override both `buildSearchRequest`; call `super`, return as is unless `sp instanceof BeCPGSearchParameters`
  with extras; otherwise `wrapper.searchRequest().toBuilder()` and:
  - **query**: `bool { must: [original], must:[mustClauses], filter:[filterClauses], must_not:[...] }`. The
    original already contains filters, ALIVE, tenant and permissions, so wrapping keeps security.
  - **knn**: put the permission/tenant filtered query as the knn `filter` (`KnnQuery.Builder.filter`), not as a
    sibling clause, otherwise OpenSearch takes the top k first and filters afterwards (results lost to
    permissions). Requires a `knn_vector` field from the indexer and `index.knn: true`: out of scope until the
    RAG track defines it.
  - **aggregations**: `aggregations(name, agg)` with a `becpg_` name prefix so `AggregationHandler` ignores them.
  - **search_after**: `from(0)`, `searchAfter(...)`, append the tie-break sort. The `_id` field must not be the
    tie-breaker (fielddata on `_id` is deprecated); the indexer should index `DBID` (long) for that.
  - rebuild a `SearchRequestWrapper` with the same translators (`SearchRequestWrapper.builder()`, public).
- `SearchStrategySelector` switches to scroll when `skipCount + limit > max_result_window`; with
  `searchAfter` we force the standard strategy by keeping `skipCount = 0`.

`fr.becpg.repo.search.elasticsearch.BeCPGResultSetBuilder extends ElasticsearchResultSetBuilder` (bean
`elasticsearchResultSetBuilder`, `CTX` L307-319): override the public `build(sp, response, translators...)`
(L73-77) to pass `response.aggregations()` filtered on the `becpg_` prefix and the last hit's `sort()` to the
sink, then call `super`. `ElasticsearchResultSet.getNextSearchAfterToken()` (`ES/resultset/ElasticsearchResultSet.java`
L162) already exists for a future upstream search_after mode, but nothing builds it on the request side today.

beCPG usage: `BeCPGQueryBuilder.buildSearchParameters` (L1460-1505) creates `new BeCPGSearchParameters()`;
fluent methods `withFilterClause(Query)`, `withAggregation(String, Aggregation)`, `searchAfter(...)`. Under Solr
the extras are ignored (or the builder throws if one is set, to fail loudly).

About "nested": AdvSearch data list filters (`search.json` `dataListSearchFilters`, consumed by
`ProductAdvSearchPlugin.buildDataListQueryFilter` L229+) combine an association and a property **of the same
data list item** (e.g. `bcpg:ingListIng` + `bcpg:ingListQtyPerc`). On OpenSearch that is a real `nested` query
only if the indexer embeds data list items as `nested` objects in the entity document. Until then, the clauses
run against data list item documents and the entity is reached through `PARENT` / `ANCESTOR`. To be decided
with the indexer track.

## d. Mapping creation and association mappings

### d.1 How the repo syncs the mapping today

- `ElasticsearchInitialiser` (`ES/contentmodelsync/ElasticsearchInitialiser.java`, 748 lines) is a
  `DictionaryListener` (registered in the constructor, L118-123). `afterDictionaryInit` (L331-384) takes a
  cluster lock, then `mapModels` (L391-456) walks `dictionaryDAO.getModels(true)` and **only properties**
  (`getUnmappedProperties(CompiledModel)`, L409), batching 500 per request (`mapInBatches` L489).
- `ContentModelSynchronizer.initializeElasticsearchIndexMappings(Collection<PropertyDefinition>)` (L273-297)
  → `FieldMappingBuilder.buildFieldsMappings` (`FieldMappingBuilder.java` L76-95, keeps `isIndexed()` L82) →
  `PUT /<index>/_mapping`. Field mappers: `CustomFieldMapper` beans first, then predefined ones (L107).
- Basic fields (`READER`, `PROPERTIES`, `TYPE`, ...) come from `alfresco/search/elasticsearch/config/basicFields.json`
  through `IndexConfigurationInitializer` and `loadBasicIndexMappingsOnStartup` (L231-264).

### d.2 Repo-side association mapping (alternative to the indexer doing it)

`fr.becpg.repo.search.elasticsearch.AssociationMappingSynchronizer implements DictionaryListener`, declared in
`becpg-search-context.xml` (needs `search.elasticsearchContentModelSync`, `CTX` L49-55, and
`elasticsearchIndexService`, both only visible inside the subsystem):

- registers itself on `dictionaryDAO`; in `afterDictionaryInit` takes its own `JobLockService` lock, collects
  `dictionaryService.getAllAssociations()` minus child associations minus a configurable exclusion list, wraps
  each in `AssociationPropertyDefinition` (section a) and calls
  `contentModelSynchronizer.initializeElasticsearchIndexMappings(batch)` per 500. The existing
  `SimpleFieldMapper` produces exactly what a `d:noderef` property gets (keyword + `meta` + `_untokenized` alias),
  so query and mapping use the same code;
- keeps a mapped-QName cache like `ElasticsearchInitialiser.mappedPropertyCache` (L104).

Recommendation: **the repository owns the mapping** (it owns the dictionary, the subsystem already PUTs the
property mappings, and the query side relies on identical field definitions). The indexer only writes values. If
the indexer also PUTs mappings, both must produce byte-identical definitions or OpenSearch answers 400 on the
second writer. Caveat: with `dynamic: false`, documents indexed before a field is mapped are not searchable on it
until reindexed (`_update_by_query` on the affected type), so on first deployment the mapping must be pushed
before the indexer backfills, or the indexer must reindex after a model change.

## e. `alfresco-patch` class copies

With the bean-override design above: **none** for steps a, b (filter), c and d.

Mechanics if a copy is ever needed: `alfresco-patch/alfresco-repository-patch/pom.xml` shades
`org.alfresco:alfresco-repository` and `org.alfresco:alfresco-data-model` (L45-50); a copied class is added under
`src/main/java` and its `.class` excluded from the upstream jar in the matching `<filter>` (repository excludes
from L54, data-model excludes L95-99, e.g. `org/alfresco/repo/dictionary/DictionaryDAOImpl**`).

Copies that the alternatives would require (upstream path at `26.3.0.128`, lines):

| Copy | Lines | Needed only if |
| --- | --- | --- |
| `repository/.../elasticsearch/query/language/lucene/LuceneQueryParser.java` | 1290 | association resolution patched in the parser instead of the dictionary proxy; or shared index with prefixed `_id` |
| `data-model/.../search/impl/parsers/AlfrescoFunctionEvaluationContext.java` | 675 | same, for `bcpg:x` / `{uri}x` / `=` forms |
| `repository/.../elasticsearch/query/language/afts/AFTSQueryParserAdaptor.java` | 425 | same, for the `=` / `_exact` decision |
| `repository/.../elasticsearch/query/SearchRequestBuilderService.java` | 227 | `toBuilder()` turns out to be missing in opensearch-java 2.26.0 |
| `repository/.../elasticsearch/resultset/ElasticsearchResultSetBuilder.java` | 170 | shared index with `_id` = `<tenant>/<uuid>` |
| `repository/.../elasticsearch/resultset/HighlightsHandler.java` | 124 | same |
| `repository/.../elasticsearch/query/filter/ElasticsearchFilterBuilder.java` | 96 | never (the `aliveStateFilterBuilder` hook is enough) |
| `repository/.../elasticsearch/contentmodelsync/ElasticsearchInitialiser.java` | 748 | never (separate listener instead) |

## f. First incremental step (a few days)

Goal: `@bcpg:suppliers:"workspace://SpacesStore/<uuid>"` and `andPropEquals(BeCPGModel.ASSOC_SUPPLIERS, nodeRef)`
work on the POC OpenSearch, with no `alfresco-patch` copy.

1. Indexer side (other track): write `bcpg%3Asuppliers` values as full node references and add the association
   QName to `PROPERTIES`. For this step, a manual `_update_by_query` on a few POC documents is enough to test the
   repo side independently.
2. becpg-core: `AssociationPropertyDefinition`, `AssociationAwareDictionaryServiceFactory`,
   `AssociationMappingSynchronizer`, `becpg-search-context.xml` overriding `aFTSQueryBuilder` and
   `luceneQueryBuilder`. Switch `becpg.search.elasticsearch.associations.enabled=true` (the context file reads it
   and falls back to the upstream `DictionaryService` when false).
3. Unit tests (JUnit + Mockito, no context): the proxy (property passes through, peer association becomes
   `d:noderef` / multi-valued / untokenised, child association and unknown QName give `null`,
   `getAllProperties` untouched); the synthetic definition; `LuceneQueryParser` directly instantiated with the
   proxied dictionary on `@bcpg:suppliers:"workspace://..."`, `bcpg:suppliers:*`, `ISNOTNULL` and asserting the
   field `bcpg%3Asuppliers`; `AlfrescoFunctionEvaluationContext.getLuceneFieldName("{uri}suppliers")` no longer
   throwing; the mapping synchronizer producing a keyword mapping for an association.
4. Integration test: extend an existing search IT in `becpg-integration-runner` (run against the POC stack with
   the Elasticsearch subsystem) with a product linked to a supplier and a `BeCPGQueryBuilder` query on
   `ASSOC_SUPPLIERS`.
5. Baseline first: run the same query on an existing `d:noderef` property (`pjt:tlResourcesAssocIndex`) to
   confirm the value format and escaping end to end before testing associations.

Step 2 (next): `TenantAwareAliveStateFilterBuilder` + tenant mapping, after the shared-index / per-instance
decision (b.3). Step 3: `BeCPGSearchParameters` + `BeCPGSearchRequestBuilderService` + `BeCPGResultSetBuilder`,
then AdvSearch rewriting `assoc_*` criteria to index queries.

## Open questions

1. Shared index or one index per instance (b.3): decides whether `_id` copies are needed.
2. Exact `tenant` value format (instance id, MT domain) shared with the indexer.
3. Mapping ownership: repo (recommended) or indexer; never both with different definitions.
4. Child associations and `sys:` / `cm:` associations: index or exclude list.
5. Data list filters: nested objects in the entity document, or query data list items and join on `PARENT`.
6. Confirm `SearchRequest.toBuilder()` in opensearch-java 2.26.0 and that the subsystem extension context path
   `alfresco/extension/subsystems/Search/elasticsearch/elasticsearch/` is picked up (not yet tested on a running
   repository).
