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

import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.asyncDispatch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.request;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.Instant;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.ResponseEntity;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.request.async.DeferredResult;

class AdminApiInstanceRoutesTest {

    private static final String SECRET = "s3cret";

    private final StatusService statusService = mock(StatusService.class);
    private final AwaitService awaitService = mock(AwaitService.class);
    private final CycleTrigger cycleTrigger = mock(CycleTrigger.class);
    private final AdminActionService actionService = mock(AdminActionService.class);
    private final StubDirectory directory = new StubDirectory();
    private MockMvc mvc;

    @BeforeEach
    void setUp() {
        directory.services.put("inst1", new InstanceServices("inst1", statusService, awaitService, cycleTrigger, actionService));
        directory.summaries.put("inst1", new InstanceSummary("inst1", InstanceSummary.RUNNING, "becpg-inst1", null, null, 0, null));
        directory.summaries.put("inst2", new InstanceSummary("inst2", "FAILED_TO_START", "becpg-inst2", null,
                "CommunicationsException", 2, "2026-12-15T10:02:00Z"));
        when(statusService.currentStatus()).thenReturn(new CellStatus("now",
                List.of(StatusAssembler.assemble("inst1", new InstanceMetrics(), Instant.EPOCH))));
        AdminProperties properties = new AdminProperties();
        properties.setSecret(SECRET);
        mvc = MockMvcBuilders.standaloneSetup(new AdminApiController(directory))
                .addFilters(new AdminAccessFilter(properties)).build();
    }

    @Test
    void listsTheInstances() throws Exception {
        mvc.perform(get("/becpg/api/v1/instances").header(AdminAccessFilter.SECRET_HEADER, SECRET))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.instances[0].id").value("inst1"))
                .andExpect(jsonPath("$.instances[1].state").value("FAILED_TO_START"))
                .andExpect(jsonPath("$.instances[1].lastError").value("CommunicationsException"));
    }

    @Test
    void statusListsTheInstancesThatDoNotRun() throws Exception {
        mvc.perform(get("/becpg/api/v1/status").header(AdminAccessFilter.SECRET_HEADER, SECRET))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.instances[0].id").value("inst1"))
                .andExpect(jsonPath("$.instances[1].id").value("inst2"))
                .andExpect(jsonPath("$.instances[1].state").value("failed_to_start"))
                .andExpect(jsonPath("$.instances[1].lastError").value("instance: CommunicationsException"));
    }

    @Test
    void servesTheStatusOfOneInstance() throws Exception {
        mvc.perform(get("/becpg/api/v1/instances/inst1/status").header(AdminAccessFilter.SECRET_HEADER, SECRET))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.instances.length()").value(1))
                .andExpect(jsonPath("$.instances[0].id").value("inst1"));
        mvc.perform(get("/becpg/api/v1/instances/other/status").header(AdminAccessFilter.SECRET_HEADER, SECRET))
                .andExpect(status().isNotFound());
    }

    @Test
    void awaitsOnTheRequestedInstance() throws Exception {
        DeferredResult<ResponseEntity<AwaitResponse>> deferred = new DeferredResult<>();
        when(awaitService.await(1_000L, null)).thenReturn(deferred);

        MvcResult result = mvc.perform(get("/becpg/api/v1/instances/inst1/await").param("commitTime", "1000")
                        .header(AdminAccessFilter.SECRET_HEADER, SECRET))
                .andExpect(request().asyncStarted()).andReturn();
        deferred.setResult(ResponseEntity.ok(new AwaitResponse(true, 1_000L, 2_000L, true, 5L, null, "Indexed")));

        mvc.perform(asyncDispatch(result)).andExpect(status().isOk());
    }

    @Test
    void answers503ForAnInstanceThatDoesNotRunAnd404ForAnUnknownOne() throws Exception {
        MvcResult notRunning = mvc.perform(get("/becpg/api/v1/instances/inst2/await").param("commitTime", "1000")
                .header(AdminAccessFilter.SECRET_HEADER, SECRET)).andReturn();
        mvc.perform(asyncDispatch(notRunning)).andExpect(status().isServiceUnavailable());
        mvc.perform(post("/becpg/api/v1/instances/other/poke").header(AdminAccessFilter.SECRET_HEADER, SECRET))
                .andExpect(status().isNotFound());
        verifyNoInteractions(awaitService, cycleTrigger);
    }

    @Test
    void pokesTheRequestedInstance() throws Exception {
        when(cycleTrigger.poke()).thenReturn(CycleTrigger.PokeOutcome.COALESCED);

        mvc.perform(post("/becpg/api/v1/instances/inst1/poke").header(AdminAccessFilter.SECRET_HEADER, SECRET))
                .andExpect(status().isAccepted())
                .andExpect(jsonPath("$.outcome").value("COALESCED"));
    }

    @Test
    void legacyEndpointsAnswer404WithoutDefaultInstance() throws Exception {
        MvcResult await = mvc.perform(get("/becpg/api/v1/await").param("commitTime", "1000")
                .header(AdminAccessFilter.SECRET_HEADER, SECRET)).andReturn();
        mvc.perform(asyncDispatch(await)).andExpect(status().isNotFound());
        mvc.perform(post("/becpg/api/v1/poke").header(AdminAccessFilter.SECRET_HEADER, SECRET))
                .andExpect(status().isNotFound());
    }

    @Test
    void legacyEndpointsServeTheDefaultInstance() throws Exception {
        directory.defaultId = "inst1";
        when(cycleTrigger.poke()).thenReturn(CycleTrigger.PokeOutcome.TRIGGERED);

        mvc.perform(post("/becpg/api/v1/poke").header(AdminAccessFilter.SECRET_HEADER, SECRET))
                .andExpect(status().isAccepted());
    }

    private static final class StubDirectory implements InstanceDirectory {

        private final Map<String, InstanceSummary> summaries = new LinkedHashMap<>();
        private final Map<String, InstanceServices> services = new HashMap<>();
        private String defaultId;

        @Override
        public InstanceList list() {
            return new InstanceList(defaultId, List.copyOf(summaries.values()), null);
        }

        @Override
        public Optional<InstanceSummary> summary(String id) {
            return Optional.ofNullable(summaries.get(id));
        }

        @Override
        public Optional<InstanceServices> running(String id) {
            return Optional.ofNullable(services.get(id));
        }

        @Override
        public Optional<String> defaultInstanceId() {
            return Optional.ofNullable(defaultId);
        }
    }
}
