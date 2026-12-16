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

import java.time.Duration;

import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * Settings of the beCPG admin API and UI ({@code becpg.admin.*}).
 * <p>
 * The API accepts the shared secret header {@value AdminAccessFilter#SECRET_HEADER} or HTTP Basic credentials of one of the two configured users. A blank secret or password disables that credential; with every credential blank, all requests are refused unless {@code allowAnonymous} is set.
 */
@ConfigurationProperties(prefix = AdminProperties.PREFIX)
public class AdminProperties {

    /** Property prefix of the admin settings. */
    public static final String PREFIX = "becpg.admin";

    private boolean enabled = true;
    private String instanceId = "default";
    private String secret = "";
    private boolean allowAnonymous;
    private String readUser = "reader";
    private String readPassword = "";
    private String adminUser = "admin";
    private String adminPassword = "";
    private Duration statusCacheTtl = Duration.ofSeconds(2);
    private final Await await = new Await();
    private final Actions actions = new Actions();

    public boolean isEnabled() {
        return enabled;
    }

    public void setEnabled(boolean enabled) {
        this.enabled = enabled;
    }

    public String getInstanceId() {
        return instanceId;
    }

    public void setInstanceId(String instanceId) {
        this.instanceId = instanceId;
    }

    public String getSecret() {
        return secret;
    }

    public void setSecret(String secret) {
        this.secret = secret;
    }

    public boolean isAllowAnonymous() {
        return allowAnonymous;
    }

    public void setAllowAnonymous(boolean allowAnonymous) {
        this.allowAnonymous = allowAnonymous;
    }

    public String getReadUser() {
        return readUser;
    }

    public void setReadUser(String readUser) {
        this.readUser = readUser;
    }

    public String getReadPassword() {
        return readPassword;
    }

    public void setReadPassword(String readPassword) {
        this.readPassword = readPassword;
    }

    public String getAdminUser() {
        return adminUser;
    }

    public void setAdminUser(String adminUser) {
        this.adminUser = adminUser;
    }

    public String getAdminPassword() {
        return adminPassword;
    }

    public void setAdminPassword(String adminPassword) {
        this.adminPassword = adminPassword;
    }

    public Duration getStatusCacheTtl() {
        return statusCacheTtl;
    }

    public void setStatusCacheTtl(Duration statusCacheTtl) {
        this.statusCacheTtl = statusCacheTtl;
    }

    public Await getAwait() {
        return await;
    }

    public Actions getActions() {
        return actions;
    }

    /**
     * Settings of the long-poll {@code /await} endpoint.
     */
    public static class Await {

        private int maxConcurrent = 200;
        private Duration defaultTimeout = Duration.ofSeconds(30);
        private Duration maxTimeout = Duration.ofSeconds(120);
        private Duration pollInterval = Duration.ofMillis(100);
        // Covers the clock skew between the repository (commit time) and the indexer (window end): NTP keeps it to
        // milliseconds on one host or one cluster, and each second here adds a second to every awaited write
        private Duration margin = Duration.ofMillis(250);

        public int getMaxConcurrent() {
            return maxConcurrent;
        }

        public void setMaxConcurrent(int maxConcurrent) {
            this.maxConcurrent = maxConcurrent;
        }

        public Duration getDefaultTimeout() {
            return defaultTimeout;
        }

        public void setDefaultTimeout(Duration defaultTimeout) {
            this.defaultTimeout = defaultTimeout;
        }

        public Duration getMaxTimeout() {
            return maxTimeout;
        }

        public void setMaxTimeout(Duration maxTimeout) {
            this.maxTimeout = maxTimeout;
        }

        public Duration getPollInterval() {
            return pollInterval;
        }

        public void setPollInterval(Duration pollInterval) {
            this.pollInterval = pollInterval;
        }

        /**
         * @return the safety margin added to each awaited commit time, for the clock skew between the repository and the indexer
         */
        public Duration getMargin() {
            return margin;
        }

        /**
         * @param margin the safety margin added to each awaited commit time ({@code becpg.admin.await.margin})
         */
        public void setMargin(Duration margin) {
            this.margin = margin;
        }

        /**
         * @return the safety margin
         * @deprecated use {@link #getMargin()}
         */
        @Deprecated
        public Duration getClockSkewMargin() {
            return margin;
        }

        /**
         * Former name of {@code becpg.admin.await.margin}, still bound.
         *
         * @param clockSkewMargin the safety margin
         * @deprecated use {@link #setMargin(Duration)}
         */
        @Deprecated
        public void setClockSkewMargin(Duration clockSkewMargin) {
            this.margin = clockSkewMargin;
        }
    }

    /**
     * Settings of the operator actions.
     */
    public static class Actions {

        private Duration quietPeriod = Duration.ofSeconds(5);
        private Duration quiesceTimeout = Duration.ofMinutes(10);
        private Duration pausedHeartbeat = Duration.ofSeconds(30);

        public Duration getQuietPeriod() {
            return quietPeriod;
        }

        public void setQuietPeriod(Duration quietPeriod) {
            this.quietPeriod = quietPeriod;
        }

        public Duration getQuiesceTimeout() {
            return quiesceTimeout;
        }

        public void setQuiesceTimeout(Duration quiesceTimeout) {
            this.quiesceTimeout = quiesceTimeout;
        }

        public Duration getPausedHeartbeat() {
            return pausedHeartbeat;
        }

        public void setPausedHeartbeat(Duration pausedHeartbeat) {
            this.pausedHeartbeat = pausedHeartbeat;
        }
    }
}
