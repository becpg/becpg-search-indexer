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
package fr.becpg.search.indexer.namespace;

import java.time.Duration;

import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * Settings of the namespace prefixes read from the repository ({@code becpg.namespaces.*}).
 */
@ConfigurationProperties(prefix = NamespacePrefixProperties.PREFIX)
public class NamespacePrefixProperties {

    /** Property prefix. */
    public static final String PREFIX = "becpg.namespaces";

    private boolean fromRepository = true;
    private Duration refreshInterval = Duration.ofMinutes(10);
    private Duration retryInterval = Duration.ofMinutes(1);
    private Duration timeout = Duration.ofSeconds(10);

    /**
     * @return whether the prefixes are read from the repository models ({@code false}: the prefix file only)
     */
    public boolean isFromRepository() {
        return fromRepository;
    }

    /**
     * @param fromRepository whether the prefixes are read from the repository models
     */
    public void setFromRepository(boolean fromRepository) {
        this.fromRepository = fromRepository;
    }

    /**
     * @return the delay between two refreshes once the models were read
     */
    public Duration getRefreshInterval() {
        return refreshInterval;
    }

    /**
     * @param refreshInterval the delay between two refreshes once the models were read
     */
    public void setRefreshInterval(Duration refreshInterval) {
        this.refreshInterval = refreshInterval;
    }

    /**
     * @return the delay between two attempts while the repository does not answer
     */
    public Duration getRetryInterval() {
        return retryInterval;
    }

    /**
     * @param retryInterval the delay between two attempts while the repository does not answer
     */
    public void setRetryInterval(Duration retryInterval) {
        this.retryInterval = retryInterval;
    }

    /**
     * @return the timeout of each repository request
     */
    public Duration getTimeout() {
        return timeout;
    }

    /**
     * @param timeout the timeout of each repository request
     */
    public void setTimeout(Duration timeout) {
        this.timeout = timeout;
    }
}
