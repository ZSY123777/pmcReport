package com.poi.bottleneck.integrate;

import com.poi.bottleneck.BottleneckConstants;
import com.poi.bottleneck.BottleneckExcelUtils;
import lombok.Data;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.ss.usermodel.Workbook;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * 集成执行上下文：工作簿、各源表、动态列映射与块标签。
 */
@Data
public class BottleneckIntegrateContext {

    private Workbook workbook;
    /** 上传的原始 xlsm 字节，用于落盘时补回 vbaProject.bin */
    private byte[] sourceWorkbookBytes;
    private Sheet wsUser;
    private Sheet wsPlan;
    private Sheet wsBom;
    private Sheet wsMat;
    private Sheet wsStock;
    private Sheet wsRd;
    private Sheet wsArrive;
    private Sheet wsAltGroup;

    private int layoutColLead = 1;
    private String lblOther = "其他机种";
    private String lblArrive = "到料计划";
    private String lblProdGap = "投产缺口";
    private String lblOrdGap = "订单缺口";

    private int bomHdrRow;
    private int bomColModel;
    private int bomColProc;
    private int bomColPn;
    private int bomColTop;
    private int bomColParent;
    private int bomColDesc;
    private int bomColQty;
    private int bomColSupp;
    private int bomColGroup;
    private int bomColAlt;
    private int bomColProject;
    private int bomColDo;
    private int bomColScrap;

    private int planHdrRow;
    private int planColModel;
    private int planColProc;
    private int planColWeekStart;
    private int planColFactory;

    private int matHdrRow;
    private int matColPn;
    private int matColVer;
    private int matColDesc;
    private int matColBuy;
    private int matColLt;
    private int matColCategory;
    private int matColMoq;
    private int matColSupp;
    /** 物料主数据「装配报废率」→ 输出超领列 */
    private int matColAssemblyScrap;

    private int stkHdrRow;
    private int stkColPn;
    private int stkColRdStk;
    private int stkColRdOpen;
    private int stkColRdOpr;
    private int stkColFactory;
    private int stkColLineSide;

    private int rdHdrRow;
    private int rdColPn;
    private int rdColModel;
    private int rdColProj;

    private int arrHdrRow;
    private int arrColPn;

    private int colGapDays;
    private int colMoq;
    private int colProjLt;
    private int colTotalLt;
    private int colProjRepl;
    private int colTotalRepl;
    private int colReplenQty;
    private int colStockKit;
    private int colRatio;
    private int colOrderNote;
    private int tailEndOut;
    /** 内嵌版式尾部区逻辑列（对齐 mEmbedTailStartLc / mEmbedTailLastLc） */
    private int embedTailStartLc;
    private int embedTailLastLc;

    /** 当前正在写入的制程组（供缺料天数数值计算） */
    private String integrateModelKey;
    private String integratePlanProc;
    private String integrateFactory;
    private int integrateGroupHdrRow;
    private int integratePlanRow;

    /** 校验库存列覆盖时按制程组遍历（避免组头行打乱 BLOCK_SIZE 步进） */
    private transient List<String> validateProcOrder;
    private transient Map<String, List<String>> validateProcItems;

    /** 按版式表头解析后的输出列号（描述/供应商/L/T/超领等） */
    private BottleneckOutputColumnMap outCols;

    private String modelKeyLit;
    private String outSheetName;
    /** 集成过程日志（写入工作簿「操作日志」Sheet） */
    private BottleneckIntegrateOpLog opLog;
    /** 步骤2：投产计划机种去重后的主数据集（一张 Sheet 对应一项） */
    private List<String> planModelDataset;
    /** 用量十列：key=机种|PCBA或真实制程端|料号 → _L1Meta 1-based 行号 */
    private final Map<String, Integer> bomQtyPartRowByKey = new HashMap<>();
    private final Map<String, BottleneckMaterialItem> matStore = new HashMap<>();
    private final Map<String, Integer> planProcRowCache = new HashMap<>();
    /** 集成算值缓存（按机种集成批次清空，避免 sumStock 等反复全表扫描） */
    private transient Map<String, Double> integrateLookupNumCache;
    private transient Map<String, String> integrateLookupTextCache;

    /** 公式版：输出周列→源表列号（Month Cache，集成时一次计算） */
    private BottleneckWeekColMap weekColMap;

    /**
     * 单料号块是否合并 I 列（BOM料号）。默认 true；
     * 「不合并单元格集成公式」模式为 false（仍向下填充料号值，H 列采购仍合并）。
     */
    private boolean mergePnColumn = true;

