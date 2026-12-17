package org.nutz.dao.impl.jdbc.iotdb;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;

import java.lang.reflect.InvocationHandler;
import java.lang.reflect.Method;
import java.lang.reflect.Proxy;
import java.sql.Connection;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.util.Arrays;
import java.util.HashSet;

import org.junit.Test;
import org.nutz.dao.DB;
import org.nutz.dao.DatabaseMeta;
import org.nutz.dao.Sqls;
import org.nutz.dao.entity.Entity;
import org.nutz.dao.entity.annotation.ColType;
import org.nutz.dao.impl.entity.field.NutMappingField;
import org.nutz.dao.jdbc.Jdbcs;
import org.nutz.dao.jdbc.ValueAdaptor;
import org.nutz.dao.pager.Pager;
import org.nutz.dao.sql.Pojo;
import org.nutz.dao.sql.Sql;
import org.nutz.dao.sql.SqlType;
import org.nutz.dao.util.Pojos;

public class IotdbJdbcExpertTest {

    @Test
    public void tableAndTreeModelsUseLimitOffset() throws Exception {
        IotdbJdbcExpert table = new IotdbJdbcExpert(Jdbcs.getConf());
        table.checkDataSource(connection(false));

        Sql sql = Sqls.create("SELECT time, device FROM reading ORDER BY time, device");
        sql.setPager(new Pager(3, 2));
        table.formatQuery(sql);
        assertEquals("SELECT time, device FROM reading ORDER BY time, device LIMIT 2 OFFSET 4",
                     sql.getSourceSql());

        Pojo pojo = table.createPojo(SqlType.SELECT);
        pojo.append(Pojos.Items.wrap("time FROM reading"));
        pojo.setPager(new Pager(2, 3));
        table.formatQuery(pojo);
        assertEquals("SELECT time FROM reading LIMIT 3 OFFSET 3",
                     pojo.toPreparedStatement().replaceAll("\\s+", " ").trim());

        IotdbJdbcExpert tree = new IotdbJdbcExpert(Jdbcs.getConf());
        tree.checkDataSource(connection(true));
        Sql treeSql = Sqls.create("SELECT s1 AS s1 FROM root.test.d1 ORDER BY time");
        treeSql.setPager(new Pager(3, 2));
        tree.formatQuery(treeSql);
        assertEquals("SELECT s1 AS s1 FROM root.test.d1 ORDER BY time LIMIT 2 OFFSET 4",
                     treeSql.getSourceSql());
    }

    @Test
    public void keywordsFollowDetectedModel() throws Exception {
        IotdbJdbcExpert table = new IotdbJdbcExpert(Jdbcs.getConf());
        table.checkDataSource(connection(false));
        table.setKeywords(new HashSet<String>(Arrays.asList("TIME")));
        assertEquals("\"time\"", table.wrapKeyword("time", true));

        IotdbJdbcExpert tree = new IotdbJdbcExpert(Jdbcs.getConf());
        tree.checkDataSource(connection(true));
        tree.setKeywords(new HashSet<String>(Arrays.asList("TIME")));
        assertNull(tree.wrapKeyword("time", true));
    }

    @Test
    public void treeEntityQueriesAreRejected() throws Exception {
        IotdbJdbcExpert tree = new IotdbJdbcExpert(Jdbcs.getConf());
        tree.checkDataSource(connection(true));

        Pojo pojo = tree.createPojo(SqlType.SELECT);
        pojo.append(Pojos.Items.wrap("* FROM root.test.d1"));
        pojo.setEntity(entity());
        try {
            tree.formatQuery(pojo);
            fail("Tree-model entity query must be rejected");
        }
        catch (UnsupportedOperationException e) {
            assertTrue(e.getMessage().contains("Tree model"));
        }

        Sql sql = Sqls.create("SELECT s1 FROM root.test.d1");
        sql.setEntity(entity());
        try {
            tree.formatQuery(sql);
            fail("Tree-model SQL with entity mapping must be rejected");
        }
        catch (UnsupportedOperationException e) {
            assertTrue(e.getMessage().contains("Tree model"));
        }

        NutMappingField field = new NutMappingField(entity());
        field.setType(String.class);
        field.setColumnName("s1");
        try {
            tree.getAdaptor(field);
            fail("Tree-model entity fields must be rejected");
        }
        catch (UnsupportedOperationException e) {
            assertTrue(e.getMessage().contains("Tree model"));
        }
    }

