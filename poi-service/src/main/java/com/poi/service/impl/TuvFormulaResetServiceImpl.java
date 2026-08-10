package com.poi.service.impl;

import com.poi.entity.ExcelFile;
import com.poi.service.ExcelFileService;
import com.poi.service.TuvFormulaResetService;
import com.poi.service.tuv.TuvFormulaProgressReporter;
import lombok.extern.slf4j.Slf4j;
import org.apache.poi.ss.SpreadsheetVersion;
import org.apache.poi.ss.formula.FormulaShifter;
import org.apache.poi.ss.usermodel.Cell;
import org.apache.poi.ss.usermodel.CellStyle;
import org.apache.poi.ss.usermodel.CellType;
import org.apache.poi.ss.usermodel.FormulaError;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.ss.usermodel.Workbook;
import org.apache.poi.ss.usermodel.WorkbookFactory;
import org.apache.poi.xssf.usermodel.helpers.XSSFColumnShifter;
import org.apache.poi.ss.util.CellRangeAddress;
import org.apache.poi.ss.util.CellReference;
import org.apache.poi.ooxml.POIXMLDocumentPart;
import org.apache.poi.xssf.model.CalculationChain;
import org.apache.poi.xssf.usermodel.XSSFCell;
import org.apache.poi.xssf.usermodel.XSSFRow;
import org.apache.poi.xssf.usermodel.XSSFSheet;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.openxmlformats.schemas.spreadsheetml.x2006.main.CTCell;
import org.openxmlformats.schemas.spreadsheetml.x2006.main.CTCellFormula;
import org.openxmlformats.schemas.spreadsheetml.x2006.main.STCellFormulaType;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.UnsupportedEncodingException;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.nio.file.StandardOpenOption;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.lang.reflect.Method;
import java.util.HashSet;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

@Slf4j
@Service
public class TuvFormulaResetServiceImpl implements TuvFormulaResetService {

    /**
     * 宽表列与行范围约定（瓶颈删 T 周 / Allocate 处理）。<b>以下列与行上界常量须与业务一致</b>。
     * <p><b>列（POI 均为 0-based，与 Excel 字母列对应）</b>
     * <ul>
     *   <li>{@link #T_COL} = 19 → Excel <b>T</b> 列，逻辑上的「被删除列」。</li>
     *   <li>{@link #U_COL} = 20 → Excel <b>U</b> 列；删 T 后物理上应落到新 T 列。</li>
     *   <li>{@link #AZ_COL} = 129 → Excel <b>DZ</b> 列，宽表右边界（与代码中变量名 AZ 不一致，以 DZ 为准）。</li>
     *   <li>快照与列扫描：<b>T_COL ≤ 列 ≤ AZ_COL</b>（含 T、U…DZ）。</li>
     *   <li>数据区「从 U 起往左盖」的循环：<b>U_COL ≤ 列 ≤ AZ_COL</b>（不含仅 T 列一格的单独右移源，T 由前置删列语义/公式改写覆盖）。</li>
     * </ul>
     * <p><b>行（瓶颈「复制 T→U」与 #REF! 巡检）</b>
     * <ul>
     *   <li>仅处理 POI 行下标 <b>0～{@link #PROCESS_MAX_ROW_INDEX}</b>（含），即 Excel <b>第 1～2001 行</b>；超出部分不读不写 T/U 复制逻辑。</li>
     *   <li><b>表头区</b>：Excel 第 1～8 行 ⇒ POI 0～7；历史方法 {@link #applyStep4HeaderShift}、{@link #findHeaderColumns} 仍按第 8 行读表头。</li>
     *   <li>{@link #START_ROW_INDEX} = 8：数据区起始（Excel 第 9 行），仅用于未启用的「值左移」等辅助逻辑。</li>
     * </ul>
     * <p><b>与「整表物理删 T 列」</b>：第二步先删 T 列物理格，再将 U～DZ 左移 1 列（等价于删 T）。
     * xlsx 使用「手工逐格左移 + 保留 {@code <f>}」，避免 POI {@code Row#shiftCellsLeft} 把公式变成纯缓存值；
     * 公式引用更新仍走 {@link XSSFColumnShifter#updateFormulas}（与 {@link Sheet#shiftColumns} 相同）。
     * 右边界必须与业务宽表上界 {@link #AZ_COL} 一致。
     */
    private static final int T_COL = 19;
    private static final int U_COL = 20;
    private static final int AZ_COL = 129;
    /** 数据区起始行（POI），Excel 第 9 行；供预留的值左移等逻辑使用。 */
    private static final int START_ROW_INDEX = 8;
    /**
     * 瓶颈处理行上界（POI 0-based，<b>含</b>）：与 {@code sheet.getLastRowNum()} 取小后，复制 T→U、打印 T 公式、#REF! 基线/巡检均只遍历 {@code 0..本常量}。
     * 对应 Excel 第 1～{@code PROCESS_MAX_ROW_INDEX + 1} 行（当前为 1～2001 行）。
     */
    private static final int PROCESS_MAX_ROW_INDEX = 2000;

    /**
     * 诊断日志：对比 Excel 第 628～636 行（含 633/634），列 {@link #T_COL}～{@link #AZ_COL}。
     * 同时写入 {@link #ALLOCATE_DIAG_LOG_PATH} 与 slf4j/stdout，便于上传处理后排查「公式变值」。
     */
    private static final int DIAG_EXCEL_ROW_FROM = 628;
    private static final int DIAG_EXCEL_ROW_TO = 636;
    private static final Path ALLOCATE_DIAG_LOG_PATH = Paths.get("tmp/tuvFormulaReset/allocate_row_diag.log");

    /** 整列绝对引用 {@code $T:$T}（SUM($T:$T) 等）。 */
    private static final Pattern T_WHOLECOL_ABS = Pattern.compile("(?<![A-Za-z])\\$T:\\$T(?![A-Za-z0-9_])", Pattern.CASE_INSENSITIVE);
    /** 左端列绝对 {@code $T:T}；{@code $T:$T} 由 {@link #T_WHOLECOL_ABS} 先匹配。 */
    private static final Pattern T_WHOLECOL_LEFTABS = Pattern.compile("(?<![A-Za-z])\\$T:(\\$?)T(?![A-Za-z0-9_])", Pattern.CASE_INSENSITIVE);
    /** 整列相对 {@code T:T}、{@code T:$T}。 */
    private static final Pattern T_WHOLECOL_REL = Pattern.compile("(?<![A-Za-z\\$])T:(\\$?)T(?![A-Za-z0-9_])", Pattern.CASE_INSENSITIVE);
    /** 同列 T 上的行区域 {@code T10:T20}、{@code T$10:$T20} 等（避免只替前半段把公式写坏）。 */
    private static final Pattern T_SAMECOL_ROW_RANGE = Pattern.compile(
            "(?<![A-Za-z\\$])T(\\$?)(\\d+):(\\$?)T(\\$?)(\\d+)(?![0-9])", Pattern.CASE_INSENSITIVE);
    /**
     * 仅「相对列 T + 行号」（如 T142、T$142）；不误伤 AT；列绝对 {@code $T142}、{@code $T$142} 不改（与整列 {@code $T:$T} 区分）。
     */
    /** 单格相对列 T+行号；不含其后为 {@code :} 的「同行区」前半（交给 {@link #T_SAMECOL_ROW_RANGE}）。 */
    private static final Pattern T_CELL_RELATIVE_COL_REF = Pattern.compile("(?<![A-Za-z\\$])([Tt])(\\$?)(\\d+)(?!:)");

    @Autowired
    private ExcelFileService excelFileService;

    @Override
    public Map<String, Object> calculateAndResetFormula(MultipartFile file) throws Exception {
        return calculateAndResetFormula(file, 1, 1, true);
    }

    @Override
    public Map<String, Object> calculateAndResetFormula(MultipartFile file, int startSheetNumber, int endSheetNumber) throws Exception {
        return calculateAndResetFormula(file, startSheetNumber, endSheetNumber, true);
    }

    @Override
    public Map<String, Object> calculateAndResetFormula(
            MultipartFile file,
            int startSheetNumber,
            int endSheetNumber,
            boolean printTColumnFormulasBeforeProcess) throws Exception {
        return calculateAndResetFormula(
                file.getBytes(),
                file.getOriginalFilename(),
                startSheetNumber,
                endSheetNumber,
                TuvFormulaProgressReporter.noop(),
                printTColumnFormulasBeforeProcess);
    }

