package org.nutz.dao.impl.jdbc.iotdb;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;

import java.io.PrintWriter;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.PreparedStatement;
import java.sql.SQLException;
import java.sql.Statement;
import java.sql.Timestamp;
import java.util.List;
import java.util.Properties;
import java.util.UUID;
import java.util.logging.Logger;

import javax.sql.DataSource;

import org.junit.Assume;
import org.junit.Before;
import org.junit.Test;
import org.nutz.dao.Cnd;
import org.nutz.dao.Sqls;
import org.nutz.dao.entity.Record;
import org.nutz.dao.entity.annotation.Column;
import org.nutz.dao.entity.annotation.Table;
import org.nutz.dao.impl.NutDao;
import org.nutz.dao.pager.Pager;
import org.nutz.dao.sql.Sql;

/**
 * Opt-in integration tests for the IoTDB dialect.
 *
 * <p>Set {@code IOTDB_IT_HOST} (and optionally {@code IOTDB_IT_PORT},
 * {@code IOTDB_IT_USERNAME} and {@code IOTDB_IT_PASSWORD}) to a disposable
 * IoTDB 2.0.x server, then run
 * {@code mvn -Piotdb-it -Dtest=IotdbDaoIT test}.</p>
 */
public class IotdbDaoIT {

    private static final long T0 = 1767225600000L;
    private static final long T1 = T0 + 60_000L;
    private static final long T2 = T1 + 60_000L;

    private String host;
    private int port;
    private String user;
    private String password;
    private String baseUrl;

    @Before
    public void setUpEnvironment() throws Exception {
        host = System.getenv("IOTDB_IT_HOST");
        Assume.assumeTrue("Set IOTDB_IT_HOST to run the IoTDB integration tests",
                          host != null && !host.trim().isEmpty());
        port = Integer.parseInt(env("IOTDB_IT_PORT", "6667"));
        user = env("IOTDB_IT_USERNAME", "root");
        password = System.getenv("IOTDB_IT_PASSWORD");
        if (password == null) {
            password = "root";
        }
        baseUrl = "jdbc:iotdb://" + host.trim() + ":" + port + "/";
        Class.forName("org.apache.iotdb.jdbc.IoTDBDriver");
    }

    @Test
    public void tableDaoUsesDetectedDialectAndJdbcFallback() throws Exception {
        String database = "nutz_it_" + suffix();
        String table = "nutz_it_reading";
        createTableDatabase(database);
        try {
            DriverDataSource dataSource = new DriverDataSource(
                    baseUrl + database + "?sql_dialect=table", user, password);
            try (Connection connection = dataSource.getConnection();
                 Statement statement = connection.createStatement()) {
                statement.execute("CREATE TABLE " + table
                                  + " (time TIMESTAMP TIME, device STRING TAG, temperature DOUBLE FIELD,"
                                  + " observed_at TIMESTAMP FIELD)");
                statement.execute("INSERT INTO " + table
                                  + " (time, device, temperature, observed_at) VALUES ("
                                  + T0 + ", 'd1', 10.5, NULL)");
                statement.execute("INSERT INTO " + table
                                  + " (time, device, temperature, observed_at) VALUES ("
                                  + T0 + ", 'd2', 20.5, 0)");
                statement.execute("INSERT INTO " + table
                                  + " (time, device, temperature, observed_at) VALUES ("
                                  + T1 + ", 'd1', 11.5, " + T1 + ")");
                statement.execute("INSERT INTO " + table
                                  + " (time, device, temperature, observed_at) VALUES ("
                                  + T2 + ", 'd2', 12.5, NULL)");
            }

            NutDao dao = new NutDao(dataSource);
            assertTrue(dao.getJdbcExpert() instanceof IotdbJdbcExpert);

            List<Reading> first = dao.query(Reading.class,
                                            Cnd.orderBy().asc("time").asc("device"),
                                            new Pager(1, 2));
            assertEquals(2, first.size());
            assertEquals("d1", first.get(0).getDevice());
            assertNull(first.get(0).getObservedAt());
            assertEquals("d2", first.get(1).getDevice());
            assertNotNull(first.get(1).getObservedAt());
            assertEquals(0L, first.get(1).getObservedAt().getTime());

            List<Reading> filtered = dao.query(
                    Reading.class,
                    Cnd.where("time", ">=", new Timestamp(T1))
                       .asc("time")
                       .asc("device"),
                    null);
            assertEquals(2, filtered.size());
            assertEquals(T1, filtered.get(0).getTime().getTime());

            Sql recordSql = Sqls.create("SELECT time, device, temperature, observed_at FROM " + table
                                        + " ORDER BY time, device");
            recordSql.setPager(new Pager(1, 2));
            recordSql.setCallback(Sqls.callback.records());
            dao.execute(recordSql);
            List<Record> records = recordSql.getList(Record.class);
            assertEquals(2, records.size());
            assertNull(records.get(0).get("observed_at"));
            assertNotNull(records.get(1).getTimestamp("observed_at"));

            Sql parameterSql = Sqls.create("SELECT device FROM " + table
                                           + " WHERE time >= @from ORDER BY time, device");
            parameterSql.params().set("from", new Timestamp(T1));
            parameterSql.setCallback(Sqls.callback.records());
            dao.execute(parameterSql);
            assertEquals(2, parameterSql.getList(Record.class).size());
        }
        finally {
            dropTableDatabase(database);
        }
    }