    @Test
    public void treeSqlParametersKeepDefaultAdaptors() throws Exception {
        IotdbJdbcExpert tree = new IotdbJdbcExpert(Jdbcs.getConf());
        tree.checkDataSource(connection(true));
        NutMappingField field = new NutMappingField();
        field.setType(Timestamp.class);
        field.setColumnType(ColType.TIMESTAMP);
        field.setColumnName("time");
        ValueAdaptor adaptor = tree.getAdaptor(field);
        assertNotNull(adaptor);
    }

    @Test
    public void nullableTimestampPreservesNullAndEpochZero() throws Exception {
        IotdbJdbcExpert table = new IotdbJdbcExpert(Jdbcs.getConf());
        table.checkDataSource(connection(false));
        NutMappingField field = new NutMappingField();
        field.setType(Timestamp.class);
        field.setColumnType(ColType.TIMESTAMP);
        field.setColumnName("ts");

        ValueAdaptor adaptor = table.getAdaptor(field);
        assertNull(adaptor.get(resultSet(true), "ts"));
        Object epoch = adaptor.get(resultSet(false), "ts");
        assertNotNull(epoch);
        assertEquals(0L, ((Timestamp) epoch).getTime());
    }

    @Test
    public void databaseMetaRecognizesIotdb() {
        DatabaseMeta meta = new DatabaseMeta();
        meta.setProductName("IoTDB");
        assertEquals(DB.IOTDB, meta.getType());
        assertTrue(meta.isIotdb());
        assertEquals(DB.IOTDB.name(), new IotdbJdbcExpert(Jdbcs.getConf()).getDatabaseType());
        assertTrue(Jdbcs.getExpert("IoTDB", "2.0.10") instanceof IotdbJdbcExpert);
    }

    private static Connection connection(final boolean tree) {
        return (Connection) Proxy.newProxyInstance(IotdbJdbcExpertTest.class.getClassLoader(),
                                                   new Class<?>[]{Connection.class},
                                                   new InvocationHandler() {
            @Override
            public Object invoke(Object proxy, Method method, Object[] args) throws Throwable {
                if ("getSchema".equals(method.getName())) {
                    if (tree) {
                        throw new SQLException("Does not support getSchema");
                    }
                    return "nutz";
                }
                return defaultValue(method.getReturnType());
            }
        });
    }

    private static ResultSet resultSet(final boolean nullValue) {
        return (ResultSet) Proxy.newProxyInstance(IotdbJdbcExpertTest.class.getClassLoader(),
                                                  new Class<?>[]{ResultSet.class},
                                                  new InvocationHandler() {
            @Override
            public Object invoke(Object proxy, Method method, Object[] args) throws Throwable {
                if ("getTimestamp".equals(method.getName())) {
                    return new Timestamp(0L);
                }
                if ("wasNull".equals(method.getName())) {
                    return nullValue;
                }
                return defaultValue(method.getReturnType());
            }
        });
    }

    private static Entity<?> entity() {
        return (Entity<?>) Proxy.newProxyInstance(IotdbJdbcExpertTest.class.getClassLoader(),
                                                  new Class<?>[]{Entity.class},
                                                  new InvocationHandler() {
            @Override
            public Object invoke(Object proxy, Method method, Object[] args) throws Throwable {
                return defaultValue(method.getReturnType());
            }
        });
    }

    private static Object defaultValue(Class<?> type) {
        if (!type.isPrimitive()) {
            return null;
        }
        if (type == boolean.class) {
            return false;
        }
        if (type == char.class) {
            return '\0';
        }
        if (type == byte.class) {
            return (byte) 0;
        }
        if (type == short.class) {
            return (short) 0;
        }
        if (type == int.class) {
            return 0;
        }
        if (type == long.class) {
            return 0L;
        }
        if (type == float.class) {
            return 0F;
        }
        if (type == double.class) {
            return 0D;
        }
        return null;
    }
}