    @Override
    public Map<String, Object> calculateAndResetFormula(
            byte[] bytes,
            String originalFilename,
            int startSheetNumber,
            int endSheetNumber,
            TuvFormulaProgressReporter progress,
            boolean printTColumnFormulasBeforeProcess) throws Exception {
        if (progress == null) {
            progress = TuvFormulaProgressReporter.noop();
        }
        if (bytes == null || bytes.length == 0) {
            throw new IllegalArgumentException("文件为空，请选择有效的 Excel 文件后重试");
        }

        Workbook workbook = null;
        try {
            reportProgress(progress, 5, "正在解析 Excel…");
            try {
                workbook = WorkbookFactory.create(new ByteArrayInputStream(bytes));
            } catch (Exception parseEx) {
                log.warn("POI 解析失败：fileName={}, size={}, parseEx={}",
                        originalFilename, bytes.length, parseEx.toString(), parseEx);
                throw new IllegalArgumentException("文件无法被 POI 解析，请确认上传的是正常的 .xlsx/.xls（可能已损坏或内容不是 Excel）。");
            }

            if (startSheetNumber < 1 || endSheetNumber < 1) {
                throw new IllegalArgumentException("工作表序号必须从 1 开始");
            }
            if (endSheetNumber < startSheetNumber) {
                throw new IllegalArgumentException("结束工作表不能小于起始工作表");
            }
            int totalSheets = workbook.getNumberOfSheets();
            int effectiveStartSheetNumber = Math.min(startSheetNumber, totalSheets == 0 ? 1 : totalSheets);
            int effectiveEndSheetNumber = Math.min(endSheetNumber, totalSheets);

            if (totalSheets <= 0 || effectiveStartSheetNumber > effectiveEndSheetNumber) {
                reportProgress(progress, 20, "工作簿中没有命中的 sheet，输出原文件");
            } else {
                reportProgress(progress, 12, "已打开工作簿，准备处理第 " + effectiveStartSheetNumber + " 到第 " + effectiveEndSheetNumber + " 个工作表");
                logAllocateDiagnosticSessionStart(originalFilename, effectiveStartSheetNumber, effectiveEndSheetNumber);

                if (printTColumnFormulasBeforeProcess) {
                    printTColumnFormulasToStdout(workbook, effectiveStartSheetNumber, effectiveEndSheetNumber);
                }
                // 仅处理命中范围的 sheet；其它 sheet 不修改
                processSheetRange(workbook, effectiveStartSheetNumber, effectiveEndSheetNumber, progress);
            }

            reportProgress(progress, 88, "正在写出 Excel…");
            // 打开文件时由 Excel 全量重算公式；否则可能沿用旧缓存或“手动重算”行为，表现为必须点进单元格再失焦才出结果
            workbook.setForceFormulaRecalculation(true);
            removeXssfCalculationChainSafely(workbook);
            ByteArrayOutputStream outputStream = new ByteArrayOutputStream();
            workbook.write(outputStream);
            byte[] outBytes = outputStream.toByteArray();

            String processedName = buildProcessedFileName(originalFilename);
            MultipartFile processedFile = new ProcessedMultipartFile(processedName, outBytes);

            reportProgress(progress, 94, "正在保存到服务器…");
            Integer fileId = excelFileService.uploadFile(processedFile, "tuv_formula_reset");
            Map<String, Object> result = new HashMap<>();
            result.put("file_id", fileId);
            result.put("file_name", processedName);
            reportProgress(progress, 100, "完成");
            return result;
        } finally {
            if (workbook != null) {
                try {
                    workbook.close();
                } catch (Exception ignore) {
                    // ignore
                }
            }
        }
    }

    /**
     * 在改表前将命中 sheet 范围内 T 列公式打印到 {@link System#out}，便于与 Allocate 上传同一流程对照。
     * 每行含：原公式 + 与「复制到 U 列」一致的 {@link #rewriteColumnTToUInFormula(String)} 转换结果。
     */
    private static void printTColumnFormulasToStdout(Workbook workbook, int startSheetNumber, int endSheetNumber) {
        System.out.println("=== [瓶颈/T列公式·处理前] sheet " + startSheetNumber + "～" + endSheetNumber + " ===");
        for (int sheetNumber = startSheetNumber; sheetNumber <= endSheetNumber; sheetNumber++) {
            int sheetIndex = sheetNumber - 1;
            Sheet sheet = workbook.getSheetAt(sheetIndex);
            String sheetName = sheet.getSheetName();
            int endR = Math.min(sheet.getLastRowNum(), PROCESS_MAX_ROW_INDEX);
            for (int r = 0; r <= endR; r++) {
                Row row = sheet.getRow(r);
                if (row == null) {
                    continue;
                }
                Cell cell = row.getCell(T_COL);
                if (cell == null || cell.getCellType() != CellType.FORMULA) {
                    continue;
                }
                int excelRow = r + 1;
                String formula;
                try {
                    formula = cell.getCellFormula();
                } catch (RuntimeException ex) {
                    formula = "<读取失败: " + ex.getMessage() + ">";
                }
                String converted = formula.startsWith("<读取失败")
                        ? formula
                        : rewriteColumnTToUInFormula(formula);
                System.out.println("sheet=" + sheetName + "\trow=" + excelRow + "\t原=" + formula + "\t->\t转换后=" + converted);
            }
        }
        System.out.println("=== [瓶颈/T列公式·结束] ===");
    }

    private void processSheetRange(Workbook workbook, int startSheetNumber, int endSheetNumber, TuvFormulaProgressReporter progress) {
        int total = endSheetNumber - startSheetNumber + 1;
        for (int sheetNumber = startSheetNumber; sheetNumber <= endSheetNumber; sheetNumber++) {
            int sheetIndex = sheetNumber - 1;
            String sheetName = workbook.getSheetName(sheetIndex);
            int offset = sheetNumber - startSheetNumber;
            int basePercent = 12 + (offset * 73 / total);
            int endPercent = 12 + ((offset + 1) * 73 / total);
            reportProgress(progress, basePercent, "正在处理第 " + sheetNumber + " 个工作表：" + sheetName);
            verifyCollectClearAndRefill(workbook, sheetIndex, progress, basePercent, endPercent, offset + 1, sheetNumber, total);
        }
    }

    private String buildProcessedFileName(String originalFilename) {
        String fileName = (originalFilename == null || originalFilename.trim().isEmpty()) ? "excel.xlsx" : originalFilename.trim();
        int dot = fileName.lastIndexOf('.');
        LocalDate now = LocalDate.now();
        String datePart = now.getYear() + "." + now.getMonthValue() + "." + now.getDayOfMonth();
        if (dot <= 0 || dot == fileName.length() - 1) {
            return fileName + "_" + datePart;
        }
        String base = fileName.substring(0, dot);
        String ext = fileName.substring(dot);
        return base + "_" + datePart + ext;
    }

    private void verifyCollectClearAndRefill(
            Workbook workbook,
            int sheetIndex,
            TuvFormulaProgressReporter rep,
            int basePercent,
            int endPercent,
            int currentSheetOrder,
            int currentSheetNumber,
            int totalSheetCount) {
        Sheet sheet = workbook.getSheetAt(sheetIndex);
        if (sheet == null) {
            return;
        }

        int lastRow = Math.min(sheet.getLastRowNum(), PROCESS_MAX_ROW_INDEX);

        logAllocateRowDiagnostic(sheet, "BEFORE_MATERIALIZE");

        reportProgress(rep, scaledPercent(basePercent, endPercent, 0.02),
                "第 " + currentSheetNumber + " 个表：展开宽表共享公式（" + colLetter(T_COL) + "～" + colLetter(AZ_COL) + "）…");
        int numericNoFormula = countWideTableNumericWithoutFormula(sheet, lastRow);
        if (numericNoFormula > 0) {
            log.warn("[Allocate] 源表宽表存在 {} 个「仅有数值、无公式」单元格（处理不会自动改成公式），sheet={}",
                    numericNoFormula, sheet.getSheetName());
            emitAllocateDiag("[Allocate诊断] 源表 numeric无f=" + numericNoFormula
                    + "（上传前即存在，非删列步骤写入） sheet=" + sheet.getSheetName());
        }
        MaterializeStats ghostStats = new MaterializeStats();
        if (sheet instanceof XSSFSheet) {
            ghostStats = expandSharedFormulaGhostCells((XSSFSheet) sheet, lastRow);
            log.info("[Allocate] 共享公式组补全 ghost 格 sheet={} filled={} skippedNumeric={} skippedError={}",
                    sheet.getSheetName(), ghostStats.expanded, ghostStats.skippedArray, ghostStats.skippedError);
        }
        MaterializeStats matStats = materializeStandaloneFormulasInWideTable(sheet, lastRow);
        log.info("[Allocate] 共享公式展开完成 sheet={} ghostFilled={} expanded={} skippedArray={} skippedEmpty={} skippedError={}",
                sheet.getSheetName(), ghostStats.expanded, matStats.expanded, matStats.skippedArray, matStats.skippedEmpty,
                matStats.skippedError);

        logAllocateRowDiagnostic(sheet, "AFTER_MATERIALIZE");

        reportProgress(rep, scaledPercent(basePercent, endPercent, 0.08),
                "第一步：复制 T 列公式到 U 列…（第 " + currentSheetNumber + " 个）");
        copyTColumnFormulaToUColumn(sheet, lastRow);

        logAllocateRowDiagnostic(sheet, "AFTER_STEP1");

        reportProgress(rep, scaledPercent(basePercent, endPercent, 0.45),
                "第二步：删除 T 列（仅本表 " + sheet.getSheetName() + " 左移 U～" + colLetter(AZ_COL)
                        + "；POI 仍会遍历整本工作簿修正跨表公式，故多 sheet 或大公式时此处可能较慢）…");
        // 先物理移除 T 列，再左移 U～DZ；xlsx 不用 shiftCellsLeft（易丢 <f>），仅复用 POI 的公式引用平移。
        removePhysicalCellsInColumn(sheet, T_COL);
        try {
            runDeleteTColumnStep2WithConsoleProgress(sheet, lastRow);
        } catch (RuntimeException ex) {
            throw new IllegalStateException(
                    "删除 T 列失败（左移 U～DZ）：sheet=" + sheet.getSheetName() + ", err=" + ex.getMessage(), ex);
        }

        logAllocateRowDiagnostic(sheet, "AFTER_STEP2");

        reportProgress(rep, endPercent,
                "第 " + currentSheetNumber + " 个工作表处理完成（" + currentSheetOrder + "/" + totalSheetCount + "）");
    }

