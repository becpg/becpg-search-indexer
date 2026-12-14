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
package fr.becpg.search.indexer.admin;

import java.time.Instant;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Writes one audit line per operator action: who ran what, when, and with which outcome.
 * <p>
 * Lines go to the dedicated logger {@value #AUDIT_LOGGER} so they can be routed or retained separately.
 */
public class AdminAuditLog {

    /** Name of the audit logger. */
    public static final String AUDIT_LOGGER = "fr.becpg.search.indexer.admin.AUDIT";

    private static final Logger AUDIT = LoggerFactory.getLogger(AUDIT_LOGGER);

    /**
     * Records an action and its outcome.
     *
     * @param principal the caller
     * @param request the requested action
     * @param outcome the result returned to the caller
     */
    public void record(AdminPrincipal principal, ActionRequest request, ActionOutcome outcome) {
        AUDIT.info("action user={} role={} action={} fromTime={} status={} at={} message={}",
                principal.name(), principal.role(), request.action(), request.fromTime(), outcome.httpStatus(),
                Instant.now(), outcome.message());
    }
}