    @Test
    public void treeDaoSupportsSqlAndRejectsEntityMapping() throws Exception {
        String database = "root.nutz_tree_it_" + suffix();
        String device = database + ".device";
        createTreeDatabase(database);
        try {
            try (Connection connection = DriverManager.getConnection(baseUrl, user, password);
                 Statement statement = connection.createStatement()) {
                statement.execute("CREATE TIMESERIES " + device
                                  + ".s1 WITH DATATYPE=DOUBLE, ENCODING=PLAIN");
                statement.execute("CREATE TIMESERIES " + device
                                  + ".s2 WITH DATATYPE=DOUBLE, ENCODING=PLAIN");
            }
            try (Connection connection = DriverManager.getConnection(baseUrl, user, password);
                 PreparedStatement insert = connection.prepareStatement(
                         "INSERT INTO " + device + " (time, s1, s2) VALUES (?, ?, ?)")) {
                insertRow(insert, T0, 1.5D, 10D);
                insertRow(insert, T1, 2.5D, 20D);
                insertRow(insert, T2, 3.5D, 30D);
            }

            DriverDataSource dataSource = new DriverDataSource(baseUrl, user, password);
            NutDao dao = new NutDao(dataSource);
            assertTrue(dao.getJdbcExpert() instanceof IotdbJdbcExpert);

            Sql sql = Sqls.create("SELECT s1 AS s1, s2 AS s2 FROM " + device + " ORDER BY time");
            sql.setPager(new Pager(2, 2));
            sql.setCallback(Sqls.callback.records());
            dao.execute(sql);
            List<Record> rows = sql.getList(Record.class);
            assertEquals(1, rows.size());
            assertEquals(3.5D, rows.get(0).getDouble("s1"), 0D);

            Sql parameterSql = Sqls.create("SELECT s1 AS s1 FROM " + device
                                           + " WHERE time >= @from ORDER BY time");
            parameterSql.params().set("from", new Timestamp(T1));
            parameterSql.setCallback(Sqls.callback.records());
            dao.execute(parameterSql);
            assertEquals(2, parameterSql.getList(Record.class).size());

            try {
                dao.query(TreeReading.class, null, null);
                fail("Tree-model entity mapping must be rejected");
            }
            catch (UnsupportedOperationException e) {
                assertTrue(e.getMessage().contains("Tree model"));
            }
        }
        finally {
            dropTreeDatabase(database);
        }
    }