    private static void logAllocateDiagnosticSessionStart(String originalFilename, int startSheet, int endSheet) {
        try {
            Path parent = ALLOCATE_DIAG_LOG_PATH.getParent();
            if (parent != null) {
                Files.createDirectories(parent);
            }
            Files.deleteIfExists(ALLOCATE_DIAG_LOG_PATH);
        } catch (IOException e) {
            log.warn("清空 Allocate 诊断文件失败: {}", e.toString());
        }
        String line = "======== Allocate 诊断会话 " + LocalDateTime.now().format(DateTimeFormatter.ISO_LOCAL_DATE_TIME)
                + " file=" + (originalFilename == null ? "?" : originalFilename)
                + " sheets=" + startSheet + ".." + endSheet
                + " diagRows=Excel" + DIAG_EXCEL_ROW_FROM + "-" + DIAG_EXCEL_ROW_TO
                + " logFile=" + ALLOCATE_DIAG_LOG_PATH.toAbsolutePath() + " ========";
        log.info(line);
        System.out.println(line);
        appendAllocateDiagLine(line);
    }

    /**
     * 分阶段输出宽表诊断：每行汇总 + 633/634 逐列明细（POI 类型、XML {@code <f>}/{@code si}、缓存 {@code <v>}）。
     */
    private static void logAllocateRowDiagnostic(Sheet sheet, String phase) {
        String header = String.format(
                "=== [Allocate诊断] phase=%s sheet=%s Excel行%d-%d 列%s-%s ===",
                phase, sheet.getSheetName(), DIAG_EXCEL_ROW_FROM, DIAG_EXCEL_ROW_TO,
                colLetter(T_COL), colLetter(AZ_COL));
        emitAllocateDiag(header);
        for (int excelRow = DIAG_EXCEL_ROW_FROM; excelRow <= DIAG_EXCEL_ROW_TO; excelRow++) {
            logAllocateOneExcelRow(sheet, phase, excelRow);
        }
    }

    private static void logAllocateOneExcelRow(Sheet sheet, String phase, int excelRow) {
        int poiRow = excelRow - 1;
        Row row = sheet.getRow(poiRow);
        int formulaCells = 0;
        int numericWithF = 0;
        int numericNoF = 0;
        int blankCells = 0;
        int sharedSiCells = 0;
        int arrayGroupCells = 0;
        int otherCells = 0;

        boolean detailRow = excelRow == 633 || excelRow == 634;
        for (int c = T_COL; c <= AZ_COL; c++) {
            Cell cell = row == null ? null : row.getCell(c);
            CellDiag diag = CellDiag.analyze(cell);
            switch (diag.bucket) {
                case FORMULA:
                    formulaCells++;
                    break;
                case NUMERIC_NO_F:
                    numericNoF++;
                    break;
                case NUMERIC_WITH_F:
                    numericWithF++;
                    break;
                case BLANK:
                    blankCells++;
                    break;
                case OTHER:
                    otherCells++;
                    break;
                default:
                    break;
            }
            if (diag.sharedSi) {
                sharedSiCells++;
            }
            if (diag.arrayFormulaGroup) {
                arrayGroupCells++;
            }
            if (detailRow && (cell != null || c <= T_COL + 12)) {
                emitAllocateDiag(String.format(
                        "[Allocate诊断] phase=%s excelRow=%d %s",
                        phase, excelRow, diag.format(colLetter(c) + excelRow)));
            }
        }

        String summary = String.format(
                "[Allocate诊断] phase=%s excelRow=%d 汇总(%s~%s): formula=%d numeric无f仅缓存值=%d numeric仍有f=%d blank=%d other=%d sharedSi=%d arrayGroup=%d",
                phase, excelRow, colLetter(T_COL), colLetter(AZ_COL),
                formulaCells, numericNoF, numericWithF, blankCells, otherCells, sharedSiCells, arrayGroupCells);
        emitAllocateDiag(summary);
        if (numericNoF > 0 && formulaCells == 0 && excelRow >= 632) {
            emitAllocateDiag(String.format(
                    "[Allocate诊断] phase=%s excelRow=%d 注意: T列以右全部为「无<f>的数值格」，Excel 中会显示为纯值（常见于共享公式断链）",
                    phase, excelRow));
        }
    }

    private static void emitAllocateDiag(String line) {
        log.info(line);
        System.out.println(line);
        appendAllocateDiagLine(line);
    }

    private static void appendAllocateDiagLine(String line) {
        try {
            Path parent = ALLOCATE_DIAG_LOG_PATH.getParent();
            if (parent != null) {
                Files.createDirectories(parent);
            }
            Files.write(
                    ALLOCATE_DIAG_LOG_PATH,
                    (line + System.lineSeparator()).getBytes(StandardCharsets.UTF_8),
                    StandardOpenOption.CREATE,
                    StandardOpenOption.APPEND);
        } catch (IOException e) {
            log.warn("写入 Allocate 诊断文件失败 path={}: {}", ALLOCATE_DIAG_LOG_PATH, e.toString());
        }
    }

    private static String truncateDiag(String s, int max) {
        if (s == null) {
            return "";
        }
        String t = s.replace('\n', ' ').replace('\r', ' ');
        return t.length() <= max ? t : t.substring(0, max) + "…";
    }

    private static final class CellDiag {
        enum Bucket { FORMULA, NUMERIC_NO_F, NUMERIC_WITH_F, BLANK, OTHER }

        final Bucket bucket;
        final boolean sharedSi;
        final boolean arrayFormulaGroup;
        final String poiType;
        final String xmlHasF;
        final String xmlFormulaType;
        final String xmlSi;
        final String xmlFText;
        final String hasV;
        final String vPreview;
        final String poiFormula;

        private CellDiag(
                Bucket bucket,
                boolean sharedSi,
                boolean arrayFormulaGroup,
                String poiType,
                String xmlHasF,
                String xmlFormulaType,
                String xmlSi,
                String xmlFText,
                String hasV,
                String vPreview,
                String poiFormula) {
            this.bucket = bucket;
            this.sharedSi = sharedSi;
            this.arrayFormulaGroup = arrayFormulaGroup;
            this.poiType = poiType;
            this.xmlHasF = xmlHasF;
            this.xmlFormulaType = xmlFormulaType;
            this.xmlSi = xmlSi;
            this.xmlFText = xmlFText;
            this.hasV = hasV;
            this.vPreview = vPreview;
            this.poiFormula = poiFormula;
        }

        static CellDiag analyze(Cell cell) {
            if (cell == null) {
                return new CellDiag(Bucket.BLANK, false, false, "null", "no", "", "", "", "no", "", "");
            }
            boolean arrayFormulaGroup = cell.isPartOfArrayFormulaGroup();
            CellType type = cell.getCellType();
            String poiType = type.name();
            boolean xmlF = false;
            String xmlFormulaType = "";
            String xmlSi = "";
            String xmlFText = "";
            boolean hasV = false;
            String vPreview = "";
            if (cell instanceof XSSFCell) {
                CTCell ct = ((XSSFCell) cell).getCTCell();
                hasV = ct.isSetV();
                if (hasV) {
                    vPreview = truncateDiag(ct.getV(), 48);
                }
                if (ct.isSetF()) {
                    xmlF = true;
                    CTCellFormula f = ct.getF();
                    if (f.isSetT()) {
                        xmlFormulaType = String.valueOf(f.getT());
                    }
                    if (f.isSetSi()) {
                        xmlSi = String.valueOf(f.getSi());
                    }
                    String fv = f.getStringValue();
                    xmlFText = fv == null || fv.isEmpty() ? "<shared主从空串>" : truncateDiag(fv, 72);
                }
            }
            String poiFormula = "";
            if (type == CellType.FORMULA) {
                try {
                    poiFormula = truncateDiag(cell.getCellFormula(), 72);
                } catch (RuntimeException ex) {
                    poiFormula = "<getCellFormula失败:" + truncateDiag(ex.getMessage(), 40) + ">";
                }
            }
            Bucket bucket;
            if (type == CellType.FORMULA) {
                bucket = Bucket.FORMULA;
            } else if (type == CellType.NUMERIC) {
                bucket = xmlF ? Bucket.NUMERIC_WITH_F : Bucket.NUMERIC_NO_F;
            } else if (type == CellType.BLANK) {
                bucket = Bucket.BLANK;
            } else {
                bucket = Bucket.OTHER;
            }
            return new CellDiag(
                    bucket,
                    xmlF && !xmlSi.isEmpty(),
                    arrayFormulaGroup,
                    poiType,
                    xmlF ? "yes" : "no",
                    xmlFormulaType,
                    xmlSi.isEmpty() ? "-" : xmlSi,
                    xmlFText,
                    hasV ? "yes" : "no",
                    vPreview,
                    poiFormula);
        }

