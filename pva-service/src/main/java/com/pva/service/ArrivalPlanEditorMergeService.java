package com.pva.service;

import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.io.IOException;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * 把 ONLYOFFICE 编辑器保存回来的整份 xlsx 合并进主文件。
 *
 * <p>为什么需要合并：编辑器打开的是**个人视图**（别人的行已隐藏并清空），
 * 如果直接拿它覆盖主文件，别人的数据就全没了。所以只能「挑自己那几行」写回去。</p>
 *
 * <p><b>本类只做「个人视图 → 主文件」这层语义包装，真正的合并算法委托给
 * {@link ArrivalPlanImportService}。</b>原因：线下导入（导出→改→导入）和
 * 在线保存（ONLYOFFICE 保存）面对的是完全相同的问题 —— 采购在自己那组里
 * 改值、插行、删行，需要把差异合回主文件。之前这里自己写了一份
 * 「按行号硬拷」的实现，导致插入行时整组向下覆盖、末行数据丢失。
 * 统一到一处，两条链路行为一致，也不会再分叉出两份互相不一致的 bug。</p>
 *
 * <p>行号为什么能对上（未插行的情况）：个人视图**没有删行**，只是隐藏 + 清空，
 * 所以编辑器的第 N 行就是主文件的第 N 行。一旦采购插了行，由
 * {@link ArrivalPlanImportService} 内部用「行内容签名 + 顺序比对」重新对齐。</p>
 */
@Slf4j
@Service
public class ArrivalPlanEditorMergeService {

    private final ArrivalPlanImportService importService;

    @org.springframework.beans.factory.annotation.Autowired
    public ArrivalPlanEditorMergeService(ArrivalPlanImportService importService) {
        this.importService = importService;
    }

    /**
     * 无参构造：保留给已有测试（{@code OnlyOfficeIntegrationTest}）使用。
     * 合并算法本身无状态，直接内建一个即可。
     */
    public ArrivalPlanEditorMergeService() {
        this.importService = new ArrivalPlanImportService();
    }

    /** 合并结果 */
    public static final class MergeResult {
        /** 合并后的主文件字节 */
        public final byte[] bytes;
        /** 实际写入的单元格数 */
        public final int written;
        /** 新增的行数 */
        public final int insertedRows;
        /** sheet 名 -> 写入单元格数 */
        public final Map<String, Integer> writtenBySheet;
        /** 底层明细（含被拦截的新增行 / 机种改动），供控制器透传给前端弹窗 */
        public final ArrivalPlanImportService.ImportResult detail;

        MergeResult(byte[] bytes, int written, int insertedRows,
                    Map<String, Integer> writtenBySheet,
                    ArrivalPlanImportService.ImportResult detail) {
            this.bytes = bytes;
            this.written = written;
            this.insertedRows = insertedRows;
            this.writtenBySheet = writtenBySheet;
            this.detail = detail;
        }

        /** 兼容旧调用（没有明细）。 */
        MergeResult(byte[] bytes, int written, int insertedRows,
                    Map<String, Integer> writtenBySheet) {
            this(bytes, written, insertedRows, writtenBySheet, null);
        }
    }

    /**
     * 合并。
     *
     * <p><b>是否允许新增行由角色决定</b>：业务规则是「只有管理员/上传人在存档里
     * 新增到料行，采购只改已有行」。默认 {@link #merge(byte[], byte[], String)}
     * 走采购口径（禁止插行），管理员路径用
     * {@link #merge(byte[], byte[], String, boolean)} 显式传 true。</p>
     *
     * @param mainBytes       主文件（服务器上的原始 xlsx）
     * @param editedBytes     编辑器保存回来的 xlsx（个人视图 + 该人的修改）
     * @param viewer          修改人
     * @param allowInsertRows true=允许新增到料行（管理员/上传人）；false=只改已有行（采购）
     */
    public MergeResult merge(byte[] mainBytes, byte[] editedBytes, String viewer,
                             boolean allowInsertRows) throws IOException {
        return merge(mainBytes, editedBytes, viewer, allowInsertRows, null);
    }

    /**
     * @param onlySheetName 个人页：只把改动写回「RD瓶颈（汇总)」
     */
    public MergeResult merge(byte[] mainBytes, byte[] editedBytes, String viewer,
                             boolean allowInsertRows, String onlySheetName) throws IOException {
        String me = ArrivalPlanArchiveFilter.plainName(viewer);
        if (me == null || me.isEmpty()) {
            throw new IllegalArgumentException("无法识别修改人，拒绝保存");
        }
        ArrivalPlanImportService.ImportResult r =
                importService.merge(mainBytes, editedBytes, viewer, allowInsertRows, onlySheetName);
        Map<String, Integer> bySheet = r.changedBySheet == null
                ? new LinkedHashMap<String, Integer>()
                : r.changedBySheet;
        log.info("ONLYOFFICE 回写完成 viewer={} 允许插行={} 改动格={} 新增行={} sheets={}",
                me, allowInsertRows, r.changedCells, r.insertedRows, bySheet.keySet());
        return new MergeResult(r.bytes, r.changedCells, r.insertedRows, bySheet, r);
    }

    /**
     * 合并（默认**采购口径**：不允许新增行）。
     *
     * <p>采购只能改已有到料行；多出来的行会被忽略并在 skipped / blockedInserts
     * 里说明。管理员请用 {@link #merge(byte[], byte[], String, boolean)} 传 true。</p>
     */
    public MergeResult merge(byte[] mainBytes, byte[] editedBytes, String viewer) throws IOException {
        return merge(mainBytes, editedBytes, viewer, false);
    }
}
