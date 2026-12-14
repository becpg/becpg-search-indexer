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

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;

import java.nio.charset.StandardCharsets;
import java.util.Base64;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpHeaders;
import org.springframework.mock.web.MockFilterChain;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

class AdminAccessFilterTest {

    private static final String STATUS_PATH = "/becpg/api/v1/status";
    private static final String ACTIONS_PATH = "/becpg/api/v1/actions";
    private static final String UI_PATH = "/becpg-admin/index.html";
    private static final String SECRET = "s3cret";

    private AdminProperties properties;
    private AdminAccessFilter filter;

    @BeforeEach
    void setUp() {
        properties = new AdminProperties();
        properties.setSecret(SECRET);
        properties.setReadUser("reader");
        properties.setReadPassword("readpw");
        properties.setAdminUser("admin");
        properties.setAdminPassword("adminpw");
        filter = new AdminAccessFilter(properties);
    }

    @Test
    void acceptsValidSecretAsAdmin() throws Exception {
        MockHttpServletRequest request = request("POST", ACTIONS_PATH);
        request.addHeader(AdminAccessFilter.SECRET_HEADER, SECRET);

        MockFilterChain chain = runFilter(request);

        assertNotNull(chain.getRequest());
        assertEquals(AdminRole.ADMIN, AdminPrincipal.from(request).role());
    }

    @Test
    void refusesWrongSecret() throws Exception {
        MockHttpServletRequest request = request("GET", STATUS_PATH);
        request.addHeader(AdminAccessFilter.SECRET_HEADER, "wrong");
        MockHttpServletResponse response = new MockHttpServletResponse();
        MockFilterChain chain = new MockFilterChain();

        filter.doFilter(request, response, chain);

        assertEquals(401, response.getStatus());
        assertNull(chain.getRequest());
    }

    @Test
    void refusesSecretHeaderWhenNoSecretConfigured() throws Exception {
        properties.setSecret("");
        MockHttpServletRequest request = request("GET", STATUS_PATH);
        request.addHeader(AdminAccessFilter.SECRET_HEADER, "");
        MockHttpServletResponse response = new MockHttpServletResponse();

        filter.doFilter(request, response, new MockFilterChain());

        assertEquals(401, response.getStatus());
    }

    @Test
    void refusesMissingCredentialsWithBasicChallenge() throws Exception {
        MockHttpServletResponse response = new MockHttpServletResponse();

        filter.doFilter(request("GET", UI_PATH), response, new MockFilterChain());

        assertEquals(401, response.getStatus());
        assertNotNull(response.getHeader(HttpHeaders.WWW_AUTHENTICATE));
    }

    @Test
    void readUserCanReadStatus() throws Exception {
        MockHttpServletRequest request = request("GET", STATUS_PATH);
        request.addHeader(HttpHeaders.AUTHORIZATION, basic("reader", "readpw"));

        MockFilterChain chain = runFilter(request);

        assertNotNull(chain.getRequest());
        assertEquals(new AdminPrincipal("reader", AdminRole.READ), AdminPrincipal.from(request));
    }

    @Test
    void readUserCannotRunActions() throws Exception {
        MockHttpServletRequest request = request("POST", ACTIONS_PATH);
        request.addHeader(HttpHeaders.AUTHORIZATION, basic("reader", "readpw"));
        MockHttpServletResponse response = new MockHttpServletResponse();

        filter.doFilter(request, response, new MockFilterChain());

        assertEquals(403, response.getStatus());
    }

    @Test
    void adminUserCanRunActions() throws Exception {
        MockHttpServletRequest request = request("POST", ACTIONS_PATH);
        request.addHeader(HttpHeaders.AUTHORIZATION, basic("admin", "adminpw"));

        MockFilterChain chain = runFilter(request);

        assertNotNull(chain.getRequest());
        assertEquals(AdminRole.ADMIN, AdminPrincipal.from(request).role());
    }

    @Test
    void userWithBlankPasswordIsDisabled() throws Exception {
        properties.setReadPassword("");
        MockHttpServletRequest request = request("GET", STATUS_PATH);
        request.addHeader(HttpHeaders.AUTHORIZATION, basic("reader", ""));
        MockHttpServletResponse response = new MockHttpServletResponse();

        filter.doFilter(request, response, new MockFilterChain());

        assertEquals(401, response.getStatus());
    }

    @Test
    void anonymousAllowedWhenConfigured() throws Exception {
        properties.setAllowAnonymous(true);
        MockHttpServletRequest request = request("GET", STATUS_PATH);

        MockFilterChain chain = runFilter(request);

        assertNotNull(chain.getRequest());
        assertEquals(new AdminPrincipal(AdminPrincipal.ANONYMOUS_CALLER, AdminRole.READ), AdminPrincipal.from(request));
    }

    @Test
    void anonymousCallerCannotRunActions() throws Exception {
        properties.setAllowAnonymous(true);
        MockHttpServletResponse response = new MockHttpServletResponse();

        filter.doFilter(request("POST", ACTIONS_PATH), response, new MockFilterChain());

        assertEquals(403, response.getStatus());
    }

    @Test
    void pathParameterDoesNotSkipAuthentication() throws Exception {
        MockHttpServletResponse response = new MockHttpServletResponse();
        MockFilterChain chain = new MockFilterChain();

        filter.doFilter(request("POST", "/becpg;x=1/api/v1/actions"), response, chain);

        assertEquals(401, response.getStatus());
        assertNull(chain.getRequest());
    }

    @Test
    void encodedPathDoesNotSkipAuthentication() throws Exception {
        MockHttpServletResponse response = new MockHttpServletResponse();
        MockFilterChain chain = new MockFilterChain();

        filter.doFilter(request("GET", "/%62ecpg/api/v1/status"), response, chain);

        assertEquals(401, response.getStatus());
        assertNull(chain.getRequest());
    }

    @Test
    void readUserCannotChangeStateWhateverThePath() throws Exception {
        MockHttpServletRequest request = request("POST", "/becpg;x=1/api/v1/actions");
        request.addHeader(HttpHeaders.AUTHORIZATION, basic("reader", "readpw"));
        MockHttpServletResponse response = new MockHttpServletResponse();

        filter.doFilter(request, response, new MockFilterChain());

        assertEquals(403, response.getStatus());
    }

    private MockFilterChain runFilter(MockHttpServletRequest request) throws Exception {
        MockFilterChain chain = new MockFilterChain();
        filter.doFilter(request, new MockHttpServletResponse(), chain);
        return chain;
    }

    private static MockHttpServletRequest request(String method, String path) {
        MockHttpServletRequest request = new MockHttpServletRequest(method, path);
        request.setRequestURI(path);
        return request;
    }

    private static String basic(String user, String password) {
        String token = user + ":" + password;
        return "Basic " + Base64.getEncoder().encodeToString(token.getBytes(StandardCharsets.UTF_8));
    }
}