        String format(String address) {
            return String.format(
                    "%s poiType=%s bucket=%s arrayGroup=%s xmlHasF=%s xmlFormulaType=%s si=%s fText=%s hasV=%s v=%s poiFormula=%s",
                    address, poiType, bucket, arrayFormulaGroup, xmlHasF, xmlFormulaType, xmlSi, xmlFText, hasV, vPreview, poiFormula);
        }
    }

    private int scaledPercent(int start, int end, double ratio) {
        if (end <= start) {
            return end;
        }
        double safeRatio = Math.max(0d, Math.min(1d, ratio));
        return start + (int) Math.round((end - start) * safeRatio);
    }

    /**
     * 统计宽表内「POI 读到的 NUMERIC 且 XML 无 {@code <f>}」格数（上传前即存在，不是删列写进去的）。
     */
    private static int countWideTableNumericWithoutFormula(Sheet sheet, int lastDataRow) {
        int rowLimit = Math.max(7, lastDataRow);
        int count = 0;
        for (int r = 0; r <= rowLimit; r++) {
            Row row = sheet.getRow(r);
            if (row == null) {
                continue;
            }
            for (int c = T_COL; c <= AZ_COL; c++) {
                Cell cell = row.getCell(c);
                if (cell == null || cell.getCellType() != CellType.NUMERIC) {
                    continue;
                }
                if (cell instanceof XSSFCell && ((XSSFCell) cell).getCTCell().isSetF()) {
                    continue;
                }
                count++;
            }
        }
        return count;
    }

    /**
     * Excel 共享公式常只在主格写 {@code <c>}，同行其它行在界面有显示但 XML 无格（ghost）。
     * 按 {@link XSSFSheet#getSharedFormula(int)} 的 {@code ref} 范围补全为独立公式。
     */
    private static MaterializeStats expandSharedFormulaGhostCells(XSSFSheet sheet, int lastDataRow) {
        MaterializeStats stats = new MaterializeStats();
        int rowLimit = Math.max(7, lastDataRow);
        Set<Integer> siSet = collectSharedFormulaIndexes(sheet, rowLimit);
        for (int si : siSet) {
            try {
                CTCellFormula shared = sheet.getSharedFormula(si);
                if (shared == null || !shared.isSetRef()) {
                    continue;
                }
                String ref = shared.getRef();
                CellRangeAddress range = CellRangeAddress.valueOf(ref);
                int firstR = Math.max(0, range.getFirstRow());
                int lastR = Math.min(rowLimit, range.getLastRow());
                int firstC = Math.max(T_COL, range.getFirstColumn());
                int lastC = Math.min(AZ_COL, range.getLastColumn());
                log.info("[Allocate] 处理共享公式组 si={} ref={} 行{}-{} 列{}-{} sheet={}",
                        si, ref, firstR + 1, lastR + 1, colLetter(firstC), colLetter(lastC), sheet.getSheetName());

                for (int c = firstC; c <= lastC; c++) {
                    int anchorPoiRow = -1;
                    String anchorFormula = null;
                    for (int ar = range.getFirstRow(); ar <= range.getLastRow(); ar++) {
                        Row row = sheet.getRow(ar);
                        if (row == null) {
                            continue;
                        }
                        Cell cell = row.getCell(c);
                        if (cell == null || cell.getCellType() != CellType.FORMULA) {
                            continue;
                        }
                        String f = readFormulaTextForCopy(cell);
                        if (f != null && !f.trim().isEmpty()) {
                            anchorPoiRow = ar;
                            anchorFormula = f;
                            break;
                        }
                    }
                    if (anchorFormula == null) {
                        String master = shared.getStringValue();
                        if (master != null && !master.trim().isEmpty()) {
                            anchorFormula = master;
                            anchorPoiRow = range.getFirstRow();
                        }
                    }
                    if (anchorFormula == null || anchorPoiRow < 0) {
                        continue;
                    }
                    int anchorExcelRow = anchorPoiRow + 1;
                    for (int r = firstR; r <= lastR; r++) {
                        Row row = sheet.getRow(r);
                        if (row == null) {
                            row = sheet.createRow(r);
                        }
                        Cell existing = row.getCell(c);
                        if (existing != null) {
                            if (existing.getCellType() == CellType.NUMERIC
                                    && !(existing instanceof XSSFCell && ((XSSFCell) existing).getCTCell().isSetF())) {
                                stats.skippedArray++;
                                continue;
                            }
                            if (existing.getCellType() == CellType.FORMULA) {
                                CTCell ct = existing instanceof XSSFCell ? ((XSSFCell) existing).getCTCell() : null;
                                if (ct != null && ct.isSetF() && !ct.getF().isSetSi()) {
                                    continue;
                                }
                            }
                        }
                        String targetFormula = shiftFormulaRowRefs(anchorFormula, anchorExcelRow, r + 1);
                        Cell dst = existing != null ? existing : row.createCell(c);
                        setXssfCellFormulaRaw((XSSFCell) dst, targetFormula);
                        stats.expanded++;
                    }
                }
            } catch (RuntimeException ex) {
                stats.skippedError++;
                log.warn("共享公式组补全失败 si={} sheet={} err={}", si, sheet.getSheetName(), ex.toString());
            }
        }
        return stats;
    }

    private static Set<Integer> collectSharedFormulaIndexes(XSSFSheet sheet, int rowLimit) {
        Set<Integer> siSet = new HashSet<>();
        for (int r = 0; r <= rowLimit; r++) {
            Row row = sheet.getRow(r);
            if (row == null) {
                continue;
            }
            for (int c = T_COL; c <= AZ_COL; c++) {
                Cell cell = row.getCell(c);
                if (!(cell instanceof XSSFCell)) {
                    continue;
                }
                CTCell ct = ((XSSFCell) cell).getCTCell();
                if (!ct.isSetF()) {
                    continue;
                }
                CTCellFormula f = ct.getF();
                if (f.isSetSi()) {
                    siSet.add((int) f.getSi());
                }
            }
        }
        return siSet;
    }

    /** 将公式中与「锚点行」相同的行号引用改为目标行（如 634→633 的 U634→U633）。 */
    private static String shiftFormulaRowRefs(String formula, int anchorExcelRow, int targetExcelRow) {
        if (formula == null || anchorExcelRow == targetExcelRow) {
            return formula;
        }
        Pattern p = Pattern.compile("((?:\\$?[A-Za-z]{1,3}\\$?))" + anchorExcelRow + "\\b");
        Matcher m = p.matcher(formula);
        StringBuilder sb = new StringBuilder();
        while (m.find()) {
            m.appendReplacement(sb, Matcher.quoteReplacement(m.group(1) + targetExcelRow));
        }
        m.appendTail(sb);
        return sb.toString();
    }

    /**
     * 删列前将宽表（{@link #T_COL}～{@link #AZ_COL}）内共享公式/带 {@code si} 的从属格展开为独立 {@code <f>}。
     * <p>否则 {@link Sheet#shiftColumns} 后常见只剩缓存 {@code <v>}，Excel 中表现为「纯数值、无公式」。</p>
     * <p>失败则只记日志并跳过该格，绝不 {@link Cell#setCellValue(double)} 补偿。</p>
     */
    private static MaterializeStats materializeStandaloneFormulasInWideTable(Sheet sheet, int lastDataRow) {
        MaterializeStats stats = new MaterializeStats();
        int rowLimit = Math.max(7, lastDataRow);
        boolean xssf = sheet.getWorkbook() instanceof XSSFWorkbook;
        for (int r = 0; r <= rowLimit; r++) {
            Row row = sheet.getRow(r);
            if (row == null) {
                continue;
            }
            for (int c = T_COL; c <= AZ_COL; c++) {
                Cell cell = row.getCell(c);
                if (!needsFormulaMaterialize(cell)) {
                    continue;
                }
                if (cell.isPartOfArrayFormulaGroup()) {
                    stats.skippedArray++;
                    continue;
                }
                try {
                    String formula = cell.getCellFormula();
                    if (formula == null || formula.trim().isEmpty()) {
                        stats.skippedEmpty++;
                        continue;
                    }
                    if (xssf && cell instanceof XSSFCell) {
                        setXssfCellFormulaRaw((XSSFCell) cell, formula);
                    } else {
                        cell.setCellFormula(formula);
                    }
                    stats.expanded++;
                } catch (RuntimeException ex) {
                    stats.skippedError++;
                    log.warn("展开共享公式失败，已跳过（不改为数值）sheet={} cell={} err={}",
                            sheet.getSheetName(), safeCellAddress(cell), ex.toString());
                }
            }
        }
        return stats;
    }