    /**
     * 数值版：源表预读仓库（公式版为 null）。
     * 须在写任何料号块之前 {@link BottleneckSourceDataLoader#loadGlobal} /
     * {@link BottleneckSourceDataLoader#loadForModel} 完成加载。
     */
    private BottleneckSourceDataStore sourceData;

    public void clearIntegrateLookupCaches() {
        if (integrateLookupNumCache != null) {
            integrateLookupNumCache.clear();
        }
        if (integrateLookupTextCache != null) {
            integrateLookupTextCache.clear();
        }
    }

    /**
     * 落盘前释放预读索引/查找缓存（写块已完成，不再需要）。
     * 可减少数百 MB～1GB+ 峰值，但 XSSF 源表本身仍占堆（14 万物料行等）。
     */
    public void releaseHeavyCachesBeforeWrite() {
        clearIntegrateLookupCaches();
        integrateLookupNumCache = null;
        integrateLookupTextCache = null;
        if (sourceData != null) {
            sourceData.getMatRowsByPn().clear();
            sourceData.getStkRowsByKey().clear();
            sourceData.getStockByKey().clear();
            sourceData.getMaterialMaster().clear();
            sourceData.getBomRowsByPn().clear();
            sourceData.getRdProjectsByPn().clear();
            sourceData.getArrivalByPn().clear();
            sourceData.getRdOtherByPn().clear();
            sourceData.getArrivalByPnHdr().clear();
            sourceData.getRdTotalByPnHdr().clear();
            sourceData.getRdByModelPnHdr().clear();
            sourceData = null;
        }
        // 宏补回用 Service 层持有的原始 input，此处可释
        sourceWorkbookBytes = null;
        weekColMap = null;
        BottleneckExcelUtils.clearStyleCaches();
    }

    Double cachedLookupNum(String key) {
        return integrateLookupNumCache == null ? null : integrateLookupNumCache.get(key);
    }

    void putLookupNumCache(String key, double value) {
        if (integrateLookupNumCache == null) {
            integrateLookupNumCache = new HashMap<>();
        }
        integrateLookupNumCache.put(key, value);
    }

    String cachedLookupText(String key) {
        return integrateLookupTextCache == null ? null : integrateLookupTextCache.get(key);
    }

    void putLookupTextCache(String key, String value) {
        if (integrateLookupTextCache == null) {
            integrateLookupTextCache = new HashMap<>();
        }
        integrateLookupTextCache.put(key, value);
    }

    public int layoutRow(int layoutRow) {
        return BottleneckExcelUtils.layoutRow(layoutRow);
    }

    public int layoutCol(int layoutCol) {
        return BottleneckExcelUtils.layoutCol(layoutCol);
    }

    public String layoutCellString(int layoutRow, int layoutCol) {
        return BottleneckExcelUtils.cellString(wsUser, layoutRow(layoutRow) - 1, layoutCol(layoutCol) - 1);
    }

    public int outColFromEmbed(int embedCol) {
        return embedCol - layoutColLead + 1;
    }

    /** 输出列号 → BA 内嵌逻辑列（{@link #outColFromEmbed} 的逆映射） */
    public int embedColFromOut(int outCol) {
        return outCol + layoutColLead - 1;
    }

    public int getSheetHeaderRow(Sheet ws) {
        if (ws == null) {
            return BottleneckConstants.DEFAULT_SHEET_HDR_ROW;
        }
        if (ws == wsPlan && planHdrRow > 0) {
            return planHdrRow;
        }
        if (ws == wsBom && bomHdrRow > 0) {
            return bomHdrRow;
        }
        if (ws == wsMat && matHdrRow > 0) {
            return matHdrRow;
        }
        if (ws == wsStock && stkHdrRow > 0) {
            return stkHdrRow;
        }
        if (ws == wsRd && rdHdrRow > 0) {
            return rdHdrRow;
        }
        if (ws == wsArrive && arrHdrRow > 0) {
            return arrHdrRow;
        }
        return BottleneckSheetHeaderResolver.resolveHeaderRow(this, ws);
    }

    public int sheetDataStartRow(Sheet ws) {
        return getSheetHeaderRow(ws) + 1;
    }

    /** 原文件含 vbaProject 时天数行用 UDF，否则用内置 Excel 公式 */
    public boolean isMacroWorkbook() {
        return sourceWorkbookBytes != null
                && BottleneckExcelUtils.zipContainsEntry(sourceWorkbookBytes, "xl/vbaProject.bin");
    }
}
