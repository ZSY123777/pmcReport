package com.poi.service.impl;

import com.poi.service.BomCalcService;
import com.poi.service.ExcelFileService;
import lombok.extern.slf4j.Slf4j;
import org.apache.poi.ss.usermodel.*;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.util.*;
import java.util.concurrent.atomic.AtomicInteger;
import org.apache.poi.ss.usermodel.DataFormatter;

/**
 * BOM大替代组计算服务实现类
 */
@Slf4j
@Service
public class BomCalcServiceImpl implements BomCalcService {
    
    @Autowired
    private ExcelFileService excelFileService;
    
    // 列索引：E=4, F=5, O=14, Q=16 (0-based: E=4, F=5, O=14, Q=16)
    // 注意：仅基于O列（替代组）值进行分组，不考虑B列（BOM号）
    private static final int COL_E = 4;  // E列：从Excel导入
    private static final int COL_F = 5;  // F列：料号
    private static final int COL_O = 14; // O列：替代组
    private static final int COL_Q = 16; // Q列：大替代组（输出列）

    /** xlsx 文件头 PK；xls (OLE2) 文件头 D0 CF 11 E0 A1 B1 1A E1 */
    private static boolean isExcelMagic(byte[] bytes) {
        if (bytes == null || bytes.length < 8) return false;
        if (bytes[0] == 0x50 && bytes[1] == 0x4B) return true; // xlsx
        if (bytes[0] == (byte) 0xD0 && bytes[1] == (byte) 0xCF && bytes[2] == 0x11 && bytes[3] == (byte) 0xE0) return true; // xls
        return false;
    }

    @Override
    public Map<String, Object> calculateBomCalc(MultipartFile file) throws Exception {
        log.info("开始计算BOM大替代组");
        
        // 1. 读取Excel文件（先读入字节再解析，避免 MultipartFile 流导致 POI 报 UNKNOWN）
        byte[] bytes = file.getBytes();
        if (bytes == null || bytes.length == 0) {
            throw new IllegalArgumentException("文件为空，请选择有效的 Excel 文件后重试");
        }
        if (!isExcelMagic(bytes)) {
            throw new IllegalArgumentException("不支持的文件格式，请上传 .xlsx 或 .xls 格式的 Excel 文件");
        }
        Workbook workbook = WorkbookFactory.create(new ByteArrayInputStream(bytes));
        Sheet sheet = workbook.getSheetAt(0); // 读取第一个工作表
        
        log.info("工作表名称: {}, 总行数: {}", sheet.getSheetName(), sheet.getLastRowNum() + 1);
        
        
        // 1. 读取Excel数据到行数据对象列表
        List<ExcelRowData> rowDataList = new ArrayList<>();
        DataFormatter formatter = new DataFormatter();
        
        for(int row = 1; row <= sheet.getLastRowNum(); row++) {
            Row currentRow = sheet.getRow(row);
            if (currentRow == null) {
                continue;
            }
            
            String e = "";
            String f = "";
            String o = "";
            int p = 0;
            
            // 安全读取E列（BOM）
            Cell cellE = currentRow.getCell(COL_E);
            if (cellE != null) {
                e = formatter.formatCellValue(cellE).trim();
            }
            
            // 安全读取F列（料号）
            Cell cellF = currentRow.getCell(COL_F);
            if (cellF != null) {
                f = formatter.formatCellValue(cellF).trim();
            }
            
            // 安全读取O列（临时替代组）
            Cell cellO = currentRow.getCell(COL_O);
            if (cellO != null) {
                o = formatter.formatCellValue(cellO).trim();
            }

            // 安全读取P列（bom索引）
            Cell cellP = currentRow.getCell(15);
            if (cellP != null) {
                try {
                    p = (int) cellP.getNumericCellValue();
                } catch (Exception ex) {
                    // 如果读取失败，保持默认值0
                }
            }
            
            // 创建行数据对象并添加到列表
            ExcelRowData rowData = new ExcelRowData(e, f, o, row, p);
            rowDataList.add(rowData);
        }
        
        log.info("读取到 {} 行数据", rowDataList.size());
        
        // 2. 计算最终替代组（核心逻辑）
        calculateFinalAltGroup(rowDataList);
        
        log.info("最终替代组计算完成");
        
        // 3. 将Q列值写入Excel
        for (ExcelRowData rowData : rowDataList) {
            Row currentRow = sheet.getRow(rowData.getRowIndex());
            if (currentRow != null && rowData.getQ() != null && !rowData.getQ().isEmpty()) {
                currentRow.createCell(COL_Q, CellType.STRING).setCellValue(rowData.getQ());
            }
        }
        
        log.info("Q列写入完成");
        
        // 4. 收集E F O Q列的数据用于前端展示
        // 注意：这里不再需要重新读取，直接使用rowDataList
        List<Map<String, String>> tableData = new ArrayList<>();
        for (ExcelRowData rowData : rowDataList) {
            Map<String, String> rowMap = new HashMap<>();
            rowMap.put("E", rowData.getE() != null ? rowData.getE() : "");
            rowMap.put("F", rowData.getF() != null ? rowData.getF() : "");
            rowMap.put("O", rowData.getO() != null ? rowData.getO() : "");
            rowMap.put("Q", rowData.getQ() != null ? rowData.getQ() : "");
            tableData.add(rowMap);
        }
        
        log.info("收集到 {} 行数据用于前端展示", tableData.size());
        
        // 5. 创建第二个sheet（汇总表）
        Sheet summarySheet = workbook.createSheet("汇总");
        createSummarySheet(summarySheet, rowDataList);
        log.info("第二个sheet（汇总表）创建完成");
        
        // 6. 保存处理后的文件
        ByteArrayOutputStream outputStream = new ByteArrayOutputStream();
        workbook.write(outputStream);
        workbook.close();

        // 创建新的MultipartFile用于保存
        byte[] fileBytes = outputStream.toByteArray();
        MultipartFile processedFile = new ProcessedMultipartFile(
            "processed_" + file.getOriginalFilename(),
            fileBytes
        );
        
        // 保存到数据库
        Integer fileId = excelFileService.uploadFile(processedFile);
        
        log.info("文件已保存，文件ID: {}", fileId);
        
        // 返回结果
        Map<String, Object> result = new HashMap<>();
        result.put("file_id", fileId);
        result.put("file_name", processedFile.getOriginalFilename());
        result.put("table_data", tableData);
        
        return result;
    }
    
