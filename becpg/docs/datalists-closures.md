# Data lists (L3) and closures (L4) on the entity documents

Packages `fr.becpg.search.indexer.datalist` (nested data lists, orchestration, wiring) and
`fr.becpg.search.indexer.closure` (closure SQL, cascade, entity document writes). Both are off by default.

## Index contract

On the document of an entity (a node owning a `bcpg:entityLists` folder):

| Field | Mapping | Content |
|---|---|---|
| `dl_<localName>` (`dl_ingList`, `dl_nutList`, `dl_compoList`, `dl_surveyList`, `dl_packagingComponentList`, `dl_regulatoryScoreList`, `dl_labelingList`...) | `nested` | one element per line |
| inside an element: `LINE_ID` | `keyword` | node reference of the line, `workspace://SpacesStore/<uuid>`, first key of every element |
| inside an element: `bcpg%3AingListIng`... (encoded like the upstream top-level properties) | association, `d:noderef`, `d:category`: `keyword`; `d:text`, `d:mltext`: `keyword` (`ignore_above` 8191) + `.text` (standard analyzer); `d:qname`, `d:locale`: `keyword`; `d:int`, `d:long`: `long`; `d:float`, `d:double`: `double`; `d:boolean`: `boolean`; `d:date`, `d:datetime`: `date` | one value: scalar, several (multi-valued, multilingual, several targets): array |
| `becpg_wused_compo`, `becpg_wused_packaging`, `becpg_wused_resource` | `keyword` | every node below the entity through `bcpg:compoListProduct`, `bcpg:packagingListProduct`, `mpm:plResource`, all levels, each association followed by itself (as `WUsedListService`) |
| `becpg_collections` | `keyword` | collections whose `bcpg:productList` names the entity (`bcpg:productListProduct`) |
| `becpg_specs_not_respected` | `keyword` | specifications whose `bcpg:productSpecCompatibilityList` names the entity (`bcpg:psclSourceItem`) |
| `becpg_specs_respected` | `keyword` | specifications assigned to the entity (`bcpg:productSpecifications`) minus the not respected ones |

Node references are full: `workspace://SpacesStore/<uuid>`. Every field is written for every entity, empty
when there is nothing, so a partial update clears the old values. `LINE_ID` lets the indexer, and the query side, go
from a line to its entity document: `nested` on `dl_<list>` with `terms` on `dl_<list>.LINE_ID` (an `inner_hits` on
the same query returns the matching lines). The old Share search semantics of "respected
specification" (every product not listed) is `must_not becpg_specs_not_respected` on the query side.

The list types and their line fields come from the content models of the repository, read at start through the
search API the namespace prefixes already use (`/api/solr/modelsdiff`, `/api/solr/model`, header
`X-Alfresco-Search-Secret` = `alfresco.content.transform.sharedSecret`): every type under a root of
`becpg.datalist.roots` (the `typesToExcludeFromSearch` roots of the repository: `bcpg:productListItem`,
`pjt:projectListItem`, `ecm:changeOrderListItem`, `qa:qualityListItem`, `survey:surveyList`,
`bcpg:regulatoryScoreList`), minus `becpg.datalist.excluded-types` and their subtypes, plus
`becpg.datalist.included-types`. A root with list subtypes is their abstract parent and is not nested. The fields of a
type are its properties and peer associations, those of its parents up to `cm:content` and of their mandatory
aspects. So a client model deployed on one instance (its own data lists, or `bcpg:toxList` on a cosmetic instance) is
nested without editing a file. On the dev copy: 43 list types and 543 fields, against the 16 of the former file.

Excluded by default, because they are volatile or technical: `bcpg:reqCtrlList` (rewritten by every formulation, 335 000
lines on the dev copy), `bp:pubChannelList`, `bcpg:productSpecCompatibilityList`, `bcpg:labelingRuleList`,
`bcpg:dynamicCharactList`, `ecm:calculatedCharactList`, `ecm:wUsedList`, `bcpg:notificationRuleList`, `pjt:budgetList`,
`pjt:invoiceList`, `pjt:logTimeList`. Override the list per instance (`BECPG_DATALIST_EXCLUDEDTYPES`).

The repository may start after the indexer: the read is tried again for `becpg.datalist.repository-wait` (3 min). When it
fails, or with `becpg.datalist.from-repository=false`, the indexer falls back to `becpg.datalist.fields-file`, generated
by `becpg/poc/generate-datalist-fields.py --source <beCPG tree>` (`--source` for client models, `--list-type` to change
the list). The types are read once per start: restart the indexer after a model change, then reindex the entities that
have lines of a newly nested type (`reindex-from` admin action from their creation).

