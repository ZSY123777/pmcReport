package com.poi.modelprodsales.integrate;

import com.poi.bottleneck.BottleneckExcelUtils;
import com.poi.modelprodsales.ModelProdSalesExcelUtils;
import org.apache.poi.ss.usermodel.Cell;
import org.apache.poi.ss.usermodel.CellType;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.ss.usermodel.Workbook;
import org.apache.poi.xssf.usermodel.XSSFCell;
import org.openxmlformats.schemas.spreadsheetml.x2006.main.CTCell;
import org.openxmlformats.schemas.spreadsheetml.x2006.main.CTCellFormula;
import org.openxmlformats.schemas.spreadsheetml.x2006.main.STCellFormulaType;
import org.w3c.dom.Element;
import org.w3c.dom.Node;

import java.util.HashMap;
import java.util.Map;

/**
 * Excel 公式生成与写入。
 * <p>
 * 假定「项目汇总」「产销汇总」动态列已是数值格式（非文本数字），
 * 故不做空/"-"/文本数字的多重防护套娃。
 * </p>
 * <p>
 * 复杂式用中文名 {@code LET}（销/光良/跨总和…），无「说明」；
 * 落盘必须 {@code _xlfn.LET} + {@code _xlpm.变量}（否则 Excel 会插 {@code @} → #NAME?）。
 * </p>
 */
public final class ModelProdSalesExcelFormula {

    private static final String NL = "\n";
    private static final String IND1 = "  ";
    private static final String IND2 = "    ";

    private ModelProdSalesExcelFormula() {
    }

    /**
     * 写入公式。含 LET 时走与瓶颈表相同的 Excel 365 落盘规范（剥 @、补 _xlfn./_xlpm.）。
     */
    public static void setCellFormulaPreservingNewlines(Cell cell, String formula) {
        if (cell == null) {
            return;
        }
        if (formula == null || formula.trim().isEmpty()) {
            cell.setBlank();
            return;
        }
        String raw = formula.charAt(0) == '=' ? formula.substring(1) : formula;
        boolean needPretty = raw.indexOf('\n') >= 0
                || raw.indexOf("LET(") >= 0
                || raw.indexOf("let(") >= 0;
        if (cell instanceof XSSFCell) {
            String stored = needPretty
                    ? BottleneckExcelUtils.prepareFormulaForXlsxStorage(raw)
                    : compactFormula(stripExcelAt(raw));
            writeXssfFormulaDirect((XSSFCell) cell, stored);
            return;
        }
        cell.setCellFormula(compactFormula(stripExcelAt(raw)));
    }

    /**
     * Excel {@code LET}：{@code parts} 为 name, expr, name, expr, …, result（奇数段）。
     * 统一格式（一行一对）：
     * <pre>
     * LET(
     *   变量, 计算公式,
     *   变量, 计算公式,
     *   …,
     *   结果式
     * )
     * </pre>
     * 嵌套多行值时，值整体缩进挂在「变量,」之后。
     */
    public static String let(String... parts) {
        if (parts == null || parts.length < 1) {
            return "0";
        }
        if (parts.length == 1) {
            return parts[0];
        }
        if ((parts.length % 2) == 0) {
            throw new IllegalArgumentException("LET 参数须为 name,expr,…,result（奇数个）");
        }
        StringBuilder sb = new StringBuilder();
        sb.append("LET(").append(NL);
        for (int i = 0; i < parts.length; i++) {
            String p = parts[i] == null ? "" : parts[i].trim();
            boolean last = i == parts.length - 1;
            if (last) {
                // 最后一项是结果表达式（不是「变量, 式」）
                if (p.contains("\n")) {
                    sb.append(nest(p, IND1));
                } else {
                    sb.append(IND1).append(p);
                }
                sb.append(NL).append(")");
                break;
            }
            if ((i % 2) == 0) {
                String name = p;
                String val = parts[i + 1] == null ? "" : parts[i + 1].trim();
                // 变量, 计算公式,
                if (val.contains("\n")) {
                    sb.append(IND1).append(name).append(",").append(NL);
                    sb.append(nest(val, IND2));
                    sb.append(",").append(NL);
                } else {
                    sb.append(IND1).append(name).append(", ").append(val).append(",").append(NL);
                }
                i++; // 跳过值；外层 for 还会再 +1
            }
        }
        return sb.toString();
    }

