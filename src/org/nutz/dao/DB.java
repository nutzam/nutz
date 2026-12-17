package org.nutz.dao;

/**
 * 列出了 Nutz.Dao 支持的数据库类型
 * 
 * @author zozoh(zozohtnt@gmail.com)
 */
public enum DB {

    /**
     * IBM DB2
     */
    DB2,
    /**
     * Postgresql
     */
    PSQL,
    /**
     * Oracle
     */
    ORACLE,
    /**
     * MS-SqlServer
     */
    SQLSERVER,
    /**
     * MySql
     */
    MYSQL,
    /**
     * H2Database
     */
    H2,
    /**
     * SQLITE
     */
    SQLITE,
    /**
     * 
     */
    HSQL,
    /**
     * 
     */
    DERBY,
    /**
     * 
     */
    GBASE,
    /**
     * 
     */
    SYBASE,
    /**
     * DM
     */
    DM,
    /**
     * DM_MYSQL
     */
    DM_MYSQL,
    /**
     * YashanDB
     */
    YASHAN,
    /**
     * TDengine
     */
    TDENGINE,
    /**
     * Kingbase
     */
    KINGBASE,
    /**
     * Apache IoTDB
     */
    IOTDB,
    /**
     * 其他数据库
     */
    OTHER

}