Before mapping, the indexer raises `index.mapping.nested_fields.limit` (50 by default, a dynamic setting) to the number of
nested fields plus 20 when it is lower. The fields count against `index.mapping.total_fields.limit` (7500 on the
content index the repository creates; about 3 600 used on the dev copy before the new lists).

## How it runs

- A `processors` decoration (after initialisation, so in front of the beCPG node filters) records the ids of the
  lines of the configured types and of the closure line types (`compoList`, `packagingList`, `processList`,
  `productList`, `productSpecCompatibilityList`). The lines themselves are never indexed (excluded types).
- A `writer` decoration lets the upstream writers index the chunk, then:
  1. resolves the qname ids (one query), finds the entities among the written nodes and the owners of the recorded
     lines (`line -> list -> entityLists folder -> entity`, one query per partition);
  2. reads the lines (3 queries per partition: lines, property values, association targets) and the closures
     (one `WITH RECURSIVE ... UNION DISTINCT` query for the where-used fields, one for collections and specifications);
  3. reads the previous where-used fields (one `mget`), writes the fields as `doc` partial updates (bulk, no script,
     the rest of the document is neither read nor sent);
  4. cascade: ancestors at every level of the entities whose where-used closure changed (recursive query upward) get
     their where-used fields recomputed; the products listed by, assigned to, or still indexed as referencing a written
     collection or specification (`terms` search on the reference fields) get their collection and specification fields
     recomputed. A document never enriched before does not count as changed, so a full reindex does not cascade.
     Every lookup runs, even once the budget of the cycle is spent, and returns at most
     `becpg.closure.backlog-lookup-limit` entities (plus the entities of the chunk; the index lookups page with a scroll
     beyond `max_result_window`). The first `becpg.closure.cascade-limit` entities of the cycle (step run) are written at
     once; the others are queued in the closure backlog (below), never dropped. The backlog is written before the
     granted entities, and a backlog that cannot be reached fails the chunk, which is retried.
- Deletions and the trashcan, without relying on the repository audit policy:
  - the `processors` decoration also records, by uuid, every node read as deleted (`sys:deleted`, purge or archive:
    the workspace row of an archived node becomes `sys:deleted` with the same uuid) or living in the archive store
    (`archive://SpacesStore`), whatever its type: a removed line has no parent left in the database, a purged node no
    type;
  - the writer finds the entity documents nesting one of these nodes with one search per chunk, `size` = number of
    removed nodes (at most 10 000), `_source` off:
    `bool.should` (`minimum_should_match` 1) of one `nested` per list type
    `{"nested":{"path":"dl_<list>","query":{"terms":{"dl_<list>.LINE_ID":["workspace://SpacesStore/<uuid>",...]}}}}`;
    the live nodes of the found documents (`alf_node` by uuid, configured store) join the entities of the chunk and are
    re-enriched in the same cycle;
  - an archive event of the chunk (`NODE_DELETED` with `isPermanentlyDeleted=false`, the upstream writes `ALIVE=false`
    and keeps the document) whose node owns a `bcpg:entityLists` folder in the archive store is an archived entity:
    its document gets a `doc` partial update with every `dl_*` and closure field emptied and, when
    `becpg.embedding.enabled`, `emb`, `emb_model` and `emb_hash` set to `null`; a purged entity needs nothing, the
    upstream tombstone replaces the whole document;
  - removal cascade (within the cascade limit, the rest through the closure backlog): the documents whose closure
    fields hold the node reference of a removed node (`terms` on the six `becpg_*` fields) get all their closures read
    again from the database, which lost the associations of the removed node;
  - a restored entity is moved back to the workspace store with its uuid: the upstream reindexes it as live
    (`NODE_CREATED`), so it is enriched again with its restored lines, and its vector is recomputed (`emb_hash` cleared).
