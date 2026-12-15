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

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.asyncDispatch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.request;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.Instant;
import java.util.List;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.request.async.DeferredResult;

class AdminApiControllerTest {

    private static final String SECRET = "s3cret";

    private final StatusService statusService = mock(StatusService.class);
    private final AwaitService awaitService = mock(AwaitService.class);
    private final AdminActionService actionService = mock(AdminActionService.class);
    private final CycleTrigger cycleTrigger = mock(CycleTrigger.class);
    private final InstanceDirectory directory = new SingleInstanceDirectory(
            new InstanceServices("inst1", statusService, awaitService, cycleTrigger, actionService), "becpg", null);
    private MockMvc mvc;

    @BeforeEach
    void setUp() {
        AdminProperties properties = new AdminProperties();
        properties.setSecret(SECRET);
        mvc = MockMvcBuilders.standaloneSetup(new AdminApiController(directory))
                .addFilters(new AdminAccessFilter(properties))
                .build();
    }

    @Test
    void servesStatusWithInstancesArray() throws Exception {
        InstanceMetrics metrics = new InstanceMetrics();
        metrics.setNodesInIndex(42L);
        InstanceStatus instance = StatusAssembler.assemble("inst1", metrics, Instant.EPOCH);
        when(statusService.currentStatus()).thenReturn(new CellStatus("now", List.of(instance)));

        mvc.perform(get("/becpg/api/v1/status").header(AdminAccessFilter.SECRET_HEADER, SECRET))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.instances[0].id").value("inst1"))
                .andExpect(jsonPath("$.instances[0].nodesInIndex").value(42));
    }

    @Test
    void refusesStatusWithoutSecret() throws Exception {
        mvc.perform(get("/becpg/api/v1/status")).andExpect(status().isUnauthorized());
    }

    @Test
    void awaitIsAsynchronous() throws Exception {
        DeferredResult<ResponseEntity<AwaitResponse>> deferred = new DeferredResult<>();
        when(awaitService.await(1_000L, 5_000L)).thenReturn(deferred);

        MvcResult result = mvc.perform(get("/becpg/api/v1/await")
                        .param("commitTime", "1000").param("timeoutMs", "5000")
                        .header(AdminAccessFilter.SECRET_HEADER, SECRET))
                .andExpect(request().asyncStarted())
                .andReturn();
        deferred.setResult(ResponseEntity.ok(new AwaitResponse(true, 1_000L, 5_000L, true, 10L, null, "Indexed")));

        mvc.perform(asyncDispatch(result))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.indexed").value(true));
    }

    @Test
    void awaitRequiresCommitTime() throws Exception {
        mvc.perform(get("/becpg/api/v1/await").header(AdminAccessFilter.SECRET_HEADER, SECRET))
                .andExpect(status().isBadRequest());
    }

    @Test
    void actionUsesOutcomeStatus() throws Exception {
        when(actionService.execute(eq(new ActionRequest("purge", null)), any()))
                .thenReturn(ActionOutcome.of(501, "purge", "Unsupported"));

        mvc.perform(post("/becpg/api/v1/actions").header(AdminAccessFilter.SECRET_HEADER, SECRET)
                        .contentType(MediaType.APPLICATION_JSON).content("{\"action\":\"purge\"}"))
                .andExpect(status().isNotImplemented())
                .andExpect(jsonPath("$.message").value("Unsupported"));
    }

    @Test
    void actionWithoutAuthenticatedCallerIsRefusedByTheController() throws Exception {
        MockMvc unfiltered = MockMvcBuilders.standaloneSetup(new AdminApiController(directory))
                .build();

        unfiltered.perform(post("/becpg/api/v1/actions").contentType(MediaType.APPLICATION_JSON).content("{\"action\":\"pause\"}"))
                .andExpect(status().isUnauthorized());
        unfiltered.perform(get("/becpg/api/v1/status")).andExpect(status().isUnauthorized());
        verifyNoInteractions(actionService, statusService);
    }

    @Test
    void actionWithReadRoleIsRefusedByTheController() throws Exception {
        MockMvc unfiltered = MockMvcBuilders.standaloneSetup(new AdminApiController(directory))
                .build();

        unfiltered.perform(post("/becpg/api/v1/actions").contentType(MediaType.APPLICATION_JSON).content("{\"action\":\"pause\"}")
                        .requestAttr(AdminPrincipal.REQUEST_ATTRIBUTE, new AdminPrincipal("reader", AdminRole.READ)))
                .andExpect(status().isForbidden());
        verifyNoInteractions(actionService);
    }

    @Test
    void pokeQueuesACycle() throws Exception {
        when(cycleTrigger.poke()).thenReturn(CycleTrigger.PokeOutcome.TRIGGERED);

        mvc.perform(post("/becpg/api/v1/poke").header(AdminAccessFilter.SECRET_HEADER, SECRET))
                .andExpect(status().isAccepted())
                .andExpect(jsonPath("$.outcome").value("TRIGGERED"));
    }

    @Test
    void pokeWithoutContinuousIndexingIsUnavailable() throws Exception {
        when(cycleTrigger.poke()).thenReturn(CycleTrigger.PokeOutcome.UNAVAILABLE);

        mvc.perform(post("/becpg/api/v1/poke").header(AdminAccessFilter.SECRET_HEADER, SECRET))
                .andExpect(status().isServiceUnavailable());
    }

    @Test
    void pokeWithoutSecretIsRefused() throws Exception {
        mvc.perform(post("/becpg/api/v1/poke")).andExpect(status().isUnauthorized());
        verifyNoInteractions(cycleTrigger);
    }

    @Test
    void redirectsUiRoot() throws Exception {
        mvc.perform(get("/becpg-admin/").header(AdminAccessFilter.SECRET_HEADER, SECRET))
                .andExpect(status().isFound())
                .andExpect(header().string("Location", "/becpg-admin/index.html"));
    }
}
