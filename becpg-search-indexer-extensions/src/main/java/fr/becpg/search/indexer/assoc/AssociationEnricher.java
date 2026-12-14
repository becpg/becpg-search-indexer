/*-
 * #%L
 * beCPG Search Indexer :: Extensions
 * %%
 * Copyright (C) 2026 Alfresco Software Limited
 * %%
 * This file is part of the Alfresco software.
 * If the software was purchased under a paid Alfresco license, the terms of
 * the paid license agreement will prevail.  Otherwise, the software is
 * provided under the following open source license terms:
 * 
 * Alfresco is free software: you can redistribute it and/or modify
 * it under the terms of the GNU Lesser General Public License as published by
 * the Free Software Foundation, either version 3 of the License, or
 * (at your option) any later version.
 * 
 * Alfresco is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the
 * GNU Lesser General Public License for more details.
 * 
 * You should have received a copy of the GNU Lesser General Public License
 * along with Alfresco. If not, see <http://www.gnu.org/licenses/>.
 * #L%
 */
package fr.becpg.search.indexer.assoc;

import static org.alfresco.elasticsearch.shared.ElasticsearchConstants.TYPE_DELETED;

import java.io.Serializable;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import org.alfresco.indexing.shared.utils.DeletionTypeChecker;
import org.alfresco.indexing.shared.utils.RepoEventCloneUtils;
import org.alfresco.reindexing.model.ReindexingEvent;
import org.alfresco.repo.event.v1.model.EventData;
import org.alfresco.repo.event.v1.model.EventType;
import org.alfresco.repo.event.v1.model.NodeResource;
import org.alfresco.repo.event.v1.model.RepoEvent;

/**
 * Adds the peer associations of a whole chunk of nodes to their events, with one SQL query per chunk.
 * <p>
 * The values are added as node properties ({@code prefix:localName} to the list of target references), so the upstream field extractor encodes and writes them exactly like a multi-valued {@code d:noderef} property, lists them in {@code PROPERTIES}, and both the metadata and the merged writers carry them. Only live nodes are enriched: tombstones and trashcan (archive) events are left as they are. The upstream writer still upserts the metadata of an archived node, rewriting {@code PROPERTIES} without the association names, so the association fields of an archived document are removed in the same chunk: otherwise they would stay searchable with no trace left in {@code PROPERTIES} to find them again after a restore.
 */
public class AssociationEnricher {

    private static final Set<String> ENRICHED_EVENT_TYPES = Set.of(EventType.NODE_CREATED.getType(),
            EventType.NODE_UPDATED.getType());

    private final NodeAssociationReader reader;
    private final AssociationValueAssembler assembler;
    private final AssociationMappingRegistrar registrar;
    private final StaleAssociationCleaner cleaner;
    private final boolean clearStaleFields;

    /**
     * @param reader the association reader
     * @param assembler the field and value builder
     * @param registrar the mapping registrar
     * @param cleaner the stale field finder
     * @param clearStaleFields whether association fields a node no longer has are looked for
     */
    public AssociationEnricher(NodeAssociationReader reader, AssociationValueAssembler assembler,
            AssociationMappingRegistrar registrar, StaleAssociationCleaner cleaner, boolean clearStaleFields) {
        this.reader = reader;
        this.assembler = assembler;
        this.registrar = registrar;
        this.cleaner = cleaner;
        this.clearStaleFields = clearStaleFields;
    }

    /**
     * Enriches the events of a chunk.
     *
     * @param events the events about to be written
     * @return the enriched events, in the same order, and the stale fields to remove
     */
    public EnrichedChunk enrich(List<? extends ReindexingEvent> events) {
        Map<String, Set<String>> currentNamesByDocument = archivedDocuments(events);
        Set<Long> nodeIds = eligibleNodeIds(events);
        List<ReindexingEvent> enriched = nodeIds.isEmpty() ? new ArrayList<>(events)
                : enrichEvents(events, nodeIds, currentNamesByDocument);
        Map<String, Set<String>> staleFields = clearStaleFields && !currentNamesByDocument.isEmpty()
                ? cleaner.findStaleFields(currentNamesByDocument) : Map.of();
        return new EnrichedChunk(enriched, staleFields);
    }

