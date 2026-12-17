package org.nutz.dao.test.entity;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;

import java.lang.reflect.InvocationHandler;
import java.lang.reflect.Method;
import java.lang.reflect.Proxy;
import java.sql.ResultSet;
import java.sql.ResultSetMetaData;
import java.sql.Timestamp;
import java.sql.Types;

import org.junit.Test;
import org.nutz.dao.entity.Record;

public class RecordTimestampTest {

    @Test
    public void sqlNullTimestampStaysNull() throws Exception {
        Record record = Record.create(resultSet(true));
        assertNull(record.get("ts"));
    }

    @Test
    public void epochZeroTimestampStaysNonNull() throws Exception {
        Record record = Record.create(resultSet(false));
        Timestamp timestamp = record.getTimestamp("ts");
        assertNotNull(timestamp);
        assertEquals(0L, timestamp.getTime());
    }

    private static ResultSet resultSet(final boolean nullValue) {
        final ResultSetMetaData meta = (ResultSetMetaData) Proxy.newProxyInstance(
                RecordTimestampTest.class.getClassLoader(),
                new Class<?>[]{ResultSetMetaData.class},
                new InvocationHandler() {
                    @Override
                    public Object invoke(Object proxy, Method method, Object[] args) throws Throwable {
                        if ("getColumnCount".equals(method.getName())) {
                            return 1;
                        }
                        if ("getColumnLabel".equals(method.getName())
                                || "getColumnName".equals(method.getName())) {
                            return "ts";
                        }
                        if ("getColumnType".equals(method.getName())) {
                            return Types.TIMESTAMP;
                        }
                        return null;
                    }
                });
        return (ResultSet) Proxy.newProxyInstance(
                RecordTimestampTest.class.getClassLoader(),
                new Class<?>[]{ResultSet.class},
                new InvocationHandler() {
                    @Override
                    public Object invoke(Object proxy, Method method, Object[] args) throws Throwable {
                        if ("getMetaData".equals(method.getName())) {
                            return meta;
                        }
                        if ("getTimestamp".equals(method.getName())) {
                            return new Timestamp(0L);
                        }
                        if ("wasNull".equals(method.getName())) {
                            return nullValue;
                        }
                        return null;
                    }
                });
    }
}
