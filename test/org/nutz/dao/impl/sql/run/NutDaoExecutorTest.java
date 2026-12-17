package org.nutz.dao.impl.sql.run;

import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;

import java.lang.reflect.InvocationHandler;
import java.lang.reflect.Method;
import java.lang.reflect.Proxy;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;

import org.junit.Test;

public class NutDaoExecutorTest {

    @Test
    public void fallsBackToSingleArgumentPrepareStatement() throws Exception {
        final boolean[] singleArgumentCalled = {false};
        final PreparedStatement prepared = preparedStatement();
        Connection connection = (Connection) Proxy.newProxyInstance(
                NutDaoExecutorTest.class.getClassLoader(),
                new Class<?>[]{Connection.class},
                new InvocationHandler() {
                    @Override
                    public Object invoke(Object proxy, Method method, Object[] args) throws Throwable {
                        if ("prepareStatement".equals(method.getName())) {
                            if (args != null && args.length == 3) {
                                throw new SQLException("Does not support prepareStatement");
                            }
                            if (args != null && args.length == 1) {
                                singleArgumentCalled[0] = true;
                                return prepared;
                            }
                        }
                        return null;
                    }
                });

        PreparedStatement actual = NutDaoExecutor.prepareQueryStatement(connection,
                                                                        "SELECT 1",
                                                                        ResultSet.TYPE_FORWARD_ONLY);
        assertSame(prepared, actual);
        assertTrue(singleArgumentCalled[0]);
    }

    @Test
    public void keepsOriginalErrorWhenBothPrepareCallsFail() throws Exception {
        Connection connection = (Connection) Proxy.newProxyInstance(
                NutDaoExecutorTest.class.getClassLoader(),
                new Class<?>[]{Connection.class},
                new InvocationHandler() {
                    @Override
                    public Object invoke(Object proxy, Method method, Object[] args) throws Throwable {
                        if ("prepareStatement".equals(method.getName())) {
                            throw new SQLException("prepare failed " + args.length);
                        }
                        return null;
                    }
                });
        try {
            NutDaoExecutor.prepareQueryStatement(connection, "SELECT 1", ResultSet.TYPE_FORWARD_ONLY);
            fail("Expected a SQLException");
        }
        catch (SQLException e) {
            assertTrue(e.getMessage().contains("prepare failed 3"));
            assertNotNull(e.getSuppressed());
            assertTrue(e.getSuppressed().length == 1);
        }
    }

    @Test
    public void doesNotFallbackForScrollableCursor() throws Exception {
        final boolean[] singleArgumentCalled = {false};
        Connection connection = (Connection) Proxy.newProxyInstance(
                NutDaoExecutorTest.class.getClassLoader(),
                new Class<?>[]{Connection.class},
                new InvocationHandler() {
                    @Override
                    public Object invoke(Object proxy, Method method, Object[] args) throws Throwable {
                        if ("prepareStatement".equals(method.getName())) {
                            if (args != null && args.length == 1) {
                                singleArgumentCalled[0] = true;
                            }
                            throw new SQLException("prepare failed " + args.length);
                        }
                        return null;
                    }
                });
        try {
            NutDaoExecutor.prepareQueryStatement(connection, "SELECT 1", ResultSet.TYPE_SCROLL_INSENSITIVE);
            fail("Expected a SQLException");
        }
        catch (SQLException e) {
            assertTrue(e.getMessage().contains("prepare failed 3"));
            assertTrue(!singleArgumentCalled[0]);
        }
    }

    private static PreparedStatement preparedStatement() {
        return (PreparedStatement) Proxy.newProxyInstance(
                NutDaoExecutorTest.class.getClassLoader(),
                new Class<?>[]{PreparedStatement.class},
                new InvocationHandler() {
                    @Override
                    public Object invoke(Object proxy, Method method, Object[] args) throws Throwable {
                        return null;
                    }
                });
    }
}
