package com.poi.modelprodsales.integrate;

import com.poi.modelprodsales.ModelProdSalesExcelUtils;
import org.apache.poi.ss.usermodel.Cell;
import org.apache.poi.ss.usermodel.CellType;
import org.apache.poi.xssf.usermodel.XSSFCell;
import org.openxmlformats.schemas.spreadsheetml.x2006.main.CTCell;
import org.openxmlformats.schemas.spreadsheetml.x2006.main.CTCellFormula;
import org.w3c.dom.Element;
import org.w3c.dom.Node;

/**
 * 生成带换行/缩进的 Excel 公式（便于在公式栏阅读）。
 * <p>
 * 假定「项目汇总」「产销汇总」动态列已是数值格式（非文本数字），
 * 故不做空/"-"/文本数字的多重防护套娃。
 * </p>
 * <p>
 * 注意：{@link Cell#setCellFormula(String)} 经 POI 解析后会丢掉换行；
 * 写入单元格请用 {@link #setCellFormulaPreservingNewlines(Cell, String)}。
 * </p>
 */
public final class ModelProdSalesExcelFormula {

    private static final String NL = "\n";
    private static final String IND1 = "  ";
    private static final String IND2 = "    ";
    private static final String IND3 = "      ";

    private ModelProdSalesExcelFormula() {
    }

