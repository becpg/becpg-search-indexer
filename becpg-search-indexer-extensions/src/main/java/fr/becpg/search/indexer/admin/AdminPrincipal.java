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

import java.util.Optional;

import jakarta.servlet.http.HttpServletRequest;

/**
 * Authenticated caller of the admin API, stored on the request by {@link AdminAccessFilter}.
 *
 * @param name the user name, or a fixed label for the shared secret and anonymous access
 * @param role the access level
 */
public record AdminPrincipal(String name, AdminRole role) {

    /** Request attribute holding the principal. */
    public static final String REQUEST_ATTRIBUTE = AdminPrincipal.class.getName();

    /** Name given to callers authenticated by the shared secret header. */
    public static final String SECRET_CALLER = "api-secret";

    /** Name given to callers when anonymous access is allowed. */
    public static final String ANONYMOUS_CALLER = "anonymous";

    private static final AdminPrincipal UNKNOWN = new AdminPrincipal("unknown", AdminRole.READ);

    /**
     * Returns the principal the filter stored on the request.
     *
     * @param request the current request
     * @return the principal, or a read-only "unknown" principal when the filter did not run
     */
    public static AdminPrincipal from(HttpServletRequest request) {
        return authenticated(request).orElse(UNKNOWN);
    }

    /**
     * Returns the principal the filter stored on the request, if the filter ran and accepted the caller.
     *
     * @param request the current request
     * @return the principal, or empty when no filter authenticated the request
     */
    public static Optional<AdminPrincipal> authenticated(HttpServletRequest request) {
        Object attribute = request.getAttribute(REQUEST_ATTRIBUTE);
        if (attribute instanceof AdminPrincipal principal) {
            return Optional.of(principal);
        }
        return Optional.empty();
    }
}