- Closure backlog: the entities the cascade could not update within its budget are documents of a small index shared
  by the instances of the cluster (`becpg.closure.backlog-index`, `becpg-closure-backlog` by default, created on the
  first entry with a strict mapping: `index`, `scope`, `entityId`, `uuid` keywords and longs, `queuedAt`). The document
  id is `<target index>|<scope>|<entity id>` (scope `WHERE_USED`, `REFERENCES` or `ALL`): an entity queued again for the
  same index and scope overwrites its entry and is stored once; queued for two scopes it has two entries, each
  recomputing its own fields. A drainer thread (`ClosureBacklogDrainer`, only when `becpg.closure.enabled`) runs every
  `becpg.closure.backlog-drain-interval`, never concurrently with itself, even when nothing changes in the repository:
  it reads the oldest entries of the index of its instance (at most the cascade limit, within `max_result_window`), keeps
  the nodes still in the configured store, groups them by index and scope, reads their closures from the database,
  writes them as partial updates and removes the entries. The removal is conditional on the `seq_no` / `primary_term`
  read: an entity queued again while it was recomputed keeps its entry for the next run. A node gone from the database
  is removed from the backlog; a transient failure (search engine or database) keeps the entries for the next run. The
  drainer may write the same documents as the indexing step: both write closures read from the database.
  `closureBacklog` in `GET /becpg/api/v1/status` is the number of entries for the instance (`null` when the closures are
  disabled). The `/await` endpoint does not wait for it: a cascade over 100 000 products must not block the
  `waitForIndex` of a user, whose own entity is written by the indexing step.
- The beCPG mapping is put once per concrete index (name + UUID, checked every `identity-check-interval-ms`);
  a permanent refusal is logged at ERROR and switches the enrichment off for that index.
- A transient failure (search engine or database) fails the chunk and keeps the recorded lines; any other failure is
  logged and the indexing goes on.

## Settings

| Property | Default | |
|---|---|---|
| `becpg.datalist.enabled` | `false` | nested data lists |
| `becpg.datalist.from-repository` | `true` | list types from the repository models (needs `alfresco.repository.url`) |
| `becpg.datalist.roots` | see above | list root types |
| `becpg.datalist.excluded-types` | see above | never nested, with their subtypes |
| `becpg.datalist.included-types` | empty | nested even outside the roots |
| `becpg.datalist.repository-wait` / `repository-retry-interval` | 3 min / 15 s | wait for the repository at start |
| `becpg.datalist.fields-file` | empty | fallback generated fields file (`file:` / `classpath:` / path) |
| `becpg.datalist.store` | `workspace://SpacesStore` | entities and targets kept |
| `becpg.datalist.query-batch-size` | 200 | ids per SQL `IN` list |
| `becpg.datalist.update-batch-size` | 100 | documents per partial update bulk |
| `becpg.datalist.max-lines-per-entity` | 9000 | under `index.mapping.nested_objects.limit` (10000) |
| `becpg.datalist.identity-check-interval-ms` | 60000 | |
| `becpg.closure.enabled` | `false` | closure fields and cascade |
| `becpg.closure.cascade-limit` | 10000 | entities updated at once by cascade per cycle, the others queued in the backlog (WARN once per cycle); also the entries recomputed by one drainer run (10000 when 0) |
| `becpg.closure.backlog-lookup-limit` | 200000 | entities one cascade lookup returns, WARN when reached |
| `becpg.closure.backlog-index` | `becpg-closure-backlog` | backlog index, shared by the instances of a cluster |
| `becpg.closure.backlog-drain-interval` | 30s | delay between two drainer runs |

## Limits

- Documents written before `LINE_ID` have no line reference: a line deleted before their next write is only removed
  when the entity is written again (the repository `AuditEntityListItemPolicy` usually does it). Reindex to fill it.
- Archiving removes the peer associations pointing at the archived node (`DbNodeServiceImpl`, "archive other
  associations" left to do), and restoring does not bring them back: a restored entity is no longer in the closures nor
  in the `dl_*` association values of the entities that used it, as in the database. The nested association value
  naming a removed node in the lines of another entity stays until that entity is written again.
- A full reindex also reads the deleted and archived nodes: each chunk then costs one nested and one closure search,
  cheap on an empty index.
- Entities beyond the cascade limit keep a stale closure until the drainer reaches them: at most the cascade limit per
  drain interval (10 000 every 30 s by default, so 90 000 queued products take about 5 minutes). The count queued by
  a cycle is logged at the start of the next one; `closureBacklog` shows what is left.
- One cascade lookup returns at most `becpg.closure.backlog-lookup-limit` entities (plus the entities of the chunk): the
  entities beyond are neither updated nor queued and keep a stale closure until they are written again. Reaching the
  cap is logged at WARN; raise the limit or reindex.
- An entry whose recomputation keeps failing for another reason than a transient one (a document refused by the index)
  stays in the backlog and is retried every run, with a WARN each time.
- The `/await` endpoint does not wait for the backlog: right after a change, a search on the where-used, collection or
  specification fields of entities beyond the cascade limit can still return the previous closure.