    /** 读取公式文本；优先取 OOXML 原文，避免 POI 解析后丢失换行。 */
    public static String getCellFormulaPreservingNewlines(Cell cell) {
        if (cell == null || cell.getCellType() != CellType.FORMULA) {
            return null;
        }
        if (cell instanceof XSSFCell) {
            CTCellFormula f = ((XSSFCell) cell).getCTCell().getF();
            if (f != null && f.getStringValue() != null && !f.getStringValue().isEmpty()) {
                return f.getStringValue();
            }
        }
        return cell.getCellFormula();
    }

    /**
     * 把共享公式全部写成独立 NORMAL 公式。删行/改行号时若只改组里一部分格子，
     * 会留下孤儿 {@code t="shared"}，Excel 会打不开。
     */
    public static void expandSharedFormulas(Workbook wb) {
        if (wb == null) {
            return;
        }
        for (int i = 0; i < wb.getNumberOfSheets(); i++) {
            expandSharedFormulas(wb.getSheetAt(i));
        }
    }

    public static void expandSharedFormulas(Sheet sheet) {
        if (sheet == null) {
            return;
        }
        int last = sheet.getLastRowNum();
        for (int r = 0; r <= last; r++) {
            Row row = sheet.getRow(r);
            if (row == null) {
                continue;
            }
            short n = row.getLastCellNum();
            for (int c = 0; c < n; c++) {
                Cell cell = row.getCell(c);
                if (!(cell instanceof XSSFCell)) {
                    continue;
                }
                CTCell ct = ((XSSFCell) cell).getCTCell();
                if (ct == null || !ct.isSetF()) {
                    continue;
                }
                CTCellFormula f = ct.getF();
                if (f == null || !f.isSetT() || f.getT() != STCellFormulaType.SHARED) {
                    continue;
                }
                String text = f.getStringValue();
                if (text == null || text.isEmpty()) {
                    try {
                        text = cell.getCellFormula();
                    } catch (RuntimeException ignored) {
                        text = null;
                    }
                }
                if (text == null || text.isEmpty()) {
                    continue;
                }
                setCellFormulaPreservingNewlines(cell, text);
            }
        }
    }

    private static void writePrettyFormulaXml(XSSFCell xssf, String pretty) {
        writeXssfFormulaDirect(xssf, pretty);
    }

    /** 直写 OOXML {@code <f>}，绕过 POI 对 LET/中文名的错误解析。 */
    private static void writeXssfFormulaDirect(XSSFCell cell, String a1Formula) {
        String stored = a1Formula == null || a1Formula.isEmpty() ? "\"\"" : a1Formula;
        CTCell ct = cell.getCTCell();
        if (!ct.isSetR() && cell.getAddress() != null) {
            ct.setR(cell.getAddress().formatAsString());
        }
        if (ct.isSetT()) {
            ct.unsetT();
        }
        if (ct.isSetIs()) {
            ct.unsetIs();
        }
        if (ct.isSetV()) {
            ct.unsetV();
        }
        CTCellFormula xf = ct.isSetF() ? ct.getF() : ct.addNewF();
        xf.setStringValue(stored);
        xf.setT(STCellFormulaType.NORMAL);
        if (xf.isSetSi()) {
            xf.unsetSi();
        }
        // 共享公式主格带 ref="A1:B10"；写成 NORMAL 后必须去掉，否则 Excel 打不开
        if (xf.isSetRef()) {
            xf.unsetRef();
        }
        Node node = xf.getDomNode();
        if (node instanceof Element && stored.indexOf('\n') >= 0) {
            ((Element) node).setAttributeNS(
                    "http://www.w3.org/XML/1998/namespace", "xml:space", "preserve");
        }
    }