    /**
     * @param event an event of the chunk
     * @return whether the event moves a node to the trashcan, so its document keeps its metadata but loses its associations
     */
    static boolean isArchive(ReindexingEvent event) {
        RepoEvent<EventData<NodeResource>> repoEvent = event.getRepoEvent();
        return DeletionTypeChecker.isArchiveDelete(repoEvent) && repoEvent.getData().getResource().getId() != null;
    }

    /**
     * @param event an event of the chunk
     * @return whether the event is a live node whose document receives association fields
     */
    static boolean isEligible(ReindexingEvent event) {
        RepoEvent<EventData<NodeResource>> repoEvent = event.getRepoEvent();
        if (event.getNodeDbId() == null || repoEvent == null || repoEvent.getData() == null) {
            return false;
        }
        NodeResource resource = repoEvent.getData().getResource();
        return resource != null && resource.getId() != null && resource.getProperties() != null
                && !TYPE_DELETED.equals(resource.getNodeType()) && ENRICHED_EVENT_TYPES.contains(repoEvent.getType());
    }

    /**
     * Keeps the association fields that are mapped in the index.
     *
     * @param values the association values of one node, possibly {@code null}
     * @param accepted the association names mapped in the index
     * @return the properties to add, in association type order
     */
    static Map<String, Serializable> acceptedFields(Map<String, List<String>> values, Set<String> accepted) {
        Map<String, Serializable> fields = new LinkedHashMap<>();
        if (values != null) {
            for (Map.Entry<String, List<String>> entry : values.entrySet()) {
                if (accepted.contains(entry.getKey())) {
                    fields.put(entry.getKey(), new ArrayList<>(entry.getValue()));
                }
            }
        }
        return fields;
    }

    private List<ReindexingEvent> enrichEvents(List<? extends ReindexingEvent> events, Set<Long> nodeIds,
            Map<String, Set<String>> currentNamesByDocument) {
        Map<Long, Map<String, List<String>>> valuesByNode = assembler.assemble(reader.read(nodeIds));
        Set<String> accepted = registrar.ensureFields(fieldNamesOf(valuesByNode.values()));
        List<ReindexingEvent> enriched = new ArrayList<>(events.size());
        for (ReindexingEvent event : events) {
            enriched.add(isEligible(event) ? enrichEvent(event, valuesByNode, accepted, currentNamesByDocument) : event);
        }
        return enriched;
    }

    private static Map<String, Set<String>> archivedDocuments(List<? extends ReindexingEvent> events) {
        Map<String, Set<String>> archived = new HashMap<>();
        for (ReindexingEvent event : events) {
            if (isArchive(event)) {
                archived.put(event.getRepoEvent().getData().getResource().getId(), Set.of());
            }
        }
        return archived;
    }

    private ReindexingEvent enrichEvent(ReindexingEvent event, Map<Long, Map<String, List<String>>> valuesByNode,
            Set<String> accepted, Map<String, Set<String>> currentNamesByDocument) {
        Map<String, Serializable> fields = acceptedFields(valuesByNode.get(event.getNodeDbId()), accepted);
        currentNamesByDocument.put(event.getRepoEvent().getData().getResource().getId(), new HashSet<>(fields.keySet()));
        if (fields.isEmpty()) {
            return event;
        }
        return event.withRepoEvent(RepoEventCloneUtils.withAdditionalProps(event.getRepoEvent(), fields));
    }

    private static Set<Long> eligibleNodeIds(List<? extends ReindexingEvent> events) {
        Set<Long> nodeIds = new LinkedHashSet<>();
        for (ReindexingEvent event : events) {
            if (isEligible(event)) {
                nodeIds.add(event.getNodeDbId());
            }
        }
        return nodeIds;
    }

    private static Set<String> fieldNamesOf(Collection<Map<String, List<String>>> valuesByNode) {
        Set<String> names = new HashSet<>();
        for (Map<String, List<String>> values : valuesByNode) {
            names.addAll(values.keySet());
        }
        return names;
    }
}
