package com.poi.service.impl;

import cn.hutool.core.date.DateUtil;
import com.poi.service.ExcelAnalysisService;
import lombok.extern.slf4j.Slf4j;
import org.apache.poi.ss.usermodel.*;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;

import java.io.*;
import java.net.URLDecoder;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.Date;

/**
 * Excel分析服务实现类 - 纯粹的Excel分析服务，结果保存到本地文件
 * 
 * @author poi-service
 */
@Slf4j
@Service
public class ExcelAnalysisServiceImpl implements ExcelAnalysisService {
    
    @Value("${md.output.directory:./mdlog}")
    private String mdOutputDirectory;
    
    @Value("${md.output.auto-create-dir:true}")
    private boolean autoCreateDir;
    
    // 使用DataFormatter来保持原始格式
    private final DataFormatter dataFormatter = new DataFormatter();
    
    /**
     * 解析输出目录路径，确保相对于jar文件所在目录或项目目录
     */
    private String resolveOutputDirectory() {
        try {
            // 如果已经是绝对路径，直接返回
            Path configPath = Paths.get(mdOutputDirectory);
            if (configPath.isAbsolute()) {
                return mdOutputDirectory;
            }
            
            // 尝试获取jar文件所在目录
            String jarPath = ExcelAnalysisServiceImpl.class.getProtectionDomain()
                    .getCodeSource().getLocation().getPath();
            
            // 处理URL编码问题（可能包含%20等）
            if (jarPath.startsWith("file:")) {
                jarPath = jarPath.substring(5);
            }
            if (jarPath.contains("%20")) {
                jarPath = java.net.URLDecoder.decode(jarPath, "UTF-8");
            }
            
            String baseDir;
            File jarFile = new File(jarPath);
            
            // 如果是jar文件，使用jar所在目录
            if (jarPath.endsWith(".jar") && jarFile.exists()) {
                baseDir = jarFile.getParent();
                log.info("检测到jar文件，使用jar所在目录: {}", baseDir);
            } else {
                // 开发环境或无法确定jar位置，使用当前工作目录
                baseDir = System.getProperty("user.dir");
                log.info("使用当前工作目录: {}", baseDir);
            }
            
            // 处理相对路径（去掉开头的 ./）
            String relativePath = mdOutputDirectory.replaceFirst("^\\./", "");
            
            // 构建最终路径
            File finalDir = new File(baseDir, relativePath);
            String finalPath = finalDir.getAbsolutePath();
            
            log.info("解析后的输出目录: {}", finalPath);
            return finalPath;
            
        } catch (Exception e) {
            log.warn("解析输出目录失败，使用配置的原始路径: {}", mdOutputDirectory, e);
            return mdOutputDirectory;
        }
    }
    
