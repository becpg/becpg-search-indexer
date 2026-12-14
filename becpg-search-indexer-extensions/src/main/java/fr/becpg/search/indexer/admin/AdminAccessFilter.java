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

import java.io.IOException;
import java.util.Optional;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.web.filter.OncePerRequestFilter;

/**
 * Guards the admin API ({@value #API_PATH_PREFIX}) and UI ({@value #UI_PATH_PREFIX}).
 * <p>
 * A caller is authenticated by the shared secret header {@value #SECRET_HEADER} (admin role), by HTTP Basic credentials of the read or admin user, or anonymously with the read role when {@code becpg.admin.allow-anonymous=true}. Any request other than {@code GET} or {@code HEAD} requires the admin role.
 * <p>
 * The filter never decides from the request path whether it applies: the container maps it on the decoded, normalised path ({@code FilterRegistrationBean} URL patterns), while the raw {@code getRequestURI()} still carries encoded characters and {@code ;} path parameters. Re-testing the raw URI would let {@code /becpg;x/api/v1/actions} or {@code /%62ecpg/...} skip authentication while Spring MVC still routes them to the controller. The principal is stored on the request under {@link AdminPrincipal#REQUEST_ATTRIBUTE} for the audit log.
 * <p>
 * A small servlet filter is used instead of Spring Security to keep the dependencies of the indexer minimal.
 */
public class AdminAccessFilter extends OncePerRequestFilter {

    /** Header carrying the shared secret. */
    public static final String SECRET_HEADER = "X-Becpg-Search-Secret";

    /** Path prefix of the JSON API. */
    public static final String API_PATH_PREFIX = "/becpg/";

    /** Path prefix of the static UI. */
    public static final String UI_PATH_PREFIX = "/becpg-admin";

    private static final Logger AUDIT = LoggerFactory.getLogger(AdminAuditLog.AUDIT_LOGGER);
    private static final String REALM_HEADER_VALUE = "Basic realm=\"beCPG Search Indexer\", charset=\"UTF-8\"";
    private static final String UNAUTHORIZED_BODY = "{\"error\":\"unauthorized\"}";
    private static final String FORBIDDEN_BODY = "{\"error\":\"forbidden\",\"message\":\"admin role required\"}";

    private final AdminProperties properties;

    /**
     * Creates the filter.
     *
     * @param properties the admin settings holding the secret and the users
     */
    public AdminAccessFilter(AdminProperties properties) {
        this.properties = properties;
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        Optional<AdminPrincipal> principal = authenticate(request);
        if (principal.isEmpty()) {
            reject(response, HttpServletResponse.SC_UNAUTHORIZED, UNAUTHORIZED_BODY);
            return;
        }
        if (requiresAdmin(request) && !principal.get().role().canRunActions()) {
            AUDIT.warn("denied user={} role={} method={} path={}", principal.get().name(), principal.get().role(),
                    request.getMethod(), pathOf(request));
            reject(response, HttpServletResponse.SC_FORBIDDEN, FORBIDDEN_BODY);
            return;
        }
        request.setAttribute(AdminPrincipal.REQUEST_ATTRIBUTE, principal.get());
        chain.doFilter(request, response);
    }

    /**
     * Resolves the caller from the secret header, the Basic credentials or the anonymous setting.
     *
     * @param request the current request
     * @return the principal, or empty when the caller must be refused
     */
    Optional<AdminPrincipal> authenticate(HttpServletRequest request) {
        String secret = request.getHeader(SECRET_HEADER);
        if (secret != null) {
            return authenticateSecret(secret);
        }
        Optional<BasicCredentials> credentials = BasicCredentials.parse(request.getHeader(HttpHeaders.AUTHORIZATION));
        if (credentials.isPresent()) {
            return authenticateUser(credentials.get());
        }
        if (properties.isAllowAnonymous()) {
            return Optional.of(new AdminPrincipal(AdminPrincipal.ANONYMOUS_CALLER, AdminRole.READ));
        }
        return Optional.empty();
    }

    private Optional<AdminPrincipal> authenticateSecret(String secret) {
        if (SecretMatcher.matches(properties.getSecret(), secret)) {
            return Optional.of(new AdminPrincipal(AdminPrincipal.SECRET_CALLER, AdminRole.ADMIN));
        }
        return Optional.empty();
    }

    private Optional<AdminPrincipal> authenticateUser(BasicCredentials credentials) {
        boolean adminUser = isUser(properties.getAdminUser(), properties.getAdminPassword(), credentials);
        boolean readUser = isUser(properties.getReadUser(), properties.getReadPassword(), credentials);
        if (adminUser) {
            return Optional.of(new AdminPrincipal(credentials.user(), AdminRole.ADMIN));
        }
        if (readUser) {
            return Optional.of(new AdminPrincipal(credentials.user(), AdminRole.READ));
        }
        return Optional.empty();
    }

    private static boolean isUser(String user, String password, BasicCredentials credentials) {
        boolean sameUser = SecretMatcher.matches(user, credentials.user());
        boolean samePassword = SecretMatcher.matches(password, credentials.password());
        return sameUser && samePassword;
    }

    /**
     * @param request the current request
     * @return whether the request may change state, whatever its path
     */
    static boolean requiresAdmin(HttpServletRequest request) {
        return !HttpMethod.GET.matches(request.getMethod()) && !HttpMethod.HEAD.matches(request.getMethod());
    }

    private static void reject(HttpServletResponse response, int status, String body) throws IOException {
        response.setStatus(status);
        if (status == HttpServletResponse.SC_UNAUTHORIZED) {
            response.setHeader(HttpHeaders.WWW_AUTHENTICATE, REALM_HEADER_VALUE);
        }
        response.setContentType(MediaType.APPLICATION_JSON_VALUE);
        response.getWriter().write(body);
    }

    private static String pathOf(HttpServletRequest request) {
        String pathInfo = request.getPathInfo();
        return request.getServletPath() + (pathInfo == null ? "" : pathInfo);
    }
}