    /**
     * 写入公式并保留换行/缩进。POI 的 {@link Cell#setCellFormula(String)} 会把换行压成一行，
     * 这里先用无换行版完成类型校验，再把带换行文本写回 OOXML {@code <f xml:space="preserve">}。
     */
    public static void setCellFormulaPreservingNewlines(Cell cell, String formula) {
        if (cell == null) {
            return;
        }
        if (formula == null || formula.trim().isEmpty()) {
            cell.setBlank();
            return;
        }
        String pretty = formula.charAt(0) == '=' ? formula.substring(1) : formula;
        String compact = compactFormula(pretty);
        if (!(cell instanceof XSSFCell)) {
            cell.setCellFormula(compact);
            return;
        }
        XSSFCell xssf = (XSSFCell) cell;
        // 先走 POI 校验/设类型（会丢换行）
        xssf.setCellFormula(compact);
        writePrettyFormulaXml(xssf, pretty);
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

    private static void writePrettyFormulaXml(XSSFCell xssf, String pretty) {
        CTCell ct = xssf.getCTCell();
        CTCellFormula f = ct.isSetF() ? ct.getF() : ct.addNewF();
        f.setStringValue(pretty);
        Node node = f.getDomNode();
        if (node instanceof Element) {
            ((Element) node).setAttributeNS(
                    "http://www.w3.org/XML/1998/namespace", "xml:space", "preserve");
        }
        if (ct.isSetT()) {
            ct.unsetT();
        }
    }

    private static String compactFormula(String pretty) {
        return pretty.replace("\r\n", " ").replace('\n', ' ').replace('\r', ' ')
                .replaceAll(" +", " ").trim();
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
        return join(
                "IF(",
                IND1 + "OR(",
                IND2 + primaryRef + "=\"\",",
                IND2 + primaryRef + "=\"-\",",
                IND2 + primaryRef + "=0",
                IND1 + "),",
                IND1 + fallbackExpr + ",",
                IND1 + primaryRef,
                ")"
        );
    }

    public static String sumMonthRangeCoerced(String firstCol, String lastCol, int excelRow) {
        return sumRowRange(firstCol, lastCol, excelRow);
    }

    public static String ifSumZero(String sumExpr) {
        return join(
                "IF(",
                IND1 + "(" + sumExpr + ")=0,",
                IND1 + "\"-\",",
                IND1 + sumExpr,
                ")"
        );
    }

    public static String ifExpr(String condition, String whenTrue, String whenFalse) {
        return join(
                "IF(",
                IND1 + condition + ",",
                IND1 + whenTrue + ",",
                IND1 + whenFalse,
                ")"
        );
    }

    public static String literalDash() {
        return "\"-\"";
    }

    public static String unlinkedDashFormula() {
        return ifExpr("FALSE", literalDash(), literalDash());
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
     * 多 Sheet 同格相加：厂别空周若为文本「-」，{@code A+B} 会 #VALUE!。
     * 用 {@code SUM(IFERROR(ref*1,0),…)} 强制各项为数；全 0 显示「-」。
     */
    public static String sumRefsCoerced(String... cellRefs) {
        if (cellRefs == null || cellRefs.length == 0) {
            return literalDash();
        }
        StringBuilder args = new StringBuilder();
        for (int i = 0; i < cellRefs.length; i++) {
            if (i > 0) {
                args.append(',').append(NL).append(IND1);
            }
            args.append(coerceRefToNumber(cellRefs[i]));
        }
        String sum = "SUM(" + NL + IND1 + args + NL + ")";
        return join(
                "IFERROR(",
                IND1 + "IF(",
                IND2 + sum + "=0,",
                IND2 + literalDash() + ",",
                IND2 + sum,
                IND1 + "),",
                IND1 + literalDash(),
                ")"
        );
    }

    /**
     * 厂别格空 /「-」/ 错误 → 0；数值原样。不用 {@code N()}（POI 数据版求值未实现）。
     */
    public static String coerceRefToNumber(String cellRef) {
        if (cellRef == null || cellRef.trim().isEmpty()) {
            return "0";
        }
        return join(
                "IFERROR(",
                IND1 + cellRef + "*1,",
                IND1 + "0",
                ")"
        );
    }

    /** 两段周公式相加（跨厂延周落入同格时）；任一侧空则返回另一侧。 */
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
        return join(
                "(",
                IND1 + left,
                ")",
                IND1 + "+ (",
                IND2 + right,
                IND1 + ")"
        );
    }

    /** 两格相减（集团差异行等）：两侧空/"-" 当 0。 */
    public static String subtractRefsCoerced(String minuendRef, String subtrahendRef) {
        return join(
                coerceRefToNumber(minuendRef),
                IND1 + "- " + coerceRefToNumber(subtrahendRef)
        );
    }

    public static String sumRowRange(String firstCol, String lastCol, int excelRow) {
        String range = firstCol + excelRow + ":" + lastCol + excelRow;
        return join(
                "SUM(",
                IND1 + range,
                ")"
        );
    }

    public static String divide(String numeratorRef, String denominator) {
        return join(
                numeratorRef,
                IND1 + "/ " + denominator
        );
    }

    /** 远窗周：月格 ÷ 4。 */
    public static String divideMonthToWeek(String monthCellRef) {
        return join(
                monthCellRef,
                IND1 + "/ 4"
        );
    }

    /**
     * 投产计划-DP 周值：
     * {@code ROUND(销售 / (光学良率 * 模块良率) [* 光学厂别比例], 0)}。
     */
    public static String safeDpPlanWeek(String salesRef, String opticsYieldRef,
                                        String moduleYieldRef, String plantRatioRef) {
        String optics = yieldDivisorOrOne(opticsYieldRef);
        String module = yieldDivisorOrOne(moduleYieldRef);
        if (plantRatioRef == null || plantRatioRef.trim().isEmpty()) {
            return join(
                    "IFERROR(",
                    IND1 + "ROUND(",
                    IND2 + salesRef,
                    IND2 + "/ (",
                    nest(optics, IND3),
                    IND3 + "* (",
                    nest(module, IND3 + IND1),
                    IND3 + ")",
                    IND2 + "),",
                    IND2 + "0",
                    IND1 + "),",
                    IND1 + "\"-\"",
                    ")"
            );
        }
        // 厂别比例：空 / "-" → 0（与说明书一致）；显式 0% 仍为 0（跨厂不生产该周）
        // 须识别 "-"，否则文本乘除进 IFERROR 整行变 "-"，掩盖真实 0
        String ratio = factorOrZero(plantRatioRef);
        return join(
                "IFERROR(",
                IND1 + "ROUND(",
                IND2 + salesRef,
                IND2 + "/ (",
                nest(optics, IND3),
                IND3 + "* (",
                nest(module, IND3 + IND1),
                IND3 + ")",
                IND2 + ")",
                IND2 + "* (",
                nest(ratio, IND3),
                IND2 + "),",
                IND2 + "0",
                IND1 + "),",
                IND1 + "\"-\"",
                ")"
        );
    }

    /** 销售 ÷ 良率。 */
    public static String safeDivideByYield(String salesRef, String yieldRef) {
        return join(
                "IFERROR(",
                IND1 + salesRef,
                IND1 + "/ (",
                nest(yieldDivisorOrOne(yieldRef), IND2),
                IND1 + "),",
                IND1 + "\"-\"",
                ")"
        );
    }

    /**
     * 良率除数/乘数：缺省为 1；源格空白时也当 1。
     * <p>Excel 中空白格参与乘法得 0，千分格式会显示成 "-"，造成「有投入却无产出」的假空洞。</p>
     */
    public static String yieldDivisorOrOne(String yieldRef) {
        if (yieldRef == null || yieldRef.trim().isEmpty() || "1".equals(yieldRef.trim())) {
            return "1";
        }
        // 百分比源格为空或引用异常时都按 1，避免公式直接炸成 #REF!
        // 仅判 ""：显式 0 仍按 0；空白格 A1="" 为真而显式 0 为假
        return join(
                "IFERROR(",
                IND1 + "IF(",
                IND2 + yieldRef + "=\"\",",
                IND2 + "1,",
                IND2 + yieldRef,
                IND1 + "),",
                IND1 + "1",
                ")"
        );
    }

    public static String safeMultiplyRound(String leftRef, String rightRef) {
        return join(
                "ROUND(",
                IND1 + leftRef,
                IND1 + "* " + rightRef + ",",
                IND1 + "0",
                ")"
        );
    }

    /** 左侧 × 良率，四舍五入。 */
    public static String safeMultiplyByYield(String leftRef, String yieldRef) {
        return join(
                "IFERROR(",
                IND1 + "ROUND(",
                IND2 + leftRef,
                IND2 + "* (",
                nest(yieldDivisorOrOne(yieldRef), IND3),
                IND2 + "),",
                IND2 + "0",
                IND1 + "),",
                IND1 + "\"-\"",
                ")"
        );
    }

    /** 左式 × 因子（厂别比例等）。 */
    public static String safeMultiplyWithZero(String leftExpr, String factorRef) {
        return join(
                "(",
                nest(leftExpr, IND1),
                ")",
                IND1 + "* (",
                nest(factorOrZero(factorRef), IND2),
                IND1 + ")"
        );
    }

    /**
     * 模块投入：左侧在瓶颈为文本「-」时已是「-」，再乘比例会 #VALUE!。
     * 先把左侧收成数值（「-」/错误 → 0），再 × <b>模块厂别比例</b>。
     * 默认空 / 「-」按 <b>0</b>（空 ≡ 0%，与光学厂别比例一致）；显式 0% 仍为 0。
     */
    public static String safeMultiplyCoercingDash(String leftExpr, String factorRef) {
        return safeMultiplyCoercingDash(leftExpr, factorRef, false);
    }

    /**
     * @param blankAsOne true=空/"-"按 100%；false=空/"-"按 0（现行模块比例口径）
     */
    public static String safeMultiplyCoercingDash(String leftExpr, String factorRef, boolean blankAsOne) {
        String leftNum = join(
                "IFERROR(",
                IND1 + "(",
                nest(leftExpr, IND2),
                IND1 + ")*1,",
                IND1 + "0",
                ")"
        );
        String factor = blankAsOne ? factorOrOne(factorRef) : factorOrZero(factorRef);
        return join(
                "IFERROR(",
                nest(leftNum, IND1),
                IND1 + "* (",
                nest(factor, IND2),
                IND1 + "),",
                IND1 + "0",
                ")"
        );
    }

    /** 光学厂别比例等：空 / "-" / 引用异常 → 0；显式 0 仍为 0（跨厂该周不生产）。 */
    public static String factorOrZero(String factorRef) {
        if (factorRef == null || factorRef.trim().isEmpty() || "0".equals(factorRef.trim())) {
            return "0";
        }
        String r = factorRef.trim();
        return join(
                "IFERROR(",
                IND1 + "IF(",
                IND2 + "OR(",
                IND3 + r + "=\"\",",
                IND3 + r + "=\"-\"",
                IND2 + "),",
                IND2 + "0,",
                IND2 + r,
                IND1 + "),",
                IND1 + "0",
                ")"
        );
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
        return join(
                "IFERROR(",
                IND1 + "IF(",
                IND2 + "OR(",
                IND3 + r + "=\"\",",
                IND3 + r + "=\"-\"",
                IND2 + "),",
                IND2 + "1,",
                IND2 + r,
                IND1 + "),",
                IND1 + "1",
                ")"
        );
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
        return join(
                numeratorRef,
                IND1 + "/ " + denominatorRef
        );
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