    @Override
    public String analyzeExcelAndGenerateMd(MultipartFile file, String time, String remark) throws Exception {
        log.debug("开始分析Excel文件: {}", file.getOriginalFilename());
        
        // 读取Excel文件
        InputStream inputStream = file.getInputStream();
        Workbook workbook = WorkbookFactory.create(inputStream);
        
        StringBuilder htmlTableContent = new StringBuilder();
        
        // 分析每个工作表
        for (int sheetIndex = 0; sheetIndex < workbook.getNumberOfSheets(); sheetIndex++) {
            Sheet sheet = workbook.getSheetAt(sheetIndex);
            
            if (sheet.getLastRowNum() < 0) {
                continue;
            }
            
            // 先扫描整个表格，确定实际有数据的行列范围
            DataRange dataRange = getDataRange(sheet);
            
            if (dataRange == null || dataRange.isEmpty()) {
                log.debug("工作表 {} 没有数据", sheet.getSheetName());
                continue;
            }
            
            log.debug("工作表 {} 数据范围: 行[{}-{}], 列[{}-{}]", 
                sheet.getSheetName(), 
                dataRange.minRow, dataRange.maxRow, 
                dataRange.minCol, dataRange.maxCol);
            
            // 直接生成HTML表格内容
            int rowCount = dataRange.maxRow - dataRange.minRow + 1;
            int colCount = dataRange.maxCol - dataRange.minCol + 1;
            
            if (rowCount > 0 && colCount > 0) {
                htmlTableContent.append("<table>\n");
                
                // 表头行：左上角 + 列标题（A, B, C...）
                htmlTableContent.append("<tr>");
                htmlTableContent.append("<th class=\"corner\"></th>");
                for (int col = dataRange.minCol; col <= dataRange.maxCol; col++) {
                    htmlTableContent.append("<th class=\"col-header\">")
                        .append(escapeHtml(getExcelColumnName(col)))
                        .append("</th>");
                }
                htmlTableContent.append("</tr>\n");
                
                // 数据行（只输出有数据的行范围）
                int rowNumber = 0;
                for (int rowIndex = dataRange.minRow; rowIndex <= dataRange.maxRow; rowIndex++) {
                    Row row = sheet.getRow(rowIndex);
                    rowNumber++;
                    
                    htmlTableContent.append("<tr>");
                    // 行号
                    htmlTableContent.append("<td class=\"row-header\">").append(rowNumber).append("</td>");
                    
                    // 数据单元格
                    for (int col = dataRange.minCol; col <= dataRange.maxCol; col++) {
                        Cell cell = row != null ? row.getCell(col) : null;
                        String value = cell != null ? getCellValue(cell) : "";
                        String cellClass = isNumeric(value) ? "number" : "text";
                        htmlTableContent.append("<td class=\"").append(cellClass).append("\">")
                            .append(escapeHtml(value))
                            .append("</td>");
                    }
                    htmlTableContent.append("</tr>\n");
                }
                
                htmlTableContent.append("</table>\n");
            }
        }
        
        workbook.close();
        inputStream.close();
        
        // 生成完整的HTML文档
        String htmlContent = generateFullHtml(htmlTableContent.toString(), file.getOriginalFilename());
        
        log.info("========================================");
        log.debug("开始保存HTML文件到mdlog目录");
        log.info("输出目录配置: {}", mdOutputDirectory);
        log.info("自动创建目录: {}", autoCreateDir);
        
        // 保存HTML文档到本地文件
        String savedFilePath = saveHtmlToFile(htmlContent, file.getOriginalFilename());
        
        if (savedFilePath != null) {
            log.debug("Excel文件分析完成，HTML文件已保存到: {}", savedFilePath);
        } else {
            log.warn("⚠️ HTML文件保存失败，但分析结果已返回给前端");
        }
        log.info("========================================");
        
        // 返回HTML内容供前端展示
        return htmlContent;
    }
    
    /**
     * 扫描整个工作表，确定实际有数据的行列范围
     */
    private DataRange getDataRange(Sheet sheet) {
        int minRow = Integer.MAX_VALUE;
        int maxRow = -1;
        int minCol = Integer.MAX_VALUE;
        int maxCol = -1;
        
        boolean hasData = false;
        
        // 扫描所有行
        for (Row row : sheet) {
            if (row == null) {
                continue;
            }
            
            boolean rowHasData = false;
            int rowMinCol = Integer.MAX_VALUE;
            int rowMaxCol = -1;
            
            // 扫描该行的所有单元格
            for (Cell cell : row) {
                if (cell == null) {
                    continue;
                }
                
                String value = getCellValue(cell);
                // 只统计非空单元格
                if (value != null && !value.trim().isEmpty()) {
                    rowHasData = true;
                    int colIndex = cell.getColumnIndex();
                    rowMinCol = Math.min(rowMinCol, colIndex);
                    rowMaxCol = Math.max(rowMaxCol, colIndex);
                }
            }
            
            // 如果该行有数据，更新范围
            if (rowHasData) {
                hasData = true;
                int rowIndex = row.getRowNum();
                minRow = Math.min(minRow, rowIndex);
                maxRow = Math.max(maxRow, rowIndex);
                minCol = Math.min(minCol, rowMinCol);
                maxCol = Math.max(maxCol, rowMaxCol);
            }
        }
        
        if (!hasData) {
            return null;
        }
        
        return new DataRange(minRow, maxRow, minCol, maxCol);
    }
    
    /**
     * 数据范围类
     */
    private static class DataRange {
        int minRow;
        int maxRow;
        int minCol;
        int maxCol;
        
