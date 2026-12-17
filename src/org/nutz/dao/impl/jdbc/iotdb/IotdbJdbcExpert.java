package org.nutz.dao.impl.jdbc.iotdb;

import java.sql.Connection;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.util.Calendar;
import java.util.Locale;
import java.util.List;

import org.nutz.dao.DB;
import org.nutz.dao.Dao;
import org.nutz.dao.entity.Entity;
import org.nutz.dao.entity.EntityIndex;
import org.nutz.dao.entity.LinkField;
import org.nutz.dao.entity.MappingField;
import org.nutz.dao.impl.jdbc.AbstractJdbcExpert;
import org.nutz.dao.jdbc.JdbcExpertConfigFile;
import org.nutz.dao.jdbc.ValueAdaptor;
import org.nutz.dao.pager.Pager;
import org.nutz.dao.sql.PItem;
import org.nutz.dao.sql.Pojo;
import org.nutz.dao.sql.Sql;
import org.nutz.dao.util.Pojos;
import org.nutz.lang.Mirror;

/**
 * JDBC dialect for Apache IoTDB.
 *
 * <p>The Table and Tree models both report the JDBC product name "IoTDB".
 * The active model is detected from the connection in
 * {@link #checkDataSource(Connection)} before entities or queries are used.
 * Table-model connections support Nutz entity mapping; Tree-model entity
 * mapping is rejected. Native SQL and Record queries are supported for both
 * models.</p>
 */
public class IotdbJdbcExpert extends AbstractJdbcExpert {

    private enum Model {
        TABLE,
        TREE
    }

    private volatile Model model = Model.TABLE;

    public IotdbJdbcExpert(JdbcExpertConfigFile conf) {
        super(conf);
    }

    @Override
    public String getDatabaseType() {
        return DB.IOTDB.name();
    }

    @Override
    public void checkDataSource(Connection conn) throws SQLException {
        try {
            conn.getSchema();
            model = Model.TABLE;
        }
        catch (SQLException e) {
            // IoTDB Tree-model connections do not implement getSchema().
            model = Model.TREE;
        }
    }

    @Override
    public ValueAdaptor getAdaptor(MappingField ef) {
        if (model == Model.TREE && ef != null && ef.getEntity() != null) {
            throw entityMappingUnsupported();
        }
        ValueAdaptor adaptor = super.getAdaptor(ef);
        return isTemporal(ef.getMirror()) ? new NullSafeTimestampValueAdaptor(adaptor) : adaptor;
    }

    @Override
    public void formatQuery(Pojo pojo) {
        if (model == Model.TREE && pojo.getEntity() != null) {
            throw entityMappingUnsupported();
        }
        Pager pager = pojo.getContext().getPager();
        if (null != pager && pager.getPageNumber() > 0) {
            pojo.append(Pojos.Items.wrapf(" LIMIT %d OFFSET %d",
                                          pager.getPageSize(),
                                          pager.getOffset()));
        }
    }

    @Override
    public void formatQuery(Sql sql) {
        if (model == Model.TREE && sql.getEntity() != null) {
            throw entityMappingUnsupported();
        }
        Pager pager = sql.getContext().getPager();
        if (null != pager && pager.getPageNumber() > 0) {
            sql.setSourceSql(sql.getSourceSql()
                             + String.format(Locale.ROOT,
                                             " LIMIT %d OFFSET %d",
                                             pager.getPageSize(),
                                             pager.getOffset()));
        }
    }

    @Override
    public String wrapKeyword(String columnName, boolean force) {
        if (model == Model.TREE) {
            // Quoted identifiers are not accepted by the tested Tree-model
            // SQL parser for device paths and measurements.
            return null;
        }
        if (force || (keywords != null && keywords.contains(columnName.toUpperCase(Locale.ROOT)))) {
            return "\"" + columnName.replace("\"", "\"\"") + "\"";
        }
        return null;
    }

    @Override
    public boolean isSupportAutoIncrement() {
        return false;
    }

    @Override
    public boolean isSupportGeneratedKeys() {
        return false;
    }

    @Override
    public boolean addColumnNeedColumn() {
        return false;
    }

    @Override
    public boolean supportTimestampDefault() {
        return false;
    }

    @Override
    public boolean createEntity(Dao dao, Entity<?> en) {
        throw unsupported("schema creation");
    }

    @Override
    public boolean dropEntity(Dao dao, Entity<?> en) {
        throw unsupported("schema removal");
    }

    @Override
    public Sql createIndexSql(Entity<?> en, EntityIndex index) {
        throw unsupported("index creation");
    }

    @Override
    public Sql createAddColumnSql(Entity<?> en, MappingField mf) {
        throw unsupported("column addition");
    }

    @Override
    public void createRelation(Dao dao, Entity<?> en) {
        throw unsupported("link tables");
    }

    @Override
    public void dropRelation(Dao dao, Entity<?> en) {
        throw unsupported("link tables");
    }

    @Override
    public List<String> getIndexNames(Entity<?> en, Connection conn) throws SQLException {
        throw unsupported("index inspection");
    }

    @Override
    public PItem formatLeftJoinLink(Object obj, LinkField lnk, Entity<?> en) {
        throw unsupported("join queries");
    }

    private static UnsupportedOperationException unsupported(String feature) {
        return new UnsupportedOperationException("IoTDB does not support " + feature + ".");
    }

    private static UnsupportedOperationException entityMappingUnsupported() {
        return new UnsupportedOperationException(
                "IoTDB Tree model supports native SQL and Record queries only; "
                + "Nutz entity mapping is not supported. Use the Table model for entity queries.");
    }

    private static boolean isTemporal(Mirror<?> mirror) {
        if (mirror == null) {
            return false;
        }
        return mirror.isOf(Timestamp.class)
               || mirror.isOf(java.util.Date.class)
               || mirror.isOf(Calendar.class)
               || mirror.isOf(java.sql.Date.class)
               || mirror.isOf(java.sql.Time.class)
               || mirror.isLocalDateLike()
               || mirror.isLocalDateTimeLike();
    }

    private static final class NullSafeTimestampValueAdaptor implements ValueAdaptor {

        private final ValueAdaptor delegate;

        private NullSafeTimestampValueAdaptor(ValueAdaptor delegate) {
            this.delegate = delegate;
        }

        @Override
        public Object get(ResultSet rs, String colName) throws SQLException {
            Object value = delegate.get(rs, colName);
            return rs.wasNull() ? null : value;
        }

        @Override
        public void set(java.sql.PreparedStatement stat, Object obj, int index) throws SQLException {
            delegate.set(stat, obj, index);
        }
    }
}