    /** 生成线程里记下的周数量。后面的 SUM 求值会改掉格子缓存，比对以这里为准。 */
    private static final ThreadLocal<Map<String, Double>> REMEMBERED = new ThreadLocal<Map<String, Double>>();

    public static void clearRemembered() {
        REMEMBERED.remove();
    }

    /**
     * 把 Java 已算好的周数量写进公式缓存，并记在本线程。
     * POI 不会算 {@code _xlfn.LET}，比对不能把未计算的空缓存当成 0。
     */
    public static void rememberNumeric(Cell cell, double value) {
        if (cell == null || Double.isNaN(value) || Double.isInfinite(value)) {
            return;
        }
        Map<String, Double> map = REMEMBERED.get();
        if (map == null) {
            map = new HashMap<String, Double>();
            REMEMBERED.set(map);
        }
        map.put(rememberKey(cell), Double.valueOf(value));
        if (!(cell instanceof XSSFCell)) {
            return;
        }
        CTCell ct = ((XSSFCell) cell).getCTCell();
        if (ct.isSetT()) {
            ct.unsetT();
        }
        ct.setV(Double.toString(value));
    }

    /** 本线程在写公式时记下的数量；没有则返回 null。 */
    public static Double rememberedNumeric(Cell cell) {
        Map<String, Double> map = REMEMBERED.get();
        if (map == null || cell == null) {
            return null;
        }
        return map.get(rememberKey(cell));
    }

    private static String rememberKey(Cell cell) {
        return System.identityHashCode(cell.getSheet()) + "#" + cell.getRowIndex() + "#" + cell.getColumnIndex();
    }

    /** 公式格是否带了我们写入的数值缓存。未写入时不要把 POI 的空缓存当成 0。 */
    public static boolean hasRememberedNumeric(Cell cell) {
        if (!(cell instanceof XSSFCell) || cell.getCellType() != CellType.FORMULA) {
            return false;
        }
        CTCell ct = ((XSSFCell) cell).getCTCell();
        return ct.isSetV() && ct.getV() != null && !ct.getV().trim().isEmpty();
    }

    private static String compactFormula(String pretty) {
        return pretty.replace("\r\n", " ").replace('\n', ' ').replace('\r', ' ')
                .replaceAll(" +", " ").trim();
    }

    /**
     * 去掉 Excel 隐式交集 {@code @}（出现在函数名/变量名/( 前）。
     * {@code (LET(...))*比例} 被 Excel 改写后会出现 {@code (@LET}、{@code @数量} → #NAME?。
     */
    static String stripExcelAt(String formula) {
        if (formula == null || formula.indexOf('@') < 0) {
            return formula;
        }
        return formula.replace("@", "");
    }

    /** 直引单元格（源表已数值化，不再包 IF 空值）。 */
    public static String ifEmptyOrZero(String cellRef) {
        return cellRef == null ? "0" : cellRef;
    }

    /** @deprecated 保留给旧调用；现等同于空串判断，不再认 "-"。 */
    public static String isEmptyOrZeroCond(String cellRef) {
        return cellRef + "=\"\"";
    }

    public static String divideExprByFour(String numericExpr) {
        return "(" + numericExpr + ")/4";
    }

    /**
     * 主值优先；主值为空 / "-" / 0 时用兜底（近窗空周回退月等）。
     * <p>本表模块投入空周常写 IFERROR → "-"，须认 "-"，否则不会回退。</p>
     */
    public static String preferPrimaryOrFallback(String primaryRef, String fallbackExpr) {
        if (fallbackExpr != null && fallbackExpr.contains("\n")) {
            return join(
                    "IF(OR(" + primaryRef + "=\"\"," + primaryRef + "=\"-\"," + primaryRef + "=0),",
                    nest(fallbackExpr, IND1) + ",",
                    IND1 + primaryRef + ")"
            );
        }
        return "IF(OR(" + primaryRef + "=\"\"," + primaryRef + "=\"-\"," + primaryRef + "=0),"
                + fallbackExpr + "," + primaryRef + ")";
    }