        DataRange(int minRow, int maxRow, int minCol, int maxCol) {
            this.minRow = minRow;
            this.maxRow = maxRow;
            this.minCol = minCol;
            this.maxCol = maxCol;
        }
        
        boolean isEmpty() {
            return minRow > maxRow || minCol > maxCol;
        }
    }
    
    /**
     * 将列索引转换为Excel列名（A, B, C...Z, AA, AB...）
     */
    private String getExcelColumnName(int columnIndex) {
        StringBuilder columnName = new StringBuilder();
        columnIndex++; // Excel列从1开始
        
        while (columnIndex > 0) {
            columnIndex--;
            columnName.insert(0, (char) ('A' + (columnIndex % 26)));
            columnIndex /= 26;
        }
        
        return columnName.toString();
    }
    
    /**
     * 保存HTML文档到本地文件
     * @return 保存的文件路径，如果保存失败返回null
     */
    private String saveHtmlToFile(String htmlContent, String originalFileName) {
        try {
            log.debug("准备保存HTML文件，原始文件名: {}", originalFileName);
            log.debug("HTML内容长度: {} 字符", htmlContent.length());
            
            // 处理输出目录路径，确保相对于jar文件所在目录或项目目录
            String finalOutputDir = resolveOutputDirectory();
            
            // 创建输出目录
            Path outputPath = Paths.get(finalOutputDir);
            log.info("输出目录路径: {}", outputPath.toAbsolutePath());
            
            if (autoCreateDir && !Files.exists(outputPath)) {
                Files.createDirectories(outputPath);
                log.info("✅ 已创建输出目录: {}", outputPath.toAbsolutePath());
            } else if (Files.exists(outputPath)) {
                log.info("✅ 输出目录已存在: {}", outputPath.toAbsolutePath());
            }
            
            // 生成文件名：原文件名_时间戳.html
            String timestamp = DateUtil.format(new Date(), "yyyyMMdd_HHmmss");
            String baseFileName = originalFileName.replaceFirst("[.][^.]+$", ""); // 去掉扩展名
            String htmlFileName = String.format("%s_%s.html", baseFileName, timestamp);
            log.debug("生成的HTML文件名: {}", htmlFileName);
            
            // 保存HTML文件
            Path htmlFilePath = outputPath.resolve(htmlFileName);
            Files.write(htmlFilePath, htmlContent.getBytes("UTF-8"));
            
            // 验证文件是否真的保存成功
            if (Files.exists(htmlFilePath)) {
                long fileSize = Files.size(htmlFilePath);
                log.debug("HTML文档已成功保存到: {}", htmlFilePath.toAbsolutePath());
                log.debug("文件大小: {} 字节", fileSize);
                return htmlFilePath.toAbsolutePath().toString();
            } else {
                log.error("❌ 文件保存后验证失败，文件不存在: {}", htmlFilePath.toAbsolutePath());
                return null;
            }
            
        } catch (Exception e) {
            log.error("❌ 保存HTML文档失败", e);
            log.error("异常详情: {}", e.getMessage(), e);
            // 不抛出异常，避免主流程
            return null;
        }
    }
    
    /**
     * 生成完整的HTML文档
     */
    private String generateFullHtml(String tableContent, String fileName) {
        StringBuilder html = new StringBuilder();
        
        html.append("<!DOCTYPE html>\n");
        html.append("<html lang=\"zh-CN\">\n");
        html.append("<head>\n");
        html.append("    <meta charset=\"UTF-8\">\n");
        html.append("    <meta name=\"viewport\" content=\"width=device-width, initial-scale=1.0\">\n");
        html.append("    <title>").append(escapeHtml(fileName)).append("</title>\n");
        html.append("    <style>\n");
        html.append(getHtmlStyle());
        html.append("    </style>\n");
        html.append("</head>\n");
        html.append("<body>\n");
        html.append("<div class=\"excel-container\">\n");
        html.append("<div class=\"table-wrapper\">\n");
        html.append(tableContent);
        html.append("</div>\n");
        html.append("</div>\n");
        html.append("</body>\n");
        html.append("</html>");
        
        return html.toString();
    }
    