    /**
     * 计算最终替代组（核心逻辑）
     * 
     * 规则：
     * 1. 严格按输入数据的物理排序（从上到下）处理每个BOM组
     * 2. 全局复用：维护「料号→最终替代组」字典，跨BOM的相同料号复用首次分配的q值
     * 3. 同组赋值：同一BOM内，同一临时替代组的料号共享同一个q值
     * 4. 空组处理：临时替代组为空/空白/特殊符号时，按「空组_料号」标识为独立组
     * 5. 重复料号：同一BOM内同一料号多次出现，仅首次参与组映射，后续直接复用q值
     * 6. q值规则：q值从q1开始全局连续递增，无重复、无断号
     * 
     * @param rowDataList 行数据列表（输入输出参数，会修改q字段）
     */
    private void calculateFinalAltGroup(List<ExcelRowData> rowDataList) {
        if (rowDataList == null || rowDataList.isEmpty()) {
            return;
        }
        
        // 全局字典：料号 → q值（跨BOM复用）
        Map<String, String> partNoToQ = new HashMap<>();
        
        // q值计数器（从1开始）
        AtomicInteger qCounter = new AtomicInteger(1);
        
        // 当前BOM组内的临时替代组映射：临时替代组标识 → q值
        Map<String, String> currentBomGroupToQ = new HashMap<>();
        
        // 当前BOM组内已处理的料号集合（用于去重）
        Set<String> currentBomProcessedParts = new HashSet<>();
        
        String currentBom = null;
        
        // 严格按物理排序处理每一行
        for (ExcelRowData rowData : rowDataList) {
            String bom = rowData.getE();
            String partNo = rowData.getF();
            String tempAltGroup = rowData.getO();
            
            // 跳过空BOM或空料号
            if (bom == null || bom.isEmpty() || partNo == null || partNo.isEmpty()) {
                continue;
            }
            
            // 判断是否进入新的BOM组
            boolean isNewBom = !bom.equals(currentBom);
            if (isNewBom) {
                // 重置当前BOM组的临时变量
                currentBom = bom;
                currentBomGroupToQ.clear();
                currentBomProcessedParts.clear();
            }
            
            // 规则5：同一BOM内同一料号多次出现，仅首次参与组映射，后续直接复用q值
            if (currentBomProcessedParts.contains(partNo)) {
                // 如果该料号已有全局q值，直接复用
                if (partNoToQ.containsKey(partNo)) {
                    rowData.setQ(partNoToQ.get(partNo));
                }
                continue;
            }else{
                  // 标记该料号已处理
                 currentBomProcessedParts.add(partNo);
            }
            
            
            // 规则4：空组处理
            String groupKey;
            if (tempAltGroup == null || tempAltGroup.trim().isEmpty()) {
                // 空组：使用「空组_料号」作为独立组标识
                groupKey = "空组_" + partNo;
            } else {
                // 非空组：使用临时替代组值（严格字符匹配，区分大小写和空格）
                groupKey = tempAltGroup.trim();
            }
            
            // 规则2：全局复用 - 检查料号是否已有全局q值
            if (partNoToQ.containsKey(partNo)) {
                String existingQ = partNoToQ.get(partNo);
                rowData.setQ(existingQ);
                // 规则3：同组赋值 - 将当前组的q值也记录到当前BOM组映射中
                currentBomGroupToQ.put(groupKey, existingQ);
                continue;
            }
            
            // 规则3：同组赋值 - 检查当前BOM组内是否已有该临时替代组的q值
            String groupQ = currentBomGroupToQ.get(groupKey);
            if (groupQ != null) {
                // 组内已有q值，复用
                rowData.setQ(groupQ);
                partNoToQ.put(partNo, groupQ);
                continue;
            }

            // ========== 规则7（优化后）：找同BOM、同替代组的已处理行，复用q值 ==========
            String existingGroupQ = null;
            // 仅遍历已处理的行（避免拿未处理行的空q值），但简化为遍历全量+判空+过滤自身
            for (ExcelRowData rowData1 : rowDataList) {
                // 1. 过滤自身（当前处理的行，q值还没设置）
                if (rowData1 == rowData) {
                    continue;
                }
                // 2. 判空（避免NPE）
                String e1 = rowData1.getE();
                String f1 = rowData1.getF();
                String o1 = rowData1.getO();
                if (e1.equals(bom)  && o1.equals(tempAltGroup)) {
                    //用f1做key，去判断该f1是否已经存在q值
                    if (partNoToQ.containsKey(f1)) {
                        existingGroupQ = partNoToQ.get(f1);
                        break;
                    }
                }
            }
            // 如果找到有效q值，复用
            if (existingGroupQ != null) {
                rowData.setQ(existingGroupQ);
                partNoToQ.put(partNo, existingGroupQ);
                currentBomGroupToQ.put(groupKey, existingGroupQ); // 同步到组缓存
                continue;
            }
            
            //如果以上都找不到，则分配新的q值
            if (rowData.getQ() == null || rowData.getQ().isEmpty()) {
                String newQ = "q" + qCounter.getAndIncrement();
                rowData.setQ(newQ);
                partNoToQ.put(partNo, newQ);
                currentBomGroupToQ.put(groupKey, newQ);
            }

        }
        
        log.info("最终替代组计算完成，共分配 {} 个q值", qCounter.get() - 1);
    }
    