    public static String sumMonthRangeCoerced(String firstCol, String lastCol, int excelRow) {
        return sumRowRange(firstCol, lastCol, excelRow);
    }

    /**
     * 合计原样返回。结果为 0 时由数字格式 {@code #,##0;-#,##0;"-"} 显示「-」，
     * 不再包 {@code IF(合计=0,"-",合计)}，避免文本横杠被上级 SUM 加成 #VALUE!。
     */
    public static String ifSumZero(String sumExpr) {
        if (sumExpr == null || sumExpr.trim().isEmpty()) {
            return "0";
        }
        return sumExpr;
    }

    public static String ifExpr(String condition, String whenTrue, String whenFalse) {
        return "IF(" + condition + "," + whenTrue + "," + whenFalse + ")";
    }

    /** @deprecated 数量格无值请用 {@link #unlinkedDashFormula()}（数值 0）。文本「-」不能参与 SUM。 */
    public static String literalDash() {
        return "\"-\"";
    }

    /**
     * 对不上源、没有落点的数量格：公式 {@code 0}。
     * 单元格数字格式把 0 显示成「-」，值仍是数值，可被 SUM。
     */
    public static String unlinkedDashFormula() {
        return "0";
    }

    public static String sumMonthWeeks(int weekColFirst, int weekColLast, int excelRow) {
        String wFirst = ModelProdSalesExcelUtils.colLetterFromIndex(weekColFirst);
        String wLast = ModelProdSalesExcelUtils.colLetterFromIndex(weekColLast);
        return sumRowRange(wFirst, wLast, excelRow);
    }

