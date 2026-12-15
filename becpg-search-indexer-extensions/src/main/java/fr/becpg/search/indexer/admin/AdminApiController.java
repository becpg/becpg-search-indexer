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
import java.time.Clock;
import java.util.Optional;

import jakarta.servlet.http.HttpServletRequest;

import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.context.request.async.DeferredResult;

/**
 * JSON admin API of the indexer, guarded by {@link AdminAccessFilter}. As a second line of defence, every endpoint refuses a request the filter did not authenticate (401), and actions refuse a caller without the admin role (403), so a request that reached the controller without passing the filter can never run anything.
 * <ul>
 * <li>{@code GET /becpg/api/v1/status}: status of every indexed instance (read by becpg-monitors and the UI);</li>
 * <li>{@code GET /becpg/api/v1/instances}: the instances, their life cycle state and the registry health;</li>
 * <li>{@code GET /becpg/api/v1/instances/{inst}/status}: status of one instance;</li>
 * <li>{@code GET /becpg/api/v1/instances/{inst}/await?commitTime=&timeoutMs=}: long-poll until a commit time of that instance is indexed (waitForIndex);</li>
 * <li>{@code POST /becpg/api/v1/instances/{inst}/poke}: run a continuous indexing cycle of that instance now, admin role only;</li>
 * <li>{@code POST /becpg/api/v1/instances/{inst}/actions}: operator actions on that instance, admin role only;</li>
 * <li>{@code GET /becpg/api/v1/await}, {@code POST /becpg/api/v1/poke}, {@code POST /becpg/api/v1/actions}: the same on the default instance (the only one of a single-instance indexer), kept for the repositories that call them;</li>
 * <li>{@code GET /becpg/api/v1/whoami}: the caller and its role, for the UI.</li>
 * </ul>
 * An unknown instance answers 404, and an instance that does not run (starting, failed to start) 503.
 */
@RestController
@ConditionalOnProperty(prefix = AdminProperties.PREFIX, name = "enabled", havingValue = "true", matchIfMissing = true)
public class AdminApiController {

    /** Base path of the API. */
    public static final String API_BASE = "/becpg/api/v1";

    private static final String INSTANCE_BASE = API_BASE + "/instances/{instanceId}";
    private static final String PARAM_INSTANCE_ID = "instanceId";
    private static final String PARAM_COMMIT_TIME = "commitTime";
    private static final String PARAM_TIMEOUT_MS = "timeoutMs";
    private static final String UI_INDEX = AdminAccessFilter.UI_PATH_PREFIX + "/index.html";

    private final InstanceDirectory directory;
    private final InstanceStatusCollector statusCollector;

    /**
     * Creates the controller.
     *
     * @param directory the instances served
     */
    public AdminApiController(InstanceDirectory directory) {
        this.directory = directory;
        this.statusCollector = new InstanceStatusCollector(directory, Clock.systemUTC());
    }