    /**
     * 创建汇总sheet（第二个sheet）
     * 包含E列、F列、Q列，以及Q列去掉"q"前缀后的第四列
     * 按第四列、E列、F列排序
     * 
     * @param summarySheet 汇总sheet对象
     * @param rowDataList 行数据列表
     */
    private void createSummarySheet(Sheet summarySheet, List<ExcelRowData> rowDataList) {
        // 收集所有有效数据（有Q值的行）
        List<SummaryRowData> summaryDataList = new ArrayList<>();
        for (ExcelRowData rowData : rowDataList) {
            String q = rowData.getQ();
            if (q == null || q.isEmpty()) {
                continue;
            }
            String e = rowData.getE() != null ? rowData.getE() : "";
            String f = rowData.getF() != null ? rowData.getF() : "";
            // Q列去掉"q"前缀，如果Q列是"q1"，则第四列为"1"
            String qWithoutPrefix = q.replaceFirst("^q", "");
            summaryDataList.add(new SummaryRowData(e, f, q, qWithoutPrefix));
        }
        
        // 排序：先按第四列（去掉"q"的列）排序，再按E列排序，再按F列排序
        summaryDataList.sort((a, b) -> {
            // 先按第四列排序（数字优先，然后字符串）
            int cmp = compareQWithoutPrefix(a.qWithoutPrefix, b.qWithoutPrefix);
            if (cmp != 0) {
                return cmp;
            }
            // 再按E列排序
            cmp = (a.e != null ? a.e : "").compareTo(b.e != null ? b.e : "");
            if (cmp != 0) {
                return cmp;
            }
            // 最后按F列排序
            return (a.f != null ? a.f : "").compareTo(b.f != null ? b.f : "");
        });
        
        // 创建表头
        Row headerRow = summarySheet.createRow(0);
        CellStyle headerStyle = summarySheet.getWorkbook().createCellStyle();
        Font headerFont = summarySheet.getWorkbook().createFont();
        headerFont.setBold(true);
        headerStyle.setFont(headerFont);
        headerStyle.setFillForegroundColor(IndexedColors.GREY_25_PERCENT.getIndex());
        headerStyle.setFillPattern(FillPatternType.SOLID_FOREGROUND);
        headerStyle.setAlignment(HorizontalAlignment.CENTER);
        headerStyle.setVerticalAlignment(VerticalAlignment.CENTER);
        headerStyle.setBorderBottom(BorderStyle.THIN);
        headerStyle.setBorderTop(BorderStyle.THIN);
        headerStyle.setBorderLeft(BorderStyle.THIN);
        headerStyle.setBorderRight(BorderStyle.THIN);
        
        int colIndex = 0;
        headerRow.createCell(colIndex++).setCellValue("E列");
        headerRow.createCell(colIndex++).setCellValue("F列");
        headerRow.createCell(colIndex++).setCellValue("Q列");
        headerRow.createCell(colIndex++).setCellValue("Q列(去q)");
        
        // 设置表头样式
        for (int i = 0; i < colIndex; i++) {
            Cell cell = headerRow.getCell(i);
            cell.setCellStyle(headerStyle);
        }
        
        // 写入数据
        int rowIndex = 1;
        CellStyle dataStyle = summarySheet.getWorkbook().createCellStyle();
        dataStyle.setBorderBottom(BorderStyle.THIN);
        dataStyle.setBorderTop(BorderStyle.THIN);
        dataStyle.setBorderLeft(BorderStyle.THIN);
        dataStyle.setBorderRight(BorderStyle.THIN);
        
        for (SummaryRowData summaryRow : summaryDataList) {
            Row dataRow = summarySheet.createRow(rowIndex++);
            colIndex = 0;
            
            Cell cellE = dataRow.createCell(colIndex++);
            cellE.setCellValue(summaryRow.e);
            cellE.setCellStyle(dataStyle);
            
            Cell cellF = dataRow.createCell(colIndex++);
            cellF.setCellValue(summaryRow.f);
            cellF.setCellStyle(dataStyle);
            
            Cell cellQ = dataRow.createCell(colIndex++);
            cellQ.setCellValue(summaryRow.q);
            cellQ.setCellStyle(dataStyle);
            
            Cell cellQWithoutPrefix = dataRow.createCell(colIndex++);
            cellQWithoutPrefix.setCellValue(summaryRow.qWithoutPrefix);
            cellQWithoutPrefix.setCellStyle(dataStyle);
        }
        
        // 自动调整列宽
        for (int i = 0; i < 4; i++) {
            summarySheet.autoSizeColumn(i);
            // 设置最小列宽
            int currentWidth = summarySheet.getColumnWidth(i);
            summarySheet.setColumnWidth(i, Math.max(currentWidth, 3000));
        }
        
        log.info("汇总sheet创建完成，共 {} 行数据", rowIndex - 1);
    }
    