    /** 公式格，或 xlsx 中带 {@code si}/shared 的 {@code <f>}（删列前 POI 可能仍标为 FORMULA）。 */
    private static boolean needsFormulaMaterialize(Cell cell) {
        if (cell == null) {
            return false;
        }
        if (cell.getCellType() == CellType.FORMULA) {
            return true;
        }
        if (cell instanceof XSSFCell) {
            CTCell ct = ((XSSFCell) cell).getCTCell();
            if (!ct.isSetF()) {
                return false;
            }
            CTCellFormula f = ct.getF();
            return f.isSetSi()
                    || (f.isSetT() && STCellFormulaType.SHARED.equals(f.getT()));
        }
        return false;
    }

    private static String safeCellAddress(Cell cell) {
        try {
            return cell.getAddress().formatAsString();
        } catch (RuntimeException ex) {
            return "r" + cell.getRowIndex() + "c" + cell.getColumnIndex();
        }
    }

    private static final class MaterializeStats {
        int expanded;
        /** 复用：跳过数组公式 / 保留源表纯数值格 */
        int skippedArray;
        int skippedEmpty;
        int skippedError;
    }

    /**
     * 在负向 {@link Sheet#shiftColumns} 之前移除指定列上已有单元格，避免写出时
     * {@code XSSFRow.fixupCTCells} / {@code CTRowImpl.removeC} 出现 {@link IndexOutOfBoundsException}。
     */
    private static void removePhysicalCellsInColumn(Sheet sheet, int columnIndex) {
        for (Row row : sheet) {
            if (row == null) {
                continue;
            }
            Cell cell = row.getCell(columnIndex);
            if (cell != null) {
                row.removeCell(cell);
            }
        }
    }

    /**
     * shiftColumns 后计算链常与单元格位移不一致；写出前移除 calculationChain，Excel 打开后会按工作簿重算（已设 force recalc）。
     */
    private static void removeXssfCalculationChainSafely(Workbook workbook) {
        if (!(workbook instanceof XSSFWorkbook)) {
            return;
        }
        XSSFWorkbook xwb = (XSSFWorkbook) workbook;
        CalculationChain chain = xwb.getCalculationChain();
        if (chain == null) {
            return;
        }
        try {
            Method removeRelation = POIXMLDocumentPart.class.getDeclaredMethod("removeRelation", POIXMLDocumentPart.class);
            removeRelation.setAccessible(true);
            removeRelation.invoke(xwb, chain);
        } catch (ReflectiveOperationException e) {
            log.warn("移除 XSSF calculationChain 失败，若写出仍报错可升级 POI 或检查文件: {}", e.toString());
        } catch (RuntimeException e) {
            log.warn("移除 XSSF calculationChain 失败: {}", e.toString());
        }
    }

