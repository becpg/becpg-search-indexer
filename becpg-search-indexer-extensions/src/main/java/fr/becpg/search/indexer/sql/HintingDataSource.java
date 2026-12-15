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
package fr.becpg.search.indexer.sql;

import java.lang.reflect.InvocationHandler;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.lang.reflect.Proxy;
import java.sql.Connection;
import java.sql.SQLException;

import javax.sql.DataSource;

import org.springframework.jdbc.datasource.DelegatingDataSource;

/**
 * Data source whose connections pass the statements they prepare through {@link NodePageQueryHint}. It only wraps the
 * data source seen by a {@code JdbcTemplate}: the pool bean keeps its own type.
 */
public class HintingDataSource extends DelegatingDataSource {

    private static final String PREPARE_STATEMENT = "prepareStatement";

    /**
     * @param target the data source of the template
     */
    public HintingDataSource(DataSource target) {
        super(target);
    }

    @Override
    public Connection getConnection() throws SQLException {
        return hinting(super.getConnection());
    }

    @Override
    public Connection getConnection(String username, String password) throws SQLException {
        return hinting(super.getConnection(username, password));
    }

    static Connection hinting(Connection connection) {
        InvocationHandler handler = (proxy, method, args) -> invoke(connection, method, args);
        return (Connection) Proxy.newProxyInstance(HintingDataSource.class.getClassLoader(), new Class<?>[] { Connection.class },
                handler);
    }

    private static Object invoke(Connection connection, Method method, Object[] args) throws Throwable {
        if (PREPARE_STATEMENT.equals(method.getName()) && args != null && args.length > 0 && args[0] instanceof String sql) {
            args[0] = NodePageQueryHint.apply(sql);
        }
        try {
            return method.invoke(connection, args);
        } catch (InvocationTargetException e) {
            throw e.getCause();
        }
    }
}
