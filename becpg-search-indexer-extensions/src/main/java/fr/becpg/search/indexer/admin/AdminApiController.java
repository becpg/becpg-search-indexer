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

import java.net.URI;
import java.util.Optional;

import jakarta.servlet.http.HttpServletRequest;

import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.context.request.async.DeferredResult;

/**
 * JSON admin API of the indexer, guarded by {@link AdminAccessFilter}. As a second line of defence, every endpoint refuses a request the filter did not authenticate (401), and actions refuse a caller without the admin role (403), so a request that reached the controller without passing the filter can never run anything.
 * <ul>
 * <li>{@code GET /becpg/api/v1/status}: status of every indexed instance (read by becpg-monitors and the UI);</li>
 * <li>{@code GET /becpg/api/v1/await?commitTime=&timeoutMs=}: long-poll until a commit time is indexed (waitForIndex);</li>
 * <li>{@code POST /becpg/api/v1/poke}: run a continuous indexing cycle now, admin role only (the shared secret);</li>
 * <li>{@code POST /becpg/api/v1/actions}: operator actions, admin role only;</li>
 * <li>{@code GET /becpg/api/v1/whoami}: the caller and its role, for the UI.</li>
 * </ul>
 */
@RestController
@ConditionalOnProperty(prefix = AdminProperties.PREFIX, name = "enabled", havingValue = "true", matchIfMissing = true)
public class AdminApiController {

    /** Base path of the API. */
    public static final String API_BASE = "/becpg/api/v1";

    private static final String PARAM_COMMIT_TIME = "commitTime";
    private static final String PARAM_TIMEOUT_MS = "timeoutMs";
    private static final String UI_INDEX = AdminAccessFilter.UI_PATH_PREFIX + "/index.html";

    private final StatusService statusService;
    private final AwaitService awaitService;
    private final AdminActionService actionService;
    private final CycleTrigger cycleTrigger;

    /**
     * Creates the controller.
     *
     * @param statusService the status
     * @param awaitService the long-poll
     * @param actionService the operator actions
     * @param cycleTrigger runs a continuous indexing cycle now
     */
    public AdminApiController(StatusService statusService, AwaitService awaitService,
            AdminActionService actionService, CycleTrigger cycleTrigger) {
        this.statusService = statusService;
        this.awaitService = awaitService;
        this.actionService = actionService;
        this.cycleTrigger = cycleTrigger;
    }

    /**
     * Returns the status of every instance.
     *
     * @param httpRequest the HTTP request, carrying the caller
     * @return the cell status
     */
    @GetMapping(API_BASE + "/status")
    public ResponseEntity<CellStatus> status(HttpServletRequest httpRequest) {
        if (AdminPrincipal.authenticated(httpRequest).isEmpty()) {
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED).build();
        }
        return ResponseEntity.ok(statusService.currentStatus());
    }

    /**
     * Waits until the indexer has indexed every transaction committed up to a point in time.
     *
     * @param commitTime the repository commit time in epoch milliseconds
     * @param timeoutMs how long to wait, capped by {@code becpg.admin.await.max-timeout}
     * @param httpRequest the HTTP request, carrying the caller
     * @return 200 when indexed, 408 on timeout, 429 when too many requests wait, 400 for an invalid commit time
     */
    @GetMapping(API_BASE + "/await")
    public DeferredResult<ResponseEntity<AwaitResponse>> await(@RequestParam(PARAM_COMMIT_TIME) long commitTime,
            @RequestParam(name = PARAM_TIMEOUT_MS, required = false) Long timeoutMs, HttpServletRequest httpRequest) {
        if (AdminPrincipal.authenticated(httpRequest).isEmpty()) {
            DeferredResult<ResponseEntity<AwaitResponse>> refused = new DeferredResult<>();
            refused.setResult(ResponseEntity.status(HttpStatus.UNAUTHORIZED).build());
            return refused;
        }
        return awaitService.await(commitTime, timeoutMs);
    }

    /**
     * Runs a continuous indexing cycle as soon as the running one, if any, ends, instead of waiting for the polling delay. Concurrent requests share the queued cycle.
     *
     * @param httpRequest the HTTP request, carrying the caller
     * @return 202 when a cycle is queued, 503 when there is no running continuous indexing
     */
    @PostMapping(API_BASE + "/poke")
    public ResponseEntity<PokeResponse> poke(HttpServletRequest httpRequest) {
        Optional<AdminPrincipal> principal = AdminPrincipal.authenticated(httpRequest);
        if (principal.isEmpty()) {
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED).build();
        }
        if (!principal.get().role().canRunActions()) {
            return ResponseEntity.status(HttpStatus.FORBIDDEN).build();
        }
        CycleTrigger.PokeOutcome outcome = cycleTrigger.poke();
        HttpStatus status = outcome == CycleTrigger.PokeOutcome.UNAVAILABLE ? HttpStatus.SERVICE_UNAVAILABLE
                : HttpStatus.ACCEPTED;
        return ResponseEntity.status(status).body(new PokeResponse(outcome));
    }

    /**
     * Runs an operator action.
     *
     * @param request the action
     * @param httpRequest the HTTP request, carrying the caller for the audit log
     * @return the outcome with its HTTP status
     */
    @PostMapping(API_BASE + "/actions")
    public ResponseEntity<ActionOutcome> act(@RequestBody ActionRequest request, HttpServletRequest httpRequest) {
        Optional<AdminPrincipal> principal = AdminPrincipal.authenticated(httpRequest);
        if (principal.isEmpty()) {
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED).build();
        }
        if (!principal.get().role().canRunActions()) {
            return ResponseEntity.status(HttpStatus.FORBIDDEN).build();
        }
        ActionOutcome outcome = actionService.execute(request, principal.get());
        return ResponseEntity.status(outcome.httpStatus()).body(outcome);
    }

    /**
     * Returns the caller, so that the UI shows the admin actions only to admins.
     *
     * @param httpRequest the HTTP request
     * @return the caller
     */
    @GetMapping(API_BASE + "/whoami")
    public ResponseEntity<AdminPrincipal> whoami(HttpServletRequest httpRequest) {
        return AdminPrincipal.authenticated(httpRequest).map(ResponseEntity::ok)
                .orElseGet(() -> ResponseEntity.status(HttpStatus.UNAUTHORIZED).build());
    }

    /**
     * Redirects the UI root to its page.
     *
     * @return a redirect to the UI page
     */
    @GetMapping({AdminAccessFilter.UI_PATH_PREFIX, AdminAccessFilter.UI_PATH_PREFIX + "/"})
    public ResponseEntity<Void> ui() {
        return ResponseEntity.status(HttpStatus.FOUND).location(URI.create(UI_INDEX)).build();
    }
}
