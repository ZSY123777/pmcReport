package com.poi.config;

import com.poi.entity.ExcelFile;
import lombok.extern.slf4j.Slf4j;
import org.apache.ibatis.executor.Executor;
import org.apache.ibatis.mapping.MappedStatement;
import org.apache.ibatis.mapping.SqlCommandType;
import org.apache.ibatis.plugin.Interceptor;
import org.apache.ibatis.plugin.Intercepts;
import org.apache.ibatis.plugin.Invocation;
import org.apache.ibatis.plugin.Plugin;
import org.apache.ibatis.plugin.Signature;
import org.springframework.stereotype.Component;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.SQLException;
import java.util.Map;
import java.util.Properties;

/**
 * excel_files 的插入/更新不写 file_data。二进制在同一条连接上写入 excel_file_data，按主表 id 对应。
 */
@Slf4j
@Component
@Intercepts({
        @Signature(type = Executor.class, method = "update", args = {MappedStatement.class, Object.class})
})
public class ExcelFileBlobInterceptor implements Interceptor {

    private static final String MAPPER = "com.poi.mapper.ExcelFileMapper.";

    private static final String UPSERT = "MERGE dbo.excel_file_data AS t "
            + "USING (SELECT ? AS file_id) AS s ON t.file_id = s.file_id "
            + "WHEN MATCHED THEN UPDATE SET file_data = ? "
            + "WHEN NOT MATCHED THEN INSERT (file_id, file_data) VALUES (?, ?);";

    @Override
    public Object intercept(Invocation invocation) throws Throwable {
        MappedStatement statement = (MappedStatement) invocation.getArgs()[0];
        ExcelFile file = excelFile(statement, invocation.getArgs()[1]);
        byte[] bytes = file == null ? null : file.getFileData();
        if (bytes == null) {
            return invocation.proceed();
        }

        Executor executor = (Executor) invocation.getTarget();
        Connection conn = executor.getTransaction().getConnection();
        boolean ownTx = conn.getAutoCommit();
        if (ownTx) {
            conn.setAutoCommit(false);
        }
        try {
            Object result = invocation.proceed();
            if (file.getId() == null) {
                throw new SQLException("excel_files 已写入但没有主键，文件内容无法进入 excel_file_data");
            }
            upsert(conn, file.getId(), bytes);
            if (ownTx) {
                conn.commit();
            }
            return result;
        } catch (Exception ex) {
            if (ownTx) {
                conn.rollback();
            }
            throw ex;
        } finally {
            if (ownTx) {
                conn.setAutoCommit(true);
            }
        }
    }

    private static ExcelFile excelFile(MappedStatement statement, Object param) {
        if (statement == null || statement.getId() == null || !statement.getId().startsWith(MAPPER)) {
            return null;
        }
        SqlCommandType type = statement.getSqlCommandType();
        if (type != SqlCommandType.INSERT && type != SqlCommandType.UPDATE) {
            return null;
        }
        if (param instanceof ExcelFile) {
            return (ExcelFile) param;
        }
        if (param instanceof Map) {
            for (Object value : ((Map<?, ?>) param).values()) {
                if (value instanceof ExcelFile) {
                    return (ExcelFile) value;
                }
            }
        }
        return null;
    }

    private static void upsert(Connection conn, int id, byte[] bytes) throws SQLException {
        try (PreparedStatement ps = conn.prepareStatement(UPSERT)) {
            ps.setInt(1, id);
            ps.setBytes(2, bytes);
            ps.setInt(3, id);
            ps.setBytes(4, bytes);
            ps.executeUpdate();
        }
    }

    @Override
    public Object plugin(Object target) {
        return Plugin.wrap(target, this);
    }

    @Override
    public void setProperties(Properties properties) {
    }
}