    /**
     * 处理Markdown内容，转换为Excel风格的HTML（已废弃，直接生成HTML）
     */
    private String processMarkdownContent(String mdContent) {
        StringBuilder html = new StringBuilder();
        String[] lines = mdContent.split("\n");
        boolean inTable = false;
        boolean tableHeaderProcessed = false;
        int rowNumber = 0;
        
        html.append("<div class=\"excel-container\">\n");
        html.append("<div class=\"table-wrapper\">\n");
        
        for (int i = 0; i < lines.length; i++) {
            String line = lines[i];
            
            // 处理表格
            if (line.trim().startsWith("|") && line.trim().endsWith("|")) {
                // 跳过分隔行（|------|------|）
                if (line.matches("^\\|[-:| ]+\\|$")) {
                    tableHeaderProcessed = true;
                    continue;
                }
                
                // 开始新表格
                if (!inTable) {
                    html.append("<table>\n");
                    inTable = true;
                    tableHeaderProcessed = false;
                    rowNumber = 0;
                }
                
                // 解析单元格
                String[] cells = line.split("\\|", -1);
                
                html.append("<tr>");
                
                if (!tableHeaderProcessed) {
                    // 表头行：左上角空单元格 + 列标题（A, B, C...）
                    html.append("<th class=\"corner\"></th>");
                    for (int j = 1; j < cells.length - 1; j++) {
                        html.append("<th class=\"col-header\">")
                            .append(escapeHtml(cells[j].trim()))
                            .append("</th>");
                    }
                } else {
                    // 数据行：行号 + 数据
                    rowNumber++;
                    html.append("<td class=\"row-header\">").append(rowNumber).append("</td>");
                    
                    for (int j = 1; j < cells.length - 1; j++) {
                        String cellValue = cells[j].trim();
                        String cellClass = isNumeric(cellValue) ? "number" : "text";
                        html.append("<td class=\"").append(cellClass).append("\">")
                            .append(escapeHtml(cellValue))
                            .append("</td>");
                    }
                }
                
                html.append("</tr>\n");
                continue;
            }
            
            // 表格结束
            if (inTable && !line.trim().startsWith("|")) {
                html.append("</table>\n");
                inTable = false;
                tableHeaderProcessed = false;
                rowNumber = 0;
            }
        }
        
        // 关闭未闭合的表格
        if (inTable) {
            html.append("</table>\n");
        }
        
        html.append("</div>\n");
        html.append("</div>\n");
        
        return html.toString();
    }
    
    /**
     * 判断字符串是否为数值（包括千分位格式）
     */
    private boolean isNumeric(String str) {
        if (str == null || str.isEmpty() || str.equals("-")) {
            return false;
        }
        // 移除千分位逗号和负号后判断
        String cleaned = str.replace(",", "").replace("-", "");
        if (cleaned.isEmpty()) {
            return false;
        }
        try {
            // 使用 BigDecimal 验证，而不是 double，确保财务计算的精确性
            new java.math.BigDecimal(cleaned);
            return true;
        } catch (NumberFormatException e) {
            return false;
        }
    }
    
