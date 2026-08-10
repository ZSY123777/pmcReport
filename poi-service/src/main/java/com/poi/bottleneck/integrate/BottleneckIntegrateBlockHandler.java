package com.poi.bottleneck.integrate;

import org.apache.poi.ss.usermodel.Sheet;

/**
 * 集成数据块写入策略：公式版写 Excel 公式；数值版写预读源表后的计算值。
 */
public interface BottleneckIntegrateBlockHandler {

    /** 机种输出表就绪前：写周表头与第 1 行天数（公式版/数值版各自实现） */
    void buildOutputWeekHeaders(BottleneckIntegrateContext ctx, Sheet wsOut, int weekCnt);

    /** 整机种末步：重建周表头/天数行（公式版与数值版逻辑一致但实现分开） */
    void rebuildOutputWeekHeaders(BottleneckIntegrateContext ctx, Sheet wsOut, int weekCnt);

    /** 制程组头行：公式版写 LET 查找，数值版写投产计划缓存值 */
    void writeProcGroupHeader(BottleneckIntegrateContext ctx, Sheet wsOut, String modelKey,
                              int targetRow, String planProc, int weekCnt, int planRow);

    /** 机种输出表就绪后（周表头已建），预读该机种相关源表 */
    void onOutputSheetReady(BottleneckIntegrateContext ctx, String modelKey, Sheet wsOut, int weekCnt);

    void writeMaterialBlock(BottleneckIntegrateContext ctx, Sheet wsOut, int baseRow,
                            BottleneckMaterialItem mat, String modelKey, String planProc,
                            int weekCnt, int planDataRow);

    void applyMaterialBlock(BottleneckIntegrateContext ctx, Sheet wsOut, int baseRow,
                            int weekCnt, int planDataRow, String factory, BottleneckMaterialItem mat);

    /** 制程组内全部料号块写完后（贴尾部版式前） */
    void afterProcGroupBlocks(BottleneckIntegrateContext ctx, Sheet wsOut, int matFirstRow,
                              java.util.List<String> grp, int weekCnt);

    /** 整机种末步：周表头/缺口行就绪后的尾部处理（缺料天数等） */
    void finishModel(BottleneckIntegrateContext ctx, Sheet wsOut, String modelKey,
                     java.util.List<String> procOrder, java.util.Map<String, java.util.List<String>> procItems,
                     int weekCnt, int lastDataRow, int firstMatRow);

    /** 校验前最后一轮公式修补（公式版在样式/条件格式之后重刷库存列） */
    default void prepareForValidate(BottleneckIntegrateContext ctx, Sheet wsOut, String modelKey,
                                    java.util.List<String> procOrder,
                                    java.util.Map<String, java.util.List<String>> procItems) {
    }

    /** 落盘前校验输出表；不通过则抛异常 */
    void validateOutputSheet(BottleneckIntegrateContext ctx, Sheet wsOut, int nMat, int firstMatRow);

    String modeTag();
}
