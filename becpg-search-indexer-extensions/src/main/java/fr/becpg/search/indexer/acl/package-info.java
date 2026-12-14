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
/**
 * ACL change tracking: reindexes the nodes whose effective permissions changed without their own
 * transaction changing.
 *
 * <h2>Why upstream misses these changes</h2>
 * The continuous indexer selects nodes by {@code alf_transaction.commit_time_ms} only. The connector
 * computes {@code READER} / {@code DENIED} from {@code alf_node.acl_id} joined to
 * {@code alf_acl_member} / {@code alf_access_control_entry} ({@code SqlMetadataRepository#getAccessControlEntryQuery}),
 * so a node's permission fields are the members of the ACL it points at, inherited members included
 * ({@code alf_acl_member.pos > 0}). When those members change in place, no node row changes.
 *
 * <h2>What the repository writes when a permission is set on a folder F (non-versioned ACLs, the
 * default for workspace nodes; see {@code AclDAOImpl#getWritable} and {@code ADMAccessControlListDAO})</h2>
 * <ul>
 * <li>Every ACL row created or modified in a repository transaction gets
 * {@code alf_access_control_list.acl_change_set} set to the transaction's change set, and the change
 * set receives {@code alf_acl_change_set.commit_time_ms} in a before-commit listener
 * ({@code AclDAOImpl.UpdateChangeSetListener}).</li>
 * <li>F already has a DEFINING ACL {@code D_F}: the entry is added to {@code D_F} in place; the change
 * is propagated to {@code D_F}'s SHARED ACL {@code S_F} ({@code inherited_acl}) and recursively to
 * every inheriting DEFINING ACL below F and its SHARED ACL ({@code inherits = 1}). Each of them is
 * stamped with the change set. The descendants pointing at {@code S_F} or at a descendant DEFINING or
 * SHARED ACL keep the same {@code alf_node.acl_id}: their node row and transaction do not change, which
 * is exactly what upstream misses.</li>
 * <li>F only had its parent's SHARED ACL: a new DEFINING ACL {@code D_F} and a new SHARED ACL
 * {@code S_F} are created (stamped), F and its inheriting descendants are repointed to them
 * ({@code setNodeAclId} / {@code setPrimaryChildrenSharedAclId}), and the DEFINING ACLs met below F are
 * merged with {@code S_F} (stamped). On large trees, {@code FixedAclUpdater} finishes the propagation
 * asynchronously in later transactions, each with its own change set.</li>
 * <li>Descendants that break inheritance ({@code inherits = 0}) are neither modified nor stamped, which
 * is the expected result.</li>
 * </ul>
 * Hence: the nodes whose permissions changed are exactly the nodes whose {@code acl_id} is an ACL whose
 * {@code acl_change_set} committed in the window. A later change to the same ACL moves its
 * {@code acl_change_set} to the later change set, which is in the same or a later window.
 *
 * <h2>How the tracker works</h2>
 * {@link fr.becpg.search.indexer.acl.AclChangeTrackingService} polls windows of
 * {@code alf_acl_change_set.commit_time_ms} with its own watermark, stored next to the upstream one in
 * the state index. For each window, the {@code becpgAclReindex} job walks change sets, then their ACLs,
 * then the nodes pointing at each ACL, all with keyset paging on indexed columns, and sends the node ids
 * through the upstream {@code processors} chain and metadata writer, so {@code READER} / {@code DENIED}
 * are recomputed exactly as a normal reindex does. Change sets already processed in the overlap zone
 * are remembered in the watermark and skipped, so a fan-out to millions of nodes runs once.
 */
package fr.becpg.search.indexer.acl;