    /**
     * 获取Excel风格的HTML样式
     */
    private String getHtmlStyle() {
        return "* {\n" +
                "    margin: 0;\n" +
                "    padding: 0;\n" +
                "    box-sizing: border-box;\n" +
                "}\n" +
                "body {\n" +
                "    font-family: 'Segoe UI', Tahoma, Geneva, Verdana, sans-serif;\n" +
                "    background: #f0f0f0;\n" +
                "    padding: 20px;\n" +
                "}\n" +
                ".excel-container {\n" +
                "    background: white;\n" +
                "    box-shadow: 0 2px 10px rgba(0,0,0,0.1);\n" +
                "    border-radius: 4px;\n" +
                "    overflow: hidden;\n" +
                "}\n" +
                ".table-wrapper {\n" +
                "    overflow: auto;\n" +
                "    max-height: 90vh;\n" +
                "    position: relative;\n" +
                "}\n" +
                "table {\n" +
                "    border-collapse: collapse;\n" +
                "    width: 100%;\n" +
                "    background: white;\n" +
                "    font-size: 11px;\n" +
                "}\n" +
                "/* 行号列 */\n" +
                "th.row-header,\n" +
                "td.row-header {\n" +
                "    background: #f8f9fa;\n" +
                "    color: #666;\n" +
                "    text-align: center;\n" +
                "    font-weight: 600;\n" +
                "    min-width: 40px;\n" +
                "    border-right: 2px solid #d0d0d0;\n" +
                "    position: sticky;\n" +
                "    left: 0;\n" +
                "    z-index: 2;\n" +
                "    font-size: 10px;\n" +
                "}\n" +
                "/* 列头 */\n" +
                "th.col-header {\n" +
                "    background: #f8f9fa;\n" +
                "    color: #666;\n" +
                "    text-align: center;\n" +
                "    font-weight: 600;\n" +
                "    padding: 6px 8px;\n" +
                "    border: 1px solid #d0d0d0;\n" +
                "    position: sticky;\n" +
                "    top: 0;\n" +
                "    z-index: 1;\n" +
                "    font-size: 11px;\n" +
                "}\n" +
                "/* 左上角单元格 */\n" +
                "th.corner {\n" +
                "    background: #f8f9fa;\n" +
                "    border: 1px solid #d0d0d0;\n" +
                "    border-right: 2px solid #d0d0d0;\n" +
                "    position: sticky;\n" +
                "    left: 0;\n" +
                "    top: 0;\n" +
                "    z-index: 3;\n" +
                "}\n" +
                "/* 数据单元格 */\n" +
                "td {\n" +
                "    padding: 4px 8px;\n" +
                "    border: 1px solid #e0e0e0;\n" +
                "    min-width: 80px;\n" +
                "    max-width: 300px;\n" +
                "    white-space: nowrap;\n" +
                "    overflow: hidden;\n" +
                "    text-overflow: ellipsis;\n" +
                "    font-family: 'Calibri', 'Arial', sans-serif;\n" +
                "    font-size: 11px;\n" +
                "    color: #000;\n" +
                "}\n" +
                "/* 数值单元格右对齐 */\n" +
                "td.number {\n" +
                "    text-align: right;\n" +
                "    font-family: 'Consolas', 'Courier New', monospace;\n" +
                "}\n" +
                "/* 文本单元格左对齐 */\n" +
                "td.text {\n" +
                "    text-align: left;\n" +
                "}\n" +
                "/* 悬停效果 */\n" +
                "tr:hover td {\n" +
                "    background: #f0f8ff;\n" +
                "}\n" +
                "/* 选中效果 */\n" +
                "td:hover {\n" +
                "    outline: 2px solid #4285f4;\n" +
                "    outline-offset: -1px;\n" +
                "    cursor: cell;\n" +
                "}\n" +
                "/* 滚动条样式 */\n" +
                ".table-wrapper::-webkit-scrollbar {\n" +
                "    width: 12px;\n" +
                "    height: 12px;\n" +
                "}\n" +
                ".table-wrapper::-webkit-scrollbar-track {\n" +
                "    background: #f1f1f1;\n" +
                "}\n" +
                ".table-wrapper::-webkit-scrollbar-thumb {\n" +
                "    background: #888;\n" +
                "    border-radius: 6px;\n" +
                "}\n" +
                ".table-wrapper::-webkit-scrollbar-thumb:hover {\n" +
                "    background: #555;\n" +
                "}\n";
    }
    
    /**
     * 转义HTML特殊字符
     */
    private String escapeHtml(String text) {
        if (text == null) return "";
        return text.replace("&", "&amp;")
                   .replace("<", "&lt;")
                   .replace(">", "&gt;")
                   .replace("\"", "&quot;")
                   .replace("'", "&#39;");
    }
    
