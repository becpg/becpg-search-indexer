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
package fr.becpg.search.indexer.assoc;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcOperations;

/**
 * Reads the peer associations of many source nodes from the repository database, one query per partition of ids.
 */
public class NodeAssociationReader {

    private static final Logger LOGGER = LoggerFactory.getLogger(NodeAssociationReader.class);

    private static final int COLUMN_SOURCE = 1;
    private static final int COLUMN_URI = 2;
    private static final int COLUMN_LOCAL_NAME = 3;
    private static final int COLUMN_PROTOCOL = 4;
    private static final int COLUMN_IDENTIFIER = 5;
    private static final int COLUMN_UUID = 6;

    private final NamedParameterJdbcOperations jdbc;
    private final NodeAssociationQuery query;

    /**
     * @param jdbc the read-only access to the repository database
     * @param query the SQL builder
     */
    public NodeAssociationReader(NamedParameterJdbcOperations jdbc, NodeAssociationQuery query) {
        this.jdbc = jdbc;
        this.query = query;
    }

    /**
     * Reads the associations of the given source nodes.
     *
     * @param sourceNodeIds the database ids of the source nodes
     * @return the associations, grouped by source node and ordered by type and index
     */
    public List<NodeAssociation> read(Collection<Long> sourceNodeIds) {
        List<NodeAssociation> associations = new ArrayList<>();
        for (List<Long> partition : query.partition(sourceNodeIds)) {
            associations.addAll(jdbc.query(query.sql(), query.parameters(partition), NodeAssociationReader::mapRow));
        }
        if (LOGGER.isDebugEnabled()) {
            LOGGER.debug("Read {} associations for {} source nodes", associations.size(), sourceNodeIds.size());
        }
        return associations;
    }

    private static NodeAssociation mapRow(ResultSet resultSet, int rowNum) throws SQLException {
        return new NodeAssociation(resultSet.getLong(COLUMN_SOURCE), resultSet.getString(COLUMN_URI),
                resultSet.getString(COLUMN_LOCAL_NAME), resultSet.getString(COLUMN_PROTOCOL),
                resultSet.getString(COLUMN_IDENTIFIER), resultSet.getString(COLUMN_UUID));
    }
}
