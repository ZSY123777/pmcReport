package com.pva.proddemand;

import org.springframework.jdbc.core.JdbcTemplate;

import java.sql.Timestamp;
import java.time.Instant;

/** 将某一 VersionNo 的三表数据克隆到新 VersionNo（整版替换目标版）。 */
public final class PpVersionCloner {

    private PpVersionCloner() {
    }

    public static void cloneVersion(JdbcTemplate jdbc, String uploadUser, String sourceVersion, String targetVersion,
                                    long importBatchId, Instant uploadTime) {
        if (jdbc == null || uploadUser == null || uploadUser.trim().isEmpty()) {
            throw new IllegalArgumentException("缺少 UploadUser");
        }
        if (sourceVersion == null || sourceVersion.trim().isEmpty()
                || targetVersion == null || targetVersion.trim().isEmpty()) {
            throw new IllegalArgumentException("缺少版本号");
        }
        String user = uploadUser.trim();
        String src = sourceVersion.trim();
        String tgt = targetVersion.trim();
        PpDetailNotes.ensureColumn(jdbc);
        Timestamp touch = Timestamp.from(uploadTime == null ? Instant.now() : uploadTime);
        if (src.equals(tgt)) {
            overwriteSameVersion(jdbc, user, src, importBatchId, touch);
            return;
        }
        purgeVersion(jdbc, tgt);
        cloneTable(jdbc, "PP_BetaRamp", user, src, tgt, importBatchId, touch, false);
        cloneTable(jdbc, "PP_Yield", user, src, tgt, importBatchId, touch, true);
        cloneTable(jdbc, "PP_ProdDetail", user, src, tgt, importBatchId, touch, true);
    }

    /** 同 VersionNo：经临时版整表替换，刷新 UploadTime/批次，数据与源版一致。 */
    private static void overwriteSameVersion(JdbcTemplate jdbc, String user, String version, long importBatchId,
                                           Timestamp touch) {
        String staging = version + "__WKS";
        purgeVersion(jdbc, staging);
        cloneTable(jdbc, "PP_BetaRamp", user, version, staging, importBatchId, touch, false);
        cloneTable(jdbc, "PP_Yield", user, version, staging, importBatchId, touch, true);
        cloneTable(jdbc, "PP_ProdDetail", user, version, staging, importBatchId, touch, true);
        purgeVersion(jdbc, version);
        cloneTable(jdbc, "PP_BetaRamp", user, staging, version, importBatchId, touch, false);
        cloneTable(jdbc, "PP_Yield", user, staging, version, importBatchId, touch, true);
        cloneTable(jdbc, "PP_ProdDetail", user, staging, version, importBatchId, touch, true);
        purgeVersion(jdbc, staging);
    }

    private static void purgeVersion(JdbcTemplate jdbc, String versionNo) {
        jdbc.update("DELETE FROM dbo.PP_BetaRamp WHERE VersionNo=?", versionNo);
        jdbc.update("DELETE FROM dbo.PP_Yield WHERE VersionNo=?", versionNo);
        jdbc.update("DELETE FROM dbo.PP_ProdDetail WHERE VersionNo=?", versionNo);
    }

    private static void cloneTable(JdbcTemplate jdbc, String table, String user, String src, String tgt,
                                   long batchId, Timestamp touch, boolean clearSubmit) {
        String submitCols = clearSubmit ? ", SubmitBy, SubmitTime" : "";
        String submitSelect = clearSubmit ? ", NULL, NULL" : "";
        if ("PP_BetaRamp".equals(table)) {
            jdbc.update(
                    "INSERT INTO dbo.PP_BetaRamp (VersionNo, UploadUser, UploadTime, ImportBatchId, ProjectType, "
                            + "RowNo, Item, ItemSort, PC, ProductFamily, PM, ProjectName, ProjectCode, BatchQty, "
                            + "LineType, ProcessStage, ProcessSub, PeriodColNo, PeriodKind, PeriodLabel, PeriodDate, "
                            + "QtyValue) "
                            + "SELECT ?, UploadUser, ?, ?, ProjectType, RowNo, Item, ItemSort, PC, ProductFamily, "
                            + "PM, ProjectName, ProjectCode, BatchQty, LineType, ProcessStage, ProcessSub, "
                            + "PeriodColNo, PeriodKind, PeriodLabel, PeriodDate, QtyValue "
                            + "FROM dbo.PP_BetaRamp WHERE UploadUser=? AND VersionNo=?",
                    tgt, touch, batchId, user, src);
            return;
        }
        if ("PP_Yield".equals(table)) {
            jdbc.update(
                    "INSERT INTO dbo.PP_Yield (VersionNo, UploadUser, UploadTime, ImportBatchId, RowNo, JoinColA, "
                            + "JoinColB, JoinColC, JoinColD, PC, ProductFamily, PM, ProjectName, ProjectCode, "
                            + "BatchQty, LineType, ProcessStage, ProcessSub, Item, PeriodColNo, PeriodKind, "
                            + "PeriodLabel, PeriodDate, YieldValue" + submitCols + ") "
                            + "SELECT ?, UploadUser, ?, ?, RowNo, JoinColA, JoinColB, JoinColC, JoinColD, PC, "
                            + "ProductFamily, PM, ProjectName, ProjectCode, BatchQty, LineType, ProcessStage, "
                            + "ProcessSub, Item, PeriodColNo, PeriodKind, PeriodLabel, PeriodDate, YieldValue"
                            + submitSelect + " "
                            + "FROM dbo.PP_Yield WHERE UploadUser=? AND VersionNo=?",
                    tgt, touch, batchId, user, src);
            return;
        }
        jdbc.update(
                "INSERT INTO dbo.PP_ProdDetail (VersionNo, UploadUser, UploadTime, ImportBatchId, RowNo, JoinColA, "
                        + "JoinColB, JoinColC, JoinColD, PC, ProductFamily, PM, ProjectName, ProjectCode, BatchQty, "
                        + "LineType, ProcessStage, ProcessSub, PriorityLevel, Item, PeriodColNo, PeriodKind, "
                        + "PeriodLabel, PeriodDate, QtyValue, NoteText" + submitCols + ") "
                        + "SELECT ?, UploadUser, ?, ?, RowNo, JoinColA, JoinColB, JoinColC, JoinColD, PC, "
                        + "ProductFamily, PM, ProjectName, ProjectCode, BatchQty, LineType, ProcessStage, "
                        + "ProcessSub, PriorityLevel, Item, PeriodColNo, PeriodKind, PeriodLabel, PeriodDate, "
                        + "QtyValue, NoteText" + submitSelect + " "
                        + "FROM dbo.PP_ProdDetail WHERE UploadUser=? AND VersionNo=?",
                tgt, touch, batchId, user, src);
    }
}