    @Override
    public String getAllCellValues(MultipartFile file) throws Exception {
        log.info("开始获取Excel文件所有单元格的值: {}", file.getOriginalFilename());
        
        StringBuilder result = new StringBuilder();
        InputStream inputStream = file.getInputStream();
        Workbook workbook = WorkbookFactory.create(inputStream);
        
        for (int sheetIndex = 0; sheetIndex < workbook.getNumberOfSheets(); sheetIndex++) {
            Sheet sheet = workbook.getSheetAt(sheetIndex);
            result.append("### 工作表: ").append(sheet.getSheetName()).append("\n\n");
            
            if (sheet.getLastRowNum() < 0) {
                result.append("*该工作表为空*\n\n");
                continue;
            }
            
            result.append("```\n");
            
            for (Row row : sheet) {
                if (row == null) {
                    continue;
                }
                
                int rowNum = row.getRowNum() + 1;
                for (Cell cell : row) {
                    if (cell == null) {
                        continue;
                    }
                    
                    int colNum = cell.getColumnIndex() + 1;
                    String cellAddress = getCellAddress(rowNum, colNum);
                    String cellValue = getCellValue(cell);
                    
                    if (!cellValue.trim().isEmpty()) {
                        result.append("Cell[").append(cellAddress).append("] = ")
                              .append(cellValue).append("\n");
                    }
                }
            }
            
            result.append("```\n\n");
        }
        
        workbook.close();
        inputStream.close();
        
        log.info("获取单元格值完成");
        return result.toString();
    }
    
    /**
     * 获取单元格的值（显示计算结果，不显示公式）
     * 使用会计数字格式：_ * #,##0_ ;_ * -#,##0_ ;_ * "-"??_ ;_ @_
     */
    private String getCellValue(Cell cell) {
        if (cell == null) {
            return "";
        }
        
        CellType cellType = cell.getCellType();
        
        // 对于公式单元格，获取公式计算后的结果类型
        if (cellType == CellType.FORMULA) {
            cellType = cell.getCachedFormulaResultType();
        }
        
        // 处理不同类型的单元格
        switch (cellType) {
            case STRING:
                return cell.getStringCellValue();
                
            case NUMERIC:
                // 检查是否是日期
                if (org.apache.poi.ss.usermodel.DateUtil.isCellDateFormatted(cell)) {
                    Date date = cell.getDateCellValue();
                    return DateUtil.formatDateTime(date);
                }
                
                // 处理数值（包括公式计算结果）
                // 使用会计格式：_ * #,##0_ ;_ * -#,##0_ ;_ * "-"??_ ;_ @_
                // 小数位为0，所有数值四舍五入为整数
                try {
                    double value = cell.getNumericCellValue();
                    
                    // 四舍五入到整数
                    long roundedValue = Math.round(value);
                    
                    // 零值显示为横线
                    if (roundedValue == 0) {
                        return "-";
                    }
                    
                    // 负数：带负号和千分位
                    if (roundedValue < 0) {
                        return String.format("-%,d", Math.abs(roundedValue));
                    }
                    
                    // 正数：千分位格式
                    return String.format("%,d", roundedValue);
                    
                } catch (Exception e) {
                    // 使用DataFormatter作为备选方案
                    return dataFormatter.formatCellValue(cell);
                }
                
            case BOOLEAN:
                return String.valueOf(cell.getBooleanCellValue());
                
            case BLANK:
                return "";
                
            case ERROR:
                return "#ERROR";
                
            default:
                // 使用DataFormatter作为默认格式化方式
                return dataFormatter.formatCellValue(cell);
        }
    }
    
    
    /**
     * 获取单元格地址（如A1, B2等）
     */
    private String getCellAddress(int row, int col) {
        StringBuilder address = new StringBuilder();
        
        // 转换列号为字母
        while (col > 0) {
            col--;
            address.insert(0, (char) ('A' + (col % 26)));
            col /= 26;
        }
        
        address.append(row);
        return address.toString();
    }
    
    /**
     * 格式化文件大小
     */
    private String formatFileSize(long size) {
        if (size < 1024) {
            return size + " B";
        } else if (size < 1024 * 1024) {
            return String.format("%.2f KB", size / 1024.0);
        } else {
            return String.format("%.2f MB", size / (1024.0 * 1024.0));
        }
    }
    
    /**
     * 转义Markdown特殊字符
     */
    private String escapeMarkdown(String text) {
        if (text == null || text.isEmpty()) {
            return "";
        }
        // 替换Markdown表格中的管道符
        return text.replace("|", "&#124;")
                   .replace("\n", "<br>")
                   .replace("\r", "");
    }
}