    public static String sumRefs(String... cellRefs) {
        if (cellRefs == null || cellRefs.length == 0) {
            return "0";
        }
        if (cellRefs.length == 1) {
            return cellRefs[0];
        }
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < cellRefs.length; i++) {
            if (i == 0) {
                sb.append(cellRefs[i]);
            } else {
                sb.append(NL).append(IND1).append("+ ").append(cellRefs[i]);
            }
        }
        return sb.toString();
    }

    /**
     * 多 Sheet 同格相加。假设源格已是数值（0 由千分格式显示「-」）。
     */
    public static String sumRefsCoerced(String... cellRefs) {
        if (cellRefs == null || cellRefs.length == 0) {
            return "0";
        }
        StringBuilder args = new StringBuilder();
        for (int i = 0; i < cellRefs.length; i++) {
            if (i > 0) {
                args.append(',');
            }
            args.append(coerceRefToNumber(cellRefs[i]));
        }
        return "SUM(" + args + ")";
    }

    /** 直引单元格；空引用给 0。不做 IFERROR 强制转数。 */
    public static String coerceRefToNumber(String cellRef) {
        if (cellRef == null || cellRef.trim().isEmpty()) {
            return "0";
        }
        return cellRef.trim();
    }

    /**
     * 两段投产-DP 周公式相加（多源 / 跨+不跨落入同格）。
     */
    public static String sumTwoExprs(String left, String right) {
        boolean leftOk = left != null && !left.trim().isEmpty() && !"0".equals(left.trim());
        boolean rightOk = right != null && !right.trim().isEmpty() && !"0".equals(right.trim());
        if (!leftOk && !rightOk) {
            return "0";
        }
        if (!leftOk) {
            return right;
        }
        if (!rightOk) {
            return left;
        }
        return let(
                "跨段", left.trim(),
                "不跨段", right.trim(),
                "跨段+不跨段"
        );
    }

    /** 直传表达式（兼容旧调用）；不做 IFERROR。 */
    public static String coerceExprToNumber(String expr) {
        if (expr == null || expr.trim().isEmpty()) {
            return "0";
        }
        return expr.trim();
    }

    /** 两格相减（集团差异行等）。 */
    public static String subtractRefsCoerced(String minuendRef, String subtrahendRef) {
        return coerceRefToNumber(minuendRef) + "-" + coerceRefToNumber(subtrahendRef);
    }

    public static String sumRowRange(String firstCol, String lastCol, int excelRow) {
        return "SUM(" + firstCol + excelRow + ":" + lastCol + excelRow + ")";
    }

    public static String divide(String numeratorRef, String denominator) {
        return numeratorRef + "/" + denominator;
    }

    /** 远窗周：月格 ÷ 4。 */
    public static String divideMonthToWeek(String monthCellRef) {
        return monthCellRef + "/4";
    }

    /**
     * 跨厂份额 Excel：{@code MAX(0, pct0(光%) - pct0(模%))}；空/"-"→0。
     */
    public static String crossShareExpr(String opticsPlantRatioRef, String modulePlantRatioRef) {
        return "MAX(0,(" + factorOrZero(opticsPlantRatioRef) + ")-("
                + factorOrZero(modulePlantRatioRef) + "))";
    }

    /** 不跨比例：{@code MIN(pct0(光%), pct0(模%))}。空 /「-」按 0。 */
    public static String coveredShareExpr(String opticsPlantRatioRef, String modulePlantRatioRef) {
        return "MIN((" + factorOrZero(opticsPlantRatioRef) + "),("
                + factorOrZero(modulePlantRatioRef) + "))";
    }

    /**
     * 模块投入跨出的那截：{@code MAX(0, pct0(模%) − pct0(光%))}。
     * 与投产-DP 的跨份额方向相反：多出来的是模，不是光。
     */
    public static String moduleExcessExpr(String modulePlantRatioRef, String opticsPlantRatioRef) {
        return "MAX(0,(" + factorOrZero(modulePlantRatioRef) + ")-("
                + factorOrZero(opticsPlantRatioRef) + "))";
    }

    /**
     * 已算好的数量表达式再乘比例表达式（MIN / MAX / 字面 0）。
     * 用外层 LET，避免 {@code (LET)*比例} 被 Excel 改成 {@code @LET}。
     */
    public static String multiplyByFactorExpr(String leftExpr, String factorExpr) {
        String factor = (factorExpr == null || factorExpr.trim().isEmpty()) ? "0" : factorExpr.trim();
        return let(
                "半成品", leftExpr == null ? "0" : leftExpr.trim(),
                "比例", factor,
                "半成品*比例"
        );
    }

    /**
     * 投产计划-DP 周值，比例因子为<strong>已拼好的表达式</strong>（跨份额等）。
     */
    public static String safeDpPlanWeekWithFactorExpr(String salesRef, String opticsYieldRef,
                                                      String moduleYieldRef, String factorExpr) {
        String optics = yieldDivisorOrOne(opticsYieldRef);
        String module = yieldDivisorOrOne(moduleYieldRef);
        String factor = (factorExpr == null || factorExpr.trim().isEmpty()) ? "1" : factorExpr.trim();
        return let(
                "销", numberOrZero(salesRef),
                "光良", optics,
                "模良", module,
                "比例因子", factor,
                "ROUND(销/(光良*模良)*比例因子,0)"
        );
    }

    /**
     * 投产计划-DP 周值。
     */
    public static String safeDpPlanWeek(String salesRef, String opticsYieldRef,
                                        String moduleYieldRef, String plantRatioRef) {
        String optics = yieldDivisorOrOne(opticsYieldRef);
        String module = yieldDivisorOrOne(moduleYieldRef);
        if (plantRatioRef == null || plantRatioRef.trim().isEmpty()) {
            return let(
                    "销", numberOrZero(salesRef),
                    "光良", optics,
                    "模良", module,
                    "ROUND(销/(光良*模良),0)"
            );
        }
        return let(
                "销", numberOrZero(salesRef),
                "光良", optics,
                "模良", module,
                "光比例", factorOrZero(plantRatioRef),
                "ROUND(销/(光良*模良)*光比例,0)"
        );
    }

    /**
     * 不跨段：剩余销=销×(1−跨总和)，再÷良率[×光比例]。
     * C 模式 {@code plantRatioRef=null} 时不乘光比例。
     */
    public static String safeDpPlanWeekRemaining(String salesRef, String sigmaCrossExpr,
                                                 String opticsYieldRef, String moduleYieldRef,
                                                 String plantRatioRef) {
        String optics = yieldDivisorOrOne(opticsYieldRef);
        String module = yieldDivisorOrOne(moduleYieldRef);
        String sigma = (sigmaCrossExpr == null || sigmaCrossExpr.trim().isEmpty())
                ? "0" : sigmaCrossExpr.trim();
        if (plantRatioRef == null || plantRatioRef.trim().isEmpty()) {
            return let(
                    "销", numberOrZero(salesRef),
                    "跨总和", sigma,
                    "剩余销", "销*(1-跨总和)",
                    "光良", optics,
                    "模良", module,
                    "ROUND(剩余销/(光良*模良),0)"
            );
        }
        return let(
                "销", numberOrZero(salesRef),
                "跨总和", sigma,
                "剩余销", "销*(1-跨总和)",
                "光良", optics,
                "模良", module,
                "光比例", factorOrZero(plantRatioRef),
                "ROUND(剩余销/(光良*模良)*光比例,0)"
        );
    }

    /** 销售 ÷ 良率。 */
    public static String safeDivideByYield(String salesRef, String yieldRef) {
        return let(
                "销", numberOrZero(salesRef),
                "良率", yieldDivisorOrOne(yieldRef),
                "销/良率"
        );
    }

    /**
     * 良率除数/乘数：缺省为 1；源格空白或 "-" 时也当 1。
     * <p>Excel 中空白格参与乘法得 0，千分格式会显示成 "-"，造成「有投入却无产出」的假空洞。</p>
     */
    public static String yieldDivisorOrOne(String yieldRef) {
        if (yieldRef == null || yieldRef.trim().isEmpty() || "1".equals(yieldRef.trim())) {
            return "1";
        }
        // 显式 0 仍按 0；空白/"-" 当 1
        String r = yieldRef.trim();
        return "IF(OR(" + r + "=\"\"," + r + "=\"-\"),1," + r + ")";
    }

    public static String safeMultiplyRound(String leftRef, String rightRef) {
        return "ROUND(" + leftRef + "*" + rightRef + ",0)";
    }

    /**
     * 数量/销量等叶子引用：空 / "-" → 0（只在最内层判一次，外层不再包）。
     */
    public static String numberOrZero(String cellRef) {
        return factorOrZero(cellRef);
    }

    /** 左侧 × 良率，四舍五入；数量源格空/"-" 当 0。 */
    public static String safeMultiplyByYield(String leftRef, String yieldRef) {
        return let(
                "数量", numberOrZero(leftRef),
                "良率", yieldDivisorOrOne(yieldRef),
                "ROUND(数量*良率,0)"
        );
    }

    /** 左式 × 因子（厂别比例等）。禁止 {@code (LET)*x}（Excel 会插 @ 导致 #NAME?）。 */
    public static String safeMultiplyWithZero(String leftExpr, String factorRef) {
        String factor = factorOrZero(factorRef);
        return let(
                "半成品", leftExpr == null ? "0" : leftExpr.trim(),
                "厂别比例", factor,
                "半成品*厂别比例"
        );
    }

    /**
     * 模块投入：左侧 × <b>模块厂别比例</b>。
     * 用外层 LET 相乘，避免 {@code (LET(...))*比例} 被 Excel 改成 {@code (@LET}/{@code @变量} → #NAME?。
     */
    public static String safeMultiplyCoercingDash(String leftExpr, String factorRef) {
        return safeMultiplyCoercingDash(leftExpr, factorRef, false);
    }

    /**
     * @param blankAsOne true=空/"-"按 100%；false=空/"-"按 0（现行模块比例口径）
     */
    public static String safeMultiplyCoercingDash(String leftExpr, String factorRef, boolean blankAsOne) {
        String factor = blankAsOne ? factorOrOne(factorRef) : factorOrZero(factorRef);
        return let(
                "半成品", leftExpr == null ? "0" : leftExpr.trim(),
                "厂别比例", factor,
                "半成品*厂别比例"
        );
    }

    /** 光学厂别比例等：空 / "-" → 0；显式 0 仍为 0（跨厂该周不生产）。 */
    public static String factorOrZero(String factorRef) {
        if (factorRef == null || factorRef.trim().isEmpty() || "0".equals(factorRef.trim())) {
            return "0";
        }
        String r = factorRef.trim();
        return "IF(OR(" + r + "=\"\"," + r + "=\"-\"),0," + r + ")";
    }

    /**
     * 模块投产厂别比例：空 / "-" / 缺引用 → 1（100%，等同不乘比例）；
     * 显式 0 仍为 0。
     */
    public static String factorOrOne(String factorRef) {
        if (factorRef == null || factorRef.trim().isEmpty()) {
            return "1";
        }
        if ("0".equals(factorRef.trim())) {
            return "0";
        }
        String r = factorRef.trim();
        return "IF(OR(" + r + "=\"\"," + r + "=\"-\"),1," + r + ")";
    }

    /**
     * 模块投入/产出周：material[源周] × 良率[源周]。
     * {@code processCycleWeeks} 可为已归一化的偏移（−|周期|），或原始带符号周期（内部再取绝对值往前取源）。
     */
    public static String shiftedWeekMultiply(ModelProdSalesWeekAxis axis, int targetWeekCol0,
                                             int materialExcelRow, int processCycleWeeks,
                                             String yieldWeekRef) {
        if (axis == null) {
            return unlinkedDashFormula();
        }
        int idx = axis.indexOfCol(targetWeekCol0);
        if (idx < 0) {
            return unlinkedDashFormula();
        }
        // 若已是 −|n|，再归一化仍是 −|n|；若传入原始 +n/−n，也统一为往前取源
        int srcIdx = idx + ModelProdSalesLayout.moduleSourceWeekShift(processCycleWeeks);
        int srcCol = axis.colAt(srcIdx);
        if (srcCol < 0) {
            return unlinkedDashFormula();
        }
        String materialRef = ModelProdSalesExcelUtils.cellRef(srcCol, materialExcelRow);
        String yieldRef = (yieldWeekRef == null || yieldWeekRef.isEmpty()) ? "1" : yieldWeekRef;
        return safeMultiplyByYield(materialRef, yieldRef);
    }

    public static String shiftedWeekFromRow(ModelProdSalesWeekAxis axis, int targetWeekCol0,
                                            int srcExcelRow, int shift, boolean postShift,
                                            String multiplierRef) {
        if (axis == null) {
            return "0";
        }
        int idx = axis.indexOfCol(targetWeekCol0);
        if (idx < 0) {
            return "0";
        }
        int srcIdx = postShift ? idx + shift : idx - shift;
        int srcCol = axis.colAt(srcIdx);
        if (srcCol < 0) {
            return "0";
        }
        String src = ModelProdSalesExcelUtils.cellRef(srcCol, srcExcelRow);
        if (multiplierRef != null && !multiplierRef.isEmpty()) {
            return safeMultiplyRound(src, multiplierRef);
        }
        return src;
    }

    /** 两格相除（保留 API，假定数值格式正确）。 */
    public static String safeDivide(String numeratorRef, String denominatorRef) {
        return numeratorRef + "/" + denominatorRef;
    }

    private static String join(String... lines) {
        return String.join(NL, lines);
    }

    public static String joinLines(String... lines) {
        return join(lines);
    }

    /** 把子公式各行加上统一缩进，嵌套时保持错落。 */
    private static String nest(String formula, String indent) {
        if (formula == null || formula.isEmpty()) {
            return indent == null ? "" : indent;
        }
        if (indent == null || indent.isEmpty() || !formula.contains("\n")) {
            return (indent == null ? "" : indent) + formula;
        }
        String[] lines = formula.split("\n", -1);
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < lines.length; i++) {
            if (i > 0) {
                sb.append(NL);
            }
            sb.append(indent).append(lines[i]);
        }
        return sb.toString();
    }
}