    /**
     * 比较Q列去掉"q"后的值（支持数字和字符串混合排序）
     * 数字优先，然后按字符串排序
     */
    private int compareQWithoutPrefix(String a, String b) {
        if (a == null) a = "";
        if (b == null) b = "";
        
        // 尝试将字符串转换为数字进行比较
        try {
            int numA = Integer.parseInt(a);
            try {
                int numB = Integer.parseInt(b);
                return Integer.compare(numA, numB);
            } catch (NumberFormatException e) {
                // a是数字，b不是，数字优先
                return -1;
            }
        } catch (NumberFormatException e) {
            try {
                int numB = Integer.parseInt(b);
                // a不是数字，b是，数字优先
                return 1;
            } catch (NumberFormatException ex) {
                // 都不是数字，按字符串比较
                return a.compareTo(b);
            }
        }
    }
    
    /**
     * 汇总行数据对象
     */
    private static class SummaryRowData {
        String e;  // E列
        String f;  // F列
        String q;  // Q列
        String qWithoutPrefix;  // Q列去掉"q"前缀
        
        SummaryRowData(String e, String f, String q, String qWithoutPrefix) {
            this.e = e;
            this.f = f;
            this.q = q;
            this.qWithoutPrefix = qWithoutPrefix;
        }
    }
    
