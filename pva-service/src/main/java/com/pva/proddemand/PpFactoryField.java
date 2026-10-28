package com.pva.proddemand;

import org.springframework.jdbc.core.JdbcTemplate;

import java.math.BigDecimal;

/** 厂区（BatchQty）：文字存取；1000 与 1000-XJY 在公式里视为同一基准厂。 */
final class PpFactoryField {

    private PpFactoryField() {
    }

    static void ensureTextColumns(JdbcTemplate jdbc) {
        if (jdbc == null) {
            return;
        }
        alterIfDecimal(jdbc, "PP_ProdDetail");
        alterIfDecimal(jdbc, "PP_Yield");
        alterIfDecimal(jdbc, "PP_BetaRamp");
    }

    private static void alterIfDecimal(JdbcTemplate jdbc, String table) {
        jdbc.execute(
                "DECLARE @obj int = OBJECT_ID(N'dbo." + table + "');"
                        + "IF @obj IS NULL RETURN;"
                        + "IF NOT EXISTS (SELECT 1 FROM sys.columns c JOIN sys.types t ON c.user_type_id=t.user_type_id "
                        + "WHERE c.object_id=@obj AND c.name=N'BatchQty' AND t.name=N'decimal') RETURN;"
                        + "DECLARE @schema sysname = OBJECT_SCHEMA_NAME(@obj);"
                        + "DECLARE @t sysname = OBJECT_NAME(@obj);"
                        + "DECLARE @drop nvarchar(max) = N'';"
                        + "DECLARE @create nvarchar(max) = N'';"
                        + "DECLARE @name sysname, @unique bit, @clustered bit, @filter nvarchar(max), @idx int;"
                        + "DECLARE @keys nvarchar(max); DECLARE @incs nvarchar(max);"
                        + "DECLARE cur CURSOR LOCAL FAST_FORWARD FOR "
                        + "SELECT i.index_id, i.name, i.is_unique, CASE WHEN i.type=1 THEN 1 ELSE 0 END, i.filter_definition "
                        + "FROM sys.indexes i WHERE i.object_id=@obj AND i.is_primary_key=0 AND i.is_hypothetical=0 AND i.type>0 "
                        + "AND EXISTS (SELECT 1 FROM sys.index_columns ic "
                        + "JOIN sys.columns c ON c.object_id=ic.object_id AND c.column_id=ic.column_id "
                        + "WHERE ic.object_id=i.object_id AND ic.index_id=i.index_id AND c.name=N'BatchQty');"
                        + "OPEN cur; FETCH NEXT FROM cur INTO @idx, @name, @unique, @clustered, @filter;"
                        + "WHILE @@FETCH_STATUS=0 BEGIN "
                        + "SELECT @keys = STUFF((SELECT N',' + QUOTENAME(c.name) + CASE WHEN ic.is_descending_key=1 THEN N' DESC' ELSE N'' END "
                        + "FROM sys.index_columns ic JOIN sys.columns c ON c.object_id=ic.object_id AND c.column_id=ic.column_id "
                        + "WHERE ic.object_id=@obj AND ic.index_id=@idx AND ic.is_included_column=0 ORDER BY ic.key_ordinal "
                        + "FOR XML PATH(''), TYPE).value('.','nvarchar(max)'),1,1,N'');"
                        + "SELECT @incs = STUFF((SELECT N',' + QUOTENAME(c.name) "
                        + "FROM sys.index_columns ic JOIN sys.columns c ON c.object_id=ic.object_id AND c.column_id=ic.column_id "
                        + "WHERE ic.object_id=@obj AND ic.index_id=@idx AND ic.is_included_column=1 ORDER BY ic.index_column_id "
                        + "FOR XML PATH(''), TYPE).value('.','nvarchar(max)'),1,1,N'');"
                        + "SET @drop = @drop + N'DROP INDEX ' + QUOTENAME(@name) + N' ON ' + QUOTENAME(@schema) + N'.' + QUOTENAME(@t) + N';';"
                        + "SET @create = @create + N'CREATE ' + CASE WHEN @unique=1 THEN N'UNIQUE ' ELSE N'' END "
                        + "+ CASE WHEN @clustered=1 THEN N'CLUSTERED ' ELSE N'NONCLUSTERED ' END + N'INDEX ' + QUOTENAME(@name) "
                        + "+ N' ON ' + QUOTENAME(@schema) + N'.' + QUOTENAME(@t) + N'(' + @keys + N')' "
                        + "+ CASE WHEN @incs IS NULL OR @incs=N'' THEN N'' ELSE N' INCLUDE (' + @incs + N')' END "
                        + "+ CASE WHEN @filter IS NULL THEN N'' ELSE N' WHERE ' + @filter END + N';';"
                        + "FETCH NEXT FROM cur INTO @idx, @name, @unique, @clustered, @filter; END "
                        + "CLOSE cur; DEALLOCATE cur;"
                        + "DECLARE @stats nvarchar(max) = N'';"
                        + "SELECT @stats = @stats + N'DROP STATISTICS ' + QUOTENAME(@schema) + N'.' + QUOTENAME(@t) + N'.' + QUOTENAME(s.name) + N';' "
                        + "FROM sys.stats s JOIN sys.stats_columns sc ON sc.object_id=s.object_id AND sc.stats_id=s.stats_id "
                        + "JOIN sys.columns c ON c.object_id=sc.object_id AND c.column_id=sc.column_id "
                        + "WHERE s.object_id=@obj AND c.name=N'BatchQty' AND s.user_created=1 "
                        + "AND NOT EXISTS (SELECT 1 FROM sys.indexes i WHERE i.object_id=s.object_id AND i.name=s.name);"
                        + "IF @drop <> N'' EXEC sp_executesql @drop;"
                        + "IF @stats <> N'' EXEC sp_executesql @stats;"
                        + "DECLARE @alter nvarchar(max) = N'ALTER TABLE ' + QUOTENAME(@schema) + N'.' + QUOTENAME(@t) "
                        + "+ N' ALTER COLUMN BatchQty NVARCHAR(40) NULL';"
                        + "EXEC sp_executesql @alter;"
                        + "IF @create <> N'' EXEC sp_executesql @create;");
    }

    static String label(Object batch) {
        if (batch == null) {
            return "";
        }
        if (batch instanceof BigDecimal) {
            return ((BigDecimal) batch).stripTrailingZeros().toPlainString();
        }
        String raw = String.valueOf(batch).trim();
        if (raw.isEmpty()) {
            return "";
        }
        try {
            return new BigDecimal(raw).stripTrailingZeros().toPlainString();
        } catch (NumberFormatException ex) {
            return raw;
        }
    }

    static String factoryKey(Object batch) {
        return label(batch);
    }

    static boolean isBaselineFactory(String factory) {
        if (factory == null || factory.isEmpty()) {
            return false;
        }
        String f = factory.trim();
        if ("1000".equals(f)) {
            return true;
        }
        return f.equalsIgnoreCase("1000-XJY");
    }

    static String excelText(Object batch) {
        return label(batch);
    }
}