    private static void insertRow(PreparedStatement insert, long time, double s1, double s2)
            throws SQLException {
        insert.setTimestamp(1, new Timestamp(time));
        insert.setDouble(2, s1);
        insert.setDouble(3, s2);
        insert.executeUpdate();
    }

    private void createTableDatabase(String database) throws SQLException {
        try (Connection connection = DriverManager.getConnection(baseUrl, tableProperties());
             Statement statement = connection.createStatement()) {
            statement.execute("CREATE DATABASE " + database);
        }
    }

    private void dropTableDatabase(String database) throws SQLException {
        try (Connection connection = DriverManager.getConnection(baseUrl, tableProperties());
             Statement statement = connection.createStatement()) {
            statement.execute("DROP DATABASE " + database);
        }
    }

    private void createTreeDatabase(String database) throws SQLException {
        try (Connection connection = DriverManager.getConnection(baseUrl, user, password);
             Statement statement = connection.createStatement()) {
            statement.execute("CREATE DATABASE " + database);
        }
    }

    private void dropTreeDatabase(String database) throws SQLException {
        try (Connection connection = DriverManager.getConnection(baseUrl, user, password);
             Statement statement = connection.createStatement()) {
            statement.execute("DROP DATABASE " + database);
        }
    }

    private Properties tableProperties() {
        Properties properties = new Properties();
        properties.setProperty("user", user);
        properties.setProperty("password", password);
        properties.setProperty("sql_dialect", "table");
        return properties;
    }

    private static String suffix() {
        return UUID.randomUUID().toString().replace("-", "").substring(0, 8);
    }

    private static String env(String name, String defaultValue) {
        String value = System.getenv(name);
        return value == null || value.trim().isEmpty() ? defaultValue : value.trim();
    }

    @Table("nutz_it_reading")
    public static class Reading {

        @Column("time")
        private Timestamp time;

        @Column("device")
        private String device;

        @Column("temperature")
        private Double temperature;

        @Column("observed_at")
        private Timestamp observedAt;

        public Timestamp getTime() {
            return time;
        }

        public void setTime(Timestamp time) {
            this.time = time;
        }

        public String getDevice() {
            return device;
        }

        public void setDevice(String device) {
            this.device = device;
        }

        public Double getTemperature() {
            return temperature;
        }

        public void setTemperature(Double temperature) {
            this.temperature = temperature;
        }

        public Timestamp getObservedAt() {
            return observedAt;
        }

        public void setObservedAt(Timestamp observedAt) {
            this.observedAt = observedAt;
        }
    }

    @Table("root.nutz_it_unused")
    public static class TreeReading {

        @Column("s1")
        private Double s1;

        public Double getS1() {
            return s1;
        }

        public void setS1(Double s1) {
            this.s1 = s1;
        }
    }

    private static final class DriverDataSource implements DataSource {

        private final String url;
        private final String user;
        private final String password;

        private DriverDataSource(String url, String user, String password) {
            this.url = url;
            this.user = user;
            this.password = password;
        }

        @Override
        public Connection getConnection() throws SQLException {
            return DriverManager.getConnection(url, user, password);
        }

        @Override
        public Connection getConnection(String username, String password) throws SQLException {
            return DriverManager.getConnection(url, username, password);
        }

        @Override
        public PrintWriter getLogWriter() {
            return null;
        }

        @Override
        public void setLogWriter(PrintWriter out) {
        }

        @Override
        public void setLoginTimeout(int seconds) {
        }

        @Override
        public int getLoginTimeout() {
            return 0;
        }

        @Override
        public Logger getParentLogger() {
            return null;
        }

        @Override
        public <T> T unwrap(Class<T> iface) throws SQLException {
            throw new SQLException("unwrap is not supported");
        }

        @Override
        public boolean isWrapperFor(Class<?> iface) {
            return false;
        }
    }
}