    /**
     * Allocate 第二步：删 T 后左移 U～DZ。xlsx 用手工搬格保留公式；公式引用更新仍走 {@link XSSFColumnShifter}。
     */
    private static void runDeleteTColumnStep2WithConsoleProgress(Sheet sheet, int lastDataRow) {
        String sheetName = sheet.getSheetName();
        System.out.println("[Allocate·第二步] 开始删 T 并左移 U～" + colLetter(AZ_COL) + " sheet=" + sheetName
                + " (xlsx=手工保留公式, 非xlsx=shiftColumns)");
        AtomicBoolean finished = new AtomicBoolean(false);
        long t0 = System.currentTimeMillis();
        Thread heartbeat = new Thread(() -> {
            while (!finished.get()) {
                try {
                    Thread.sleep(5000);
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                    return;
                }
                if (finished.get()) {
                    return;
                }
                long sec = (System.currentTimeMillis() - t0) / 1000;
                System.out.println("[Allocate·第二步进度] sheet=" + sheetName + " 仍在处理，已耗时 " + sec + "s …");
            }
        }, "allocate-step2-console");
        heartbeat.setDaemon(true);
        heartbeat.start();
        try {
            if (sheet instanceof XSSFSheet) {
                deleteTColumnShiftLeftXssfPreservingFormulas((XSSFSheet) sheet, lastDataRow);
            } else {
                sheet.shiftColumns(U_COL, AZ_COL, -1);
            }
        } finally {
            finished.set(true);
            heartbeat.interrupt();
            try {
                heartbeat.join(2000);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
            long elapsedMs = System.currentTimeMillis() - t0;
            System.out.println("[Allocate·第二步] 结束 sheet=" + sheetName + " 耗时 " + elapsedMs + "ms");
        }
    }

    /**
     * 替代 {@link Sheet#shiftColumns} 中的 {@code Row.shiftCellsLeft}：逐格复制并保留 {@code <f>}，
     * 再调用与 {@link XSSFSheet#shiftColumns} 相同的公式/合并区/超链接/名称引用更新。
     */
    private static void deleteTColumnShiftLeftXssfPreservingFormulas(XSSFSheet sheet, int lastDataRow) {
        ManualShiftStats shiftStats = manualShiftColumnsLeft(sheet, lastDataRow, U_COL, AZ_COL);
        log.info("[Allocate] 第二步手工左移 sheet={} moved={} clearedDst={} skippedArray={}",
                sheet.getSheetName(), shiftStats.moved, shiftStats.clearedDst, shiftStats.skippedArray);

        XSSFWorkbook workbook = sheet.getWorkbook();
        int sheetIndex = workbook.getSheetIndex(sheet);
        FormulaShifter formulaShifter = FormulaShifter.createForColumnShift(
                sheetIndex,
                sheet.getSheetName(),
                U_COL,
                AZ_COL,
                -1,
                SpreadsheetVersion.EXCEL2007);
        XSSFColumnShifter columnShifter = new XSSFColumnShifter(sheet);
        columnShifter.shiftMergedRegions(U_COL, AZ_COL, -1);
        columnShifter.updateFormulas(formulaShifter);
        columnShifter.updateConditionalFormatting(formulaShifter);
        columnShifter.updateHyperlinks(formulaShifter);
        columnShifter.updateNamedRanges(formulaShifter);
        rebuildXssfSheetRowsIfPossible(sheet);
    }

    /**
     * 将 {@code startCol..endCol} 每格搬到左侧一列（{@code c -> c-1}），公式用 {@link #setXssfCellFormulaRaw} 写入。
     */
    private static ManualShiftStats manualShiftColumnsLeft(Sheet sheet, int lastDataRow, int startCol, int endCol) {
        ManualShiftStats stats = new ManualShiftStats();
        int rowLimit = Math.min(Math.max(7, lastDataRow), PROCESS_MAX_ROW_INDEX);
        boolean xssf = sheet.getWorkbook() instanceof XSSFWorkbook;
        for (int r = 0; r <= rowLimit; r++) {
            Row row = sheet.getRow(r);
            if (row == null) {
                continue;
            }
            for (int c = startCol; c <= endCol; c++) {
                Cell src = row.getCell(c);
                int dstCol = c - 1;
                if (src == null) {
                    Cell orphan = row.getCell(dstCol);
                    if (orphan != null) {
                        row.removeCell(orphan);
                        stats.clearedDst++;
                    }
                    continue;
                }
                if (src.isPartOfArrayFormulaGroup()) {
                    stats.skippedArray++;
                    log.warn("手工左移跳过数组公式格 sheet={} cell={}", sheet.getSheetName(), safeCellAddress(src));
                    continue;
                }
                Cell dst = row.getCell(dstCol);
                if (dst == null) {
                    dst = row.createCell(dstCol);
                }
                copyCellPreservingFormula(src, dst, xssf);
                row.removeCell(src);
                stats.moved++;
            }
        }
        return stats;
    }

    /**
     * 将源格内容写入目标格；公式格保留 {@code <f>} 文本，读不出公式则留空（不写入缓存数值）。
     */
    private static void copyCellPreservingFormula(Cell src, Cell dst, boolean xssf) {
        if (src == null || dst == null) {
            return;
        }
        CellStyle style = src.getCellStyle();
        if (style != null) {
            dst.setCellStyle(style);
        }
        CellType type = src.getCellType();
        if (type == CellType.FORMULA || hasFormulaElement(src)) {
            String formula = readFormulaTextForCopy(src);
            if (formula != null && !formula.trim().isEmpty()) {
                if (xssf && dst instanceof XSSFCell) {
                    setXssfCellFormulaRaw((XSSFCell) dst, formula);
                } else {
                    dst.setCellFormula(formula);
                }
                return;
            }
            log.warn("手工左移：公式格读不出公式文本，保留为空不改为数值 src={}", safeCellAddress(src));
            dst.setBlank();
            return;
        }
        switch (type) {
            case NUMERIC:
                dst.setCellValue(src.getNumericCellValue());
                break;
            case STRING:
                dst.setCellValue(src.getStringCellValue());
                break;
            case BOOLEAN:
                dst.setCellValue(src.getBooleanCellValue());
                break;
            case ERROR:
                dst.setCellErrorValue(src.getErrorCellValue());
                break;
            case BLANK:
            default:
                dst.setBlank();
                break;
        }
    }

    private static boolean hasFormulaElement(Cell cell) {
        if (!(cell instanceof XSSFCell)) {
            return cell != null && cell.getCellType() == CellType.FORMULA;
        }
        return ((XSSFCell) cell).getCTCell().isSetF();
    }

    private static String readFormulaTextForCopy(Cell cell) {
        try {
            if (cell.getCellType() == CellType.FORMULA) {
                return cell.getCellFormula();
            }
        } catch (RuntimeException ignore) {
            // fall through to CT
        }
        if (cell instanceof XSSFCell) {
            CTCell ct = ((XSSFCell) cell).getCTCell();
            if (ct.isSetF()) {
                String raw = ct.getF().getStringValue();
                if (raw != null && !raw.trim().isEmpty()) {
                    return raw;
                }
            }
        }
        return null;
    }

    private static void rebuildXssfSheetRowsIfPossible(XSSFSheet sheet) {
        try {
            Method rebuildRows = XSSFSheet.class.getDeclaredMethod("rebuildRows");
            rebuildRows.setAccessible(true);
            rebuildRows.invoke(sheet);
        } catch (ReflectiveOperationException e) {
            log.debug("XSSFSheet.rebuildRows 不可用，跳过: {}", e.toString());
        }
    }

    private static final class ManualShiftStats {
        int moved;
        int clearedDst;
        int skippedArray;
    }

    private void reportProgress(TuvFormulaProgressReporter reporter, int percent, String stage) {
        log.info("TuvFormula 处理进度 progress={}%, stage={}", percent, stage);
        if (reporter != null) {
            reporter.report(percent, stage);
        }
    }

    private int keyOf(int rowIndex, int colIndex) {
        // row <= PROCESS_MAX_ROW_INDEX, col <= 129，按位打包减少字符串对象创建
        return (rowIndex << 8) | (colIndex & 0xFF);
    }

    /**
     * 预处理步骤：把“旧 T 列公式”复制到“旧 U 列”。
     *
     * 设计目的：
     * 1) 业务要求是“新 T（删列后）继承旧 T 公式链路”。要达成这个结果，必须先在删列前把旧 T 写到旧 U。
     * 2) 这里不是做整公式平移，而是把公式中「相对列 T+行号」与「整列 T」写成 U（见 {@link #rewriteColumnTToUInFormula(String)}）；
     *    单格列绝对 {@code $T142}/{@code $T$142} 仍不替换；{@code T:T}、{@code $T:$T} 等整列会替换为 U 侧等价写法。
     *    字符串层用 {@link #rewriteColumnTToUInFormula(String)}。
     *    xlsx 写入 U 列时用 {@link #setXssfCellFormulaRaw(XSSFCell, String)} 直接写 {@code <f>}，不调用 {@link Cell#setCellFormula(String)}，避免 POI 在校验/规范化时按宿主格改写相对引用。
     *
     * 边界约束：
     * - 只处理公式格（非公式不动）。
     * - 跳过数组公式组单元格（POI 对数组/共享公式在改写时风险高）。
     * - 至少覆盖表头 1~8 行；数据区按 lastDataRow 覆盖。
     *
     * 失败策略：
     * - 若复制阶段把“无 #REF!”公式变成了“含 #REF!”公式，立即抛错，防止错误继续扩散。
     * - 复制异常直接中止当前 sheet 处理（上抛 IllegalStateException）。
     */
    private void copyTColumnFormulaToUColumn(Sheet sheet, int lastDataRow) {
        Workbook wb = sheet.getWorkbook();
        boolean xssf = wb instanceof XSSFWorkbook;
        // 复制范围：至少覆盖到第 8 行（POI row=7），否则表头公式会漏掉。
        int copyLastRow = Math.max(7, lastDataRow);
        for (int r = 0; r <= copyLastRow; r++) {
            Row row = sheet.getRow(r);
            if (row == null) {
                continue;
            }

            // 仅从 T 列取“源公式”。
            Cell src = row.getCell(T_COL);
            if (src == null || src.getCellType() != CellType.FORMULA || src.isPartOfArrayFormulaGroup()) {
                if (r + 1 >= DIAG_EXCEL_ROW_FROM && r + 1 <= DIAG_EXCEL_ROW_TO) {
                    String reason = src == null ? "T列空"
                            : (src.getCellType() != CellType.FORMULA ? "T列非公式:" + src.getCellType() : "T列数组公式组跳过");
                    emitAllocateDiag(String.format(
                            "[Allocate诊断][copyT->U] excelRow=%d 跳过 %s", r + 1, reason));
                }
                continue;
            }

            // 目标是 U 列；不存在则创建。
            Cell dst = row.getCell(U_COL);
            if (dst == null) {
                dst = row.createCell(U_COL);
            }
            try {
                String original = src.getCellFormula();
                String copied = rewriteColumnTToUInFormula(original);
                if (copied != null && !copied.trim().isEmpty()) {
                    if (!containsRefError(original) && containsRefError(copied)) {
                        throw new IllegalStateException("复制 T->U 后公式引入 #REF!，original=" + original + ", copied=" + copied);
                    }
                    if (xssf && dst instanceof XSSFCell) {
                        setXssfCellFormulaRaw((XSSFCell) dst, copied);
                    } else {
                        dst.setCellFormula(copied);
                    }
                    if (src.getCellStyle() != null) {
                        dst.setCellStyle(src.getCellStyle());
                    }
                    if (r + 1 >= DIAG_EXCEL_ROW_FROM && r + 1 <= DIAG_EXCEL_ROW_TO) {
                        emitAllocateDiag(String.format(
                                "[Allocate诊断][copyT->U] excelRow=%d T->U 已写入 original=%s copied=%s",
                                r + 1, truncateDiag(original, 60), truncateDiag(copied, 60)));
                    }
                }
            } catch (RuntimeException ex) {
                throw new IllegalStateException(
                        "复制 T 列公式到 U 列失败，已中止。sheet=" + sheet.getSheetName()
                                + ", cell=" + src.getAddress().formatAsString()
                                + ", formula=" + src.getCellFormula()
                                + ", err=" + ex,
                        ex);
            }
        }
    }

    /**
     * 直接把 A1 公式写入 {@code <f>}，绕过 {@link XSSFCell#setCellFormula(String)} 内可能触发的 parse/render，
     * 避免 SUM(I146:K146) 等在 U 列被改成 I147:K147。
     * 去掉共享公式 {@code si}，避免仍指向 T 列主公式导致打开后变形。
     */
    private static void setXssfCellFormulaRaw(XSSFCell cell, String a1Formula) {
        CTCell ct = cell.getCTCell();
        if (ct.isSetIs()) {
            ct.unsetIs();
        }
        CTCellFormula f = ct.isSetF() ? ct.getF() : ct.addNewF();
        f.setStringValue(a1Formula);
        if (f.isSetSi()) {
            f.unsetSi();
        }
        if (f.isSetRef()) {
            f.unsetRef();
        }
        if (f.isSetT() && STCellFormulaType.SHARED.equals(f.getT())) {
            f.unsetT();
        }
        if (ct.isSetV()) {
            ct.unsetV();
        }
    }

    /**
     * 将公式中与「列 T」相关的引用改为 U：
     * <ul>
     *   <li>整列：{@code T:T}、{@code T:$T}→{@code U:U}/{@code U:$U}；{@code $T:$T}→{@code $U:$U}；{@code $T:T}→{@code $U:U}</li>
     *   <li>同列行区：{@code T10:T20}→{@code U10:U20}</li>
     *   <li>单格相对列：{@code T142}、{@code T$142}→{@code U142}、{@code U$142}</li>
     *   <li>单格列绝对 {@code $T142}/{@code $T$142} 不改</li>
     * </ul>
     * 双引号字符串内不替换。
     */
    static String rewriteColumnTToUInFormula(String formula) {
        if (formula == null || formula.isEmpty()) {
            return formula;
        }
        StringBuilder sb = new StringBuilder();
        boolean inDoubleQuote = false;
        int i = 0;
        while (i < formula.length()) {
            char c = formula.charAt(i);
            if (c == '"') {
                if (inDoubleQuote && i + 1 < formula.length() && formula.charAt(i + 1) == '"') {
                    sb.append("\"\"");
                    i += 2;
                    continue;
                }
                inDoubleQuote = !inDoubleQuote;
                sb.append(c);
                i++;
                continue;
            }
            if (inDoubleQuote) {
                sb.append(c);
                i++;
                continue;
            }
            if (c == '$') {
                int end = tryAppendWholeColumnStartingWithDollar(formula, i, sb);
                if (end > i) {
                    i = end;
                    continue;
                }
            }
            if (isExcelColumnTPrefix(formula, i)) {
                int endRel = tryAppendWholeColumnRelativeT(formula, i, sb);
                if (endRel > i) {
                    i = endRel;
                    continue;
                }
                Matcher mRowRg = T_SAMECOL_ROW_RANGE.matcher(formula);
                mRowRg.region(i, formula.length());
                if (mRowRg.lookingAt()) {
                    sb.append('U')
                            .append(mRowRg.group(1) == null ? "" : mRowRg.group(1))
                            .append(mRowRg.group(2))
                            .append(':')
                            .append(mRowRg.group(3) == null ? "" : mRowRg.group(3))
                            .append('U')
                            .append(mRowRg.group(4) == null ? "" : mRowRg.group(4))
                            .append(mRowRg.group(5));
                    i = mRowRg.end();
                    continue;
                }
                Matcher mCell = T_CELL_RELATIVE_COL_REF.matcher(formula);
                mCell.region(i, formula.length());
                if (mCell.lookingAt()) {
                    sb.append('U').append(mCell.group(2)).append(mCell.group(3));
                    i = mCell.end();
                    continue;
                }
            }
            sb.append(c);
            i++;
        }
        return sb.toString();
    }

    /** 从 {@code $} 起匹配 {@code $T:$T}、{@code $T:T}、{@code $T:$T} 的左半绝对形式。 */
    private static int tryAppendWholeColumnStartingWithDollar(String f, int i, StringBuilder sb) {
        Matcher m = T_WHOLECOL_ABS.matcher(f);
        m.region(i, f.length());
        if (m.lookingAt()) {
            sb.append("$U:$U");
            return m.end();
        }
        m = T_WHOLECOL_LEFTABS.matcher(f);
        m.region(i, f.length());
        if (m.lookingAt()) {
            String g1 = m.group(1) == null ? "" : m.group(1);
            sb.append("$U:").append(g1.isEmpty() ? "U" : "$U");
            return m.end();
        }
        return -1;
    }

    /** 从相对列 {@code T} 起匹配 {@code T:T}、{@code T:$T}。 */
    private static int tryAppendWholeColumnRelativeT(String f, int i, StringBuilder sb) {
        Matcher m = T_WHOLECOL_REL.matcher(f);
        m.region(i, f.length());
        if (m.lookingAt()) {
            sb.append("U:").append(m.group(1) == null ? "" : m.group(1)).append("U");
            return m.end();
        }
        return -1;
    }

    /** 当前位置可否作为列字母 T 的起点（排除 AT、BT 等双列字母）。 */
    private static boolean isExcelColumnTPrefix(String formula, int i) {
        if (i > 0) {
            char prev = formula.charAt(i - 1);
            if (Character.isLetter(prev)) {
                return false;
            }
        }
        return true;
    }

    private static boolean containsRefError(String formula) {
        return formula != null && formula.toUpperCase().contains("#REF!");
    }

    private void applyStep3ValueShift(Sheet sheet, Map<Integer, CellSnapshot> snapshots,
                                      int lastRow, Set<Integer> specialHeaderCols) {
        for (int r = START_ROW_INDEX; r <= Math.min(lastRow, PROCESS_MAX_ROW_INDEX); r++) {
            Row row = sheet.getRow(r);
            if (row == null) {
                continue;
            }

            for (int c = U_COL; c <= AZ_COL; c++) {
                CellSnapshot source = snapshots.get(keyOf(r, c));
                int targetCol = c - 1;
                if (targetCol < T_COL) {
                    continue;
                }

                Cell target = row.getCell(targetCol);
                if (target == null) {
                    target = row.createCell(targetCol);
                }
                if (target.isPartOfArrayFormulaGroup()) {
                    log.warn("目标格属于数组公式组，跳过覆盖：sheet={}, cell={}",
                            sheet.getSheetName(), target.getAddress().formatAsString());
                    continue;
                }

                boolean isSpecialCol = specialHeaderCols != null && specialHeaderCols.contains(targetCol);
                writeSnapshotValueToTarget(source, target, isSpecialCol);
            }
        }
    }

    private Set<Integer> findHeaderColumns(Sheet sheet, String... headerNames) {
        Set<Integer> result = new HashSet<>();
        Row headerRow = sheet.getRow(7); // 第8行
        if (headerRow == null || headerNames == null || headerNames.length == 0) {
            return result;
        }

        Set<String> names = new HashSet<>();
        for (String h : headerNames) {
            if (h != null) {
                names.add(h.trim());
            }
        }

        for (int c = T_COL; c <= AZ_COL; c++) {
            Cell cell = headerRow.getCell(c);
            if (cell == null || cell.getCellType() != CellType.STRING) {
                continue;
            }
            String text = cell.getStringCellValue();
            if (text != null && names.contains(text.trim())) {
                result.add(c);
            }
        }
        return result;
    }

    private void applyStep4HeaderShift(Sheet sheet) {
        Map<Integer, CellSnapshot> headerSnapshots = new HashMap<>();

        // 先收集 1~8行 U~AZ
        for (int r = 0; r <= 7; r++) {
            Row row = sheet.getRow(r);
            if (row == null) {
                continue;
            }
            for (int c = U_COL; c <= AZ_COL; c++) {
                headerSnapshots.put(keyOf(r, c), CellSnapshot.from(row.getCell(c)));
            }
        }

        // 再写入到前一列 T~AY
        for (int r = 0; r <= 7; r++) {
            Row row = sheet.getRow(r);
            if (row == null) {
                continue;
            }
            for (int c = U_COL; c <= AZ_COL; c++) {
                int targetCol = c - 1;
                CellSnapshot source = headerSnapshots.get(keyOf(r, c));
                if (source == null || !source.exists) {
                    Cell oldTarget = row.getCell(targetCol);
                    if (oldTarget != null) {
                        row.removeCell(oldTarget);
                    }
                    continue;
                }

                Cell target = row.getCell(targetCol);
                if (target == null) {
                    target = row.createCell(targetCol);
                }
                source.applyTo(target);
            }
        }
    }

    private void writeSnapshotValueToTarget(CellSnapshot source, Cell target, boolean specialHeaderCol) {
        if (source == null || !source.exists) {
            target.setBlank();
            return;
        }

        // 第5条：仅对第8行表头为“良率/备注”对应列生效
        if (specialHeaderCol && source.type == CellType.NUMERIC) {
            // 百分比保持原样复制
            if (source.dataFormatString != null && source.dataFormatString.contains("%")) {
                source.applyTo(target);
                return;
            }
            // 其他数字：保留真实小数值，但显示格式设为整数
            target.setCellValue(source.numericValue == null ? 0d : source.numericValue);
            CellStyle style = target.getSheet().getWorkbook().createCellStyle();
            if (source.style != null) {
                style.cloneStyleFrom(source.style);
            }
            short integerFmt = target.getSheet().getWorkbook().createDataFormat().getFormat("0");
            style.setDataFormat(integerFmt);
            target.setCellStyle(style);
            return;
        }

        if (specialHeaderCol && source.type != CellType.NUMERIC) {
            // 非数字类型原封不动复制
            source.applyTo(target);
            return;
        }

        switch (source.type) {
            case STRING:
                target.setCellValue(source.stringValue == null ? "" : source.stringValue);
                break;
            case NUMERIC:
                target.setCellValue(source.numericValue == null ? 0d : source.numericValue);
                break;
            case BOOLEAN:
                target.setCellValue(source.booleanValue != null && source.booleanValue);
                break;
            case BLANK:
            case ERROR:
            default:
                target.setBlank();
                break;
        }
    }

    private static class CellSnapshot {
        private boolean exists;
        private CellType type;
        private CellStyle style;
        private String formula;
        private String stringValue;
        private Double numericValue;
        private Boolean booleanValue;
        private Byte errorValue;
        private String dataFormatString;

        static CellSnapshot from(Cell cell) {
            CellSnapshot s = new CellSnapshot();
            s.exists = cell != null;
            if (cell == null) {
                return s;
            }
            s.style = cell.getCellStyle();
            if (s.style != null) {
                s.dataFormatString = s.style.getDataFormatString();
            }
            s.type = cell.getCellType();
            switch (s.type) {
                case FORMULA:
                    s.formula = cell.getCellFormula();
                    break;
                case STRING:
                    s.stringValue = cell.getStringCellValue();
                    break;
                case NUMERIC:
                    s.numericValue = cell.getNumericCellValue();
                    break;
                case BOOLEAN:
                    s.booleanValue = cell.getBooleanCellValue();
                    break;
                case ERROR:
                    s.errorValue = cell.getErrorCellValue();
                    break;
                case BLANK:
                default:
                    break;
            }
            return s;
        }

        void applyTo(Cell cell) {
            if (cell == null) {
                return;
            }
            if (style != null) {
                cell.setCellStyle(style);
            }
            switch (type) {
                case FORMULA:
                    cell.setCellFormula(formula);
                    break;
                case STRING:
                    cell.setCellValue(stringValue == null ? "" : stringValue);
                    break;
                case NUMERIC:
                    cell.setCellValue(numericValue == null ? 0d : numericValue);
                    break;
                case BOOLEAN:
                    cell.setCellValue(booleanValue != null && booleanValue);
                    break;
                case ERROR:
                    cell.setCellErrorValue(errorValue == null ? (byte) 0 : errorValue);
                    break;
                case BLANK:
                default:
                    cell.setBlank();
                    break;
            }
        }
    }

    @Override
    public ResponseEntity<byte[]> downloadAllocateTemplate() throws Exception {
        ExcelFile shared = excelFileService.getAllocateSharedTemplateWithDataOrNull();
        if (shared != null && shared.getFileData() != null && shared.getFileData().length > 0) {
            String fileName = shared.getFileName() != null && !shared.getFileName().trim().isEmpty()
                    ? shared.getFileName().trim()
                    : "瓶颈删除T周_模板.xlsx";
            String encodedFileName;
            try {
                encodedFileName = URLEncoder.encode(fileName, "UTF-8").replace("+", "%20");
            } catch (UnsupportedEncodingException e) {
                encodedFileName = fileName;
            }
            HttpHeaders headers = new HttpHeaders();
            String ct = shared.getContentType();
            if (ct != null && !ct.trim().isEmpty()) {
                try {
                    headers.setContentType(MediaType.parseMediaType(ct.trim()));
                } catch (Exception ex) {
                    headers.setContentType(MediaType.parseMediaType(
                            "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet"));
                }
            } else {
                headers.setContentType(MediaType.parseMediaType(
                        "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet"));
            }
            headers.add(HttpHeaders.CONTENT_DISPOSITION,
                    "attachment; filename=\"" + encodedFileName + "\"; filename*=UTF-8''" + encodedFileName);
            log.info("下载 Allocate 模板：使用数据库公共模板 fileName={}, bytes={}", fileName, shared.getFileData().length);
            return ResponseEntity.ok().headers(headers).body(shared.getFileData());
        }

        String fileName = "瓶颈删除T周_模板.xlsx";
        String encodedFileName;
        try {
            encodedFileName = URLEncoder.encode(fileName, "UTF-8").replace("+", "%20");
        } catch (UnsupportedEncodingException e) {
            encodedFileName = fileName;
        }

        try (XSSFWorkbook wb = new XSSFWorkbook()) {
            XSSFSheet sheet = wb.createSheet("瓶颈模板");
            sheet.setColumnWidth(0, 22 * 256);
            sheet.setColumnWidth(1, 80 * 256);

            int r = 0;
            putTemplateInstruction(sheet, r++, "用途", "按公司瓶颈表结构在此表从第 9 行、T 列起填写；填好后在 Allocate 页上传处理。");
            putTemplateInstruction(sheet, r++, "文件格式", "支持 .xlsx / .xls；本页上传为异步任务，大文件请耐心等待。");
            putTemplateInstruction(sheet, r++, "工作表范围", "可指定从第几个到第几个工作表（1 起算、含首尾）；范围外的 sheet 不会被修改。");
            putTemplateInstruction(sheet, r++, "行范围（瓶颈处理）",
                    "程序对每张待处理表仅主动处理 Excel 第 1～" + (PROCESS_MAX_ROW_INDEX + 1) + " 行（内部行号 0～" + PROCESS_MAX_ROW_INDEX + "）："
                            + "T 列公式复制到 U、打印调试、#REF! 巡检等；删列仍由 POI 按整列左移，可能影响更下方行的列位置。");
            putTemplateInstruction(sheet, r++, "表头区（Excel 第 1～8 行）",
                    "对 " + colLetter(U_COL) + "～" + colLetter(AZ_COL) + " 列：整列内容左移一格写入前一列（"
                            + colLetter(T_COL) + "～" + colLetter(AZ_COL - 1) + "），含样式与空单元格。");
            putTemplateInstruction(sheet, r++, "数据区（Excel 第 9～" + (PROCESS_MAX_ROW_INDEX + 1) + " 行，与程序行上界一致）",
                    "删列前程序会将 " + colLetter(T_COL) + "～" + colLetter(AZ_COL) + " 内共享公式展开为独立公式，再复制 T→U、左移删 T；"
                            + " 不会在服务端把公式改成缓存数值。");
            putTemplateInstruction(sheet, r++, "表头「良率 / 备注」",
                    "第 8 行表头为「良率」或「备注」的列：百分比格式保持；其它数字保留数值、显示为整数。");
            putTemplateInstruction(sheet, r++, "输出", "处理完成后下载结果表；打开时 Excel 会按工作簿标记自动重算公式。");

            while (r < 7) {
                sheet.createRow(r++);
            }
            XSSFRow marker = sheet.createRow(7);
            marker.createCell(0).setCellValue("↓ 以下为 Excel 第 8 行（表头行），请从 " + colLetter(T_COL) + " 列起对齐原瓶颈表 ↓");
            for (int c = T_COL; c <= Math.min(T_COL + 5, AZ_COL); c++) {
                marker.createCell(c).setCellValue("表头_" + colLetter(c));
            }

            XSSFRow dataHint = sheet.createRow(START_ROW_INDEX);
            dataHint.createCell(0).setCellValue("↓ 第 9 行起为数据区（与处理逻辑起始行一致）");
            dataHint.createCell(T_COL).setCellValue("数据示例");

            ByteArrayOutputStream bos = new ByteArrayOutputStream();
            wb.write(bos);
            byte[] body = bos.toByteArray();

            HttpHeaders headers = new HttpHeaders();
            headers.setContentType(MediaType.parseMediaType(
                    "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet"));
            headers.add(HttpHeaders.CONTENT_DISPOSITION,
                    "attachment; filename=\"" + encodedFileName + "\"; filename*=UTF-8''" + encodedFileName);
            return ResponseEntity.ok().headers(headers).body(body);
        }
    }

    @Override
    public void uploadAllocateSharedTemplate(MultipartFile file) throws Exception {
        if (file == null || file.isEmpty()) {
            throw new IllegalArgumentException("文件不能为空");
        }
        excelFileService.replaceAllocateSharedTemplate(file);
        log.info("Allocate 公共模板已写入数据库，fileName={}, size={}", file.getOriginalFilename(), file.getSize());
    }

    @Override
    public Map<String, Object> getAllocateSharedTemplateMeta() throws Exception {
        List<ExcelFile> list = excelFileService.getFilesByCategory(ExcelFileService.CATEGORY_ALLOCATE_SHARED_TEMPLATE);
        Map<String, Object> m = new HashMap<>();
        if (list == null || list.isEmpty()) {
            m.put("hasTemplate", false);
            return m;
        }
        ExcelFile head = list.get(0);
        m.put("hasTemplate", true);
        m.put("fileName", head.getFileName());
        m.put("uploadTime", head.getUploadTime() != null ? head.getUploadTime().toString() : null);
        return m;
    }

    private static void putTemplateInstruction(XSSFSheet sheet, int rowIndex, String title, String body) {
        XSSFRow row = sheet.createRow(rowIndex);
        row.createCell(0).setCellValue(title);
        row.createCell(1).setCellValue(body);
    }

    private static String colLetter(int colIndex) {
        return CellReference.convertNumToColString(colIndex);
    }

    @Override
    public ResponseEntity<byte[]> downloadFile(Integer fileId) throws Exception {
        ExcelFile excelFile = excelFileService.getFileById(fileId);
        if (excelFile == null || excelFile.getFileData() == null) {
            throw new Exception("文件不存在");
        }

        String fileName = excelFile.getFileName();
        String encodedFileName;
        try {
            encodedFileName = URLEncoder.encode(fileName, "UTF-8").replace("+", "%20");
        } catch (UnsupportedEncodingException e) {
            encodedFileName = fileName;
        }

        HttpHeaders headers = new HttpHeaders();
        headers.setContentType(MediaType.APPLICATION_OCTET_STREAM);
        headers.add("Content-Disposition", "attachment; filename=\"" + encodedFileName + "\"; filename*=UTF-8''" + encodedFileName);
        return ResponseEntity.ok().headers(headers).body(excelFile.getFileData());
    }

    private static class ProcessedMultipartFile implements MultipartFile {
        private final String name;
        private final byte[] content;

        ProcessedMultipartFile(String name, byte[] content) {
            this.name = name;
            this.content = content;
        }

        @Override
        public String getName() {
            return name;
        }

        @Override
        public String getOriginalFilename() {
            return name;
        }

        @Override
        public String getContentType() {
            return "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet";
        }

        @Override
        public boolean isEmpty() {
            return content == null || content.length == 0;
        }

        @Override
        public long getSize() {
            return content == null ? 0 : content.length;
        }

        @Override
        public byte[] getBytes() {
            return content;
        }

        @Override
        public ByteArrayInputStream getInputStream() throws IOException {
            return new ByteArrayInputStream(content);
        }

        @Override
        public void transferTo(java.io.File dest) throws IOException {
            java.nio.file.Files.write(dest.toPath(), content);
        }
    }
}