    /**
     * Excel行数据对象
     * 用于存储每行的E、F、O、Q列数据
     */
    private static class ExcelRowData {
        private String e;  // E列值（BOM）
        private String f;  // F列值（料号）
        private String o;  // O列值（临时替代组）
        private String q;  // Q列值（最终替代组）
        private int rowIndex;  // 行索引（从1开始，对应Excel行号）
        private int bomIndex;  // bom所在其临时替代组索引
        
        public ExcelRowData(String e, String f, String o, int rowIndex, int bomIndex) {
            this.e = e;
            this.f = f;
            this.o = o;
            this.q = "";
            this.rowIndex = rowIndex;
            this.bomIndex = bomIndex;
        }
        
        public String getE() {
            return e;
        }
        
        public void setE(String e) {
            this.e = e;
        }
        
        public String getF() {
            return f;
        }
        
        public void setF(String f) {
            this.f = f;
        }
        
        public String getO() {
            return o;
        }
        
        public void setO(String o) {
            this.o = o;
        }
        
        public String getQ() {
            return q;
        }
        
        public void setQ(String q) {
            this.q = q;
        }
        
        public int getRowIndex() {
            return rowIndex;
        }
        
        public void setRowIndex(int rowIndex) {
            this.rowIndex = rowIndex;
        }
        
        public int getBomIndex() {
            return bomIndex;
        }
        
        public void setBomIndex(int bomIndex) {
            this.bomIndex = bomIndex;
        }
    }
    
    /**
     * 处理后的文件包装类
     */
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
            return content != null ? content.length : 0;
        }
        
        @Override
        public byte[] getBytes() {
            return content != null ? content.clone() : new byte[0];
        }
        
        @Override
        public java.io.InputStream getInputStream() {
            return new java.io.ByteArrayInputStream(content != null ? content : new byte[0]);
        }
        
        @Override
        public void transferTo(java.io.File dest) throws java.io.IOException, IllegalStateException {
            java.nio.file.Files.write(dest.toPath(), content != null ? content : new byte[0]);
        }
    }
    
    @Override
    public ResponseEntity<byte[]> downloadFile(Integer fileId) throws Exception {
        com.poi.entity.ExcelFile excelFile = excelFileService.getFileById(fileId);
        if (excelFile == null || excelFile.getFileData() == null) {
            throw new Exception("文件不存在");
        }
        
        String fileName = excelFile.getFileName();
        
        // 对文件名进行URL编码，处理中文字符
        String encodedFileName;
        try {
            encodedFileName = java.net.URLEncoder.encode(fileName, "UTF-8")
                .replace("+", "%20"); // 将+替换为%20，符合RFC 3986
        } catch (java.io.UnsupportedEncodingException e) {
            // 如果编码失败，使用原始文件名（可能在某些浏览器中无法正确显示中文）
            encodedFileName = fileName;
        }
        
        HttpHeaders headers = new HttpHeaders();
        headers.setContentType(MediaType.APPLICATION_OCTET_STREAM);
        
        // 使用RFC 5987格式设置Content-Disposition，支持中文文件名
        // 格式：attachment; filename="encoded_filename"; filename*=UTF-8''encoded_filename
        String contentDisposition = String.format(
            "attachment; filename=\"%s\"; filename*=UTF-8''%s",
            encodedFileName, encodedFileName
        );
        headers.add("Content-Disposition", contentDisposition);
        
        return ResponseEntity.ok()
            .headers(headers)
            .body(excelFile.getFileData());
    }
}