    /**
     * Returns the status of every instance.
     *
     * @param httpRequest the HTTP request, carrying the caller
     * @return the cell status
     */
    @GetMapping(API_BASE + "/status")
    public ResponseEntity<CellStatus> status(HttpServletRequest httpRequest) {
        if (isAnonymous(httpRequest)) {
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED).build();
        }
        return ResponseEntity.ok(statusCollector.cellStatus());
    }

    /**
     * Lists the instances.
     *
     * @param httpRequest the HTTP request, carrying the caller
     * @return the instances and the registry health
     */
    @GetMapping(API_BASE + "/instances")
    public ResponseEntity<InstanceList> instances(HttpServletRequest httpRequest) {
        if (isAnonymous(httpRequest)) {
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED).build();
        }
        return ResponseEntity.ok(directory.list());
    }

    /**
     * Returns the status of one instance.
     *
     * @param instanceId the instance id
     * @param httpRequest the HTTP request, carrying the caller
     * @return the status, 404 for an unknown instance
     */
    @GetMapping(INSTANCE_BASE + "/status")
    public ResponseEntity<CellStatus> instanceStatus(@PathVariable(PARAM_INSTANCE_ID) String instanceId,
            HttpServletRequest httpRequest) {
        if (isAnonymous(httpRequest)) {
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED).build();
        }
        return directory.summary(instanceId).map(statusCollector::instanceStatus).map(ResponseEntity::ok)
                .orElseGet(() -> ResponseEntity.status(HttpStatus.NOT_FOUND).build());
    }

    /**
     * Waits until the default instance has indexed every transaction committed up to a point in time.
     *
     * @param commitTime the repository commit time in epoch milliseconds
     * @param timeoutMs how long to wait, capped by {@code becpg.admin.await.max-timeout}
     * @param httpRequest the HTTP request, carrying the caller
     * @return 200 when indexed, 408 on timeout, 429 when too many requests wait, 400 for an invalid commit time
     */
    @GetMapping(API_BASE + "/await")
    public DeferredResult<ResponseEntity<AwaitResponse>> await(@RequestParam(PARAM_COMMIT_TIME) long commitTime,
            @RequestParam(name = PARAM_TIMEOUT_MS, required = false) Long timeoutMs, HttpServletRequest httpRequest) {
        return awaitOn(directory.defaultInstanceId(), new AwaitRequest(commitTime, timeoutMs), httpRequest);
    }

    /**
     * Waits until an instance has indexed every transaction committed up to a point in time.
     *
     * @param instanceId the instance id
     * @param commitTime the repository commit time in epoch milliseconds
     * @param timeoutMs how long to wait, capped by {@code becpg.admin.await.max-timeout}
     * @param httpRequest the HTTP request, carrying the caller
     * @return as {@link #await(long, Long, HttpServletRequest)}, plus 404 for an unknown instance and 503 for an instance that does not run
     */
    @GetMapping(INSTANCE_BASE + "/await")
    public DeferredResult<ResponseEntity<AwaitResponse>> awaitInstance(@PathVariable(PARAM_INSTANCE_ID) String instanceId,
            @RequestParam(PARAM_COMMIT_TIME) long commitTime,
            @RequestParam(name = PARAM_TIMEOUT_MS, required = false) Long timeoutMs, HttpServletRequest httpRequest) {
        return awaitOn(Optional.of(instanceId), new AwaitRequest(commitTime, timeoutMs), httpRequest);
    }

    /**
     * Runs a continuous indexing cycle of the default instance as soon as the running one, if any, ends, instead of waiting for the polling delay. Concurrent requests share the queued cycle.
     *
     * @param httpRequest the HTTP request, carrying the caller
     * @return 202 when a cycle is queued, 503 when there is no running continuous indexing
     */
    @PostMapping(API_BASE + "/poke")
    public ResponseEntity<PokeResponse> poke(HttpServletRequest httpRequest) {
        return pokeOn(directory.defaultInstanceId(), httpRequest);
    }

    /**
     * Runs a continuous indexing cycle of an instance now.
     *
     * @param instanceId the instance id
     * @param httpRequest the HTTP request, carrying the caller
     * @return as {@link #poke(HttpServletRequest)}, plus 404 for an unknown instance
     */
    @PostMapping(INSTANCE_BASE + "/poke")
    public ResponseEntity<PokeResponse> pokeInstance(@PathVariable(PARAM_INSTANCE_ID) String instanceId,
            HttpServletRequest httpRequest) {
        return pokeOn(Optional.of(instanceId), httpRequest);
    }

    /**
     * Runs an operator action on the default instance.
     *
     * @param request the action
     * @param httpRequest the HTTP request, carrying the caller for the audit log
     * @return the outcome with its HTTP status
     */
    @PostMapping(API_BASE + "/actions")
    public ResponseEntity<ActionOutcome> act(@RequestBody ActionRequest request, HttpServletRequest httpRequest) {
        return actOn(directory.defaultInstanceId(), request, httpRequest);
    }

    /**
     * Runs an operator action on an instance.
     *
     * @param instanceId the instance id
     * @param request the action
     * @param httpRequest the HTTP request, carrying the caller for the audit log
     * @return the outcome with its HTTP status, 404 for an unknown instance, 503 for an instance that does not run
     */
    @PostMapping(INSTANCE_BASE + "/actions")
    public ResponseEntity<ActionOutcome> actOnInstance(@PathVariable(PARAM_INSTANCE_ID) String instanceId,
            @RequestBody ActionRequest request, HttpServletRequest httpRequest) {
        return actOn(Optional.of(instanceId), request, httpRequest);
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

    private DeferredResult<ResponseEntity<AwaitResponse>> awaitOn(Optional<String> instanceId, AwaitRequest request,
            HttpServletRequest httpRequest) {
        if (isAnonymous(httpRequest)) {
            return answered(HttpStatus.UNAUTHORIZED);
        }
        Optional<InstanceServices> services = instanceId.flatMap(directory::running);
        if (services.isEmpty()) {
            return answered(missingInstanceStatus(instanceId));
        }
        return services.get().await().await(request.commitTime(), request.timeoutMs());
    }

    private ResponseEntity<PokeResponse> pokeOn(Optional<String> instanceId, HttpServletRequest httpRequest) {
        Optional<HttpStatus> refusal = refusalOfAction(httpRequest);
        if (refusal.isPresent()) {
            return ResponseEntity.status(refusal.get()).build();
        }
        Optional<InstanceServices> services = instanceId.flatMap(directory::running);
        if (services.isEmpty()) {
            return ResponseEntity.status(missingInstanceStatus(instanceId)).build();
        }
        CycleTrigger.PokeOutcome outcome = services.get().cycleTrigger().poke();
        HttpStatus status = outcome == CycleTrigger.PokeOutcome.UNAVAILABLE ? HttpStatus.SERVICE_UNAVAILABLE
                : HttpStatus.ACCEPTED;
        return ResponseEntity.status(status).body(new PokeResponse(outcome));
    }

    private ResponseEntity<ActionOutcome> actOn(Optional<String> instanceId, ActionRequest request,
            HttpServletRequest httpRequest) {
        Optional<HttpStatus> refusal = refusalOfAction(httpRequest);
        if (refusal.isPresent()) {
            return ResponseEntity.status(refusal.get()).build();
        }
        Optional<InstanceServices> services = instanceId.flatMap(directory::running);
        if (services.isEmpty()) {
            return ResponseEntity.status(missingInstanceStatus(instanceId)).build();
        }
        ActionOutcome outcome = services.get().actions().execute(request, AdminPrincipal.from(httpRequest));
        return ResponseEntity.status(outcome.httpStatus()).body(outcome);
    }

    /**
     * @param httpRequest the HTTP request
     * @return 401 for a caller the filter did not authenticate, 403 for a caller without the admin role, empty for an admin
     */
    private static Optional<HttpStatus> refusalOfAction(HttpServletRequest httpRequest) {
        Optional<AdminPrincipal> principal = AdminPrincipal.authenticated(httpRequest);
        if (principal.isEmpty()) {
            return Optional.of(HttpStatus.UNAUTHORIZED);
        }
        if (!principal.get().role().canRunActions()) {
            return Optional.of(HttpStatus.FORBIDDEN);
        }
        return Optional.empty();
    }

    /**
     * @param instanceId the requested instance, empty when no default instance can be chosen
     * @return 503 for a known instance that does not run, 404 otherwise
     */
    private HttpStatus missingInstanceStatus(Optional<String> instanceId) {
        return instanceId.flatMap(directory::summary).isPresent() ? HttpStatus.SERVICE_UNAVAILABLE : HttpStatus.NOT_FOUND;
    }

    private static boolean isAnonymous(HttpServletRequest httpRequest) {
        return AdminPrincipal.authenticated(httpRequest).isEmpty();
    }

    private static DeferredResult<ResponseEntity<AwaitResponse>> answered(HttpStatus status) {
        DeferredResult<ResponseEntity<AwaitResponse>> result = new DeferredResult<>();
        result.setResult(ResponseEntity.status(status).build());
        return result;
    }

    /**
     * Parameters of an await request.
     *
     * @param commitTime the repository commit time in epoch milliseconds
     * @param timeoutMs the requested timeout, or {@code null}
     */
    private record AwaitRequest(long commitTime, Long timeoutMs) {
    }
}
