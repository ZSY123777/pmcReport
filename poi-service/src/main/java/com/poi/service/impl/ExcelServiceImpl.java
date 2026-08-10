package com.poi.service.impl;

import cn.hutool.core.date.DateUtil;
import com.poi.service.ExcelService;
import lombok.extern.slf4j.Slf4j;
import org.apache.poi.ss.usermodel.*;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;

import javax.servlet.http.HttpServletResponse;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.URLEncoder;
import java.util.*;

/**
 * Excel处理服务实现类
 * 
 * @author poi-service
 */
@Slf4j
@Service
public class ExcelServiceImpl implements ExcelService {
    
    @Override
    public List<Map<String, Object>> importExcel(MultipartFile file) throws Exception {
        log.info("开始导入Excel文件: {}", file.getOriginalFilename());
        return readExcel(file);
    }
    
    @Override
    public void exportExcel(HttpServletResponse response, List<Map<String, Object>> data, String fileName) throws Exception {
        log.info("开始导出Excel文件: {}", fileName);
        
        // 创建工作簿
        Workbook workbook = new XSSFWorkbook();
        Sheet sheet = workbook.createSheet("Sheet1");
        
        if (data != null && !data.isEmpty()) {
            // 创建表头
            Row headerRow = sheet.createRow(0);
            Map<String, Object> firstRow = data.get(0);
            List<String> headers = new ArrayList<>(firstRow.keySet());
            
            // 设置表头样式
            CellStyle headerStyle = workbook.createCellStyle();
            headerStyle.setFillForegroundColor(IndexedColors.GREY_25_PERCENT.getIndex());
            headerStyle.setFillPattern(FillPatternType.SOLID_FOREGROUND);
            Font headerFont = workbook.createFont();
            headerFont.setBold(true);
            headerStyle.setFont(headerFont);
            
            for (int i = 0; i < headers.size(); i++) {
                Cell cell = headerRow.createCell(i);
                cell.setCellValue(headers.get(i));
                cell.setCellStyle(headerStyle);
                sheet.setColumnWidth(i, 4000);
            }
            
            // 填充数据
            for (int i = 0; i < data.size(); i++) {
                Row row = sheet.createRow(i + 1);
                Map<String, Object> rowData = data.get(i);
                for (int j = 0; j < headers.size(); j++) {
                    Cell cell = row.createCell(j);
                    Object value = rowData.get(headers.get(j));
                    if (value != null) {
                        cell.setCellValue(value.toString());
                    }
                }
            }
        }
        
        // 设置响应头
        response.setContentType("application/vnd.openxmlformats-officedocument.spreadsheetml.sheet");
        response.setCharacterEncoding("utf-8");
        String encodedFileName = URLEncoder.encode(fileName, "UTF-8").replaceAll("\\+", "%20");
        response.setHeader("Content-disposition", "attachment;filename=" + encodedFileName + ".xlsx");
        
        // 写入输出流
        OutputStream outputStream = response.getOutputStream();
        workbook.write(outputStream);
        workbook.close();
        outputStream.flush();
        outputStream.close();
        
        log.info("Excel文件导出成功");
    }
    
    @Override
    public List<Map<String, Object>> readExcel(MultipartFile file) throws Exception {
        log.info("开始读取Excel文件: {}", file.getOriginalFilename());
        
        List<Map<String, Object>> result = new ArrayList<>();
        InputStream inputStream = file.getInputStream();
        
        // 创建工作簿
        Workbook workbook = WorkbookFactory.create(inputStream);
        
        // 读取第一个工作表
        Sheet sheet = workbook.getSheetAt(0);
        
        // 获取表头
        Row headerRow = sheet.getRow(0);
        if (headerRow == null) {
            workbook.close();
            inputStream.close();
            return result;
        }
        
        List<String> headers = new ArrayList<>();
        for (Cell cell : headerRow) {
            headers.add(getCellValue(cell));
        }
        
        // 读取数据行
        for (int i = 1; i <= sheet.getLastRowNum(); i++) {
            Row row = sheet.getRow(i);
            if (row == null) {
                continue;
            }
            
            Map<String, Object> rowData = new LinkedHashMap<>();
            for (int j = 0; j < headers.size(); j++) {
                Cell cell = row.getCell(j);
                String header = headers.get(j);
                String value = cell != null ? getCellValue(cell) : "";
                rowData.put(header, value);
            }
            result.add(rowData);
        }
        
        workbook.close();
        inputStream.close();
        
        log.info("Excel文件读取完成，共读取 {} 行数据", result.size());
        return result;
    }
    
    /**
     * 获取单元格的值
     */
    private String getCellValue(Cell cell) {
        if (cell == null) {
            return "";
        }
        
        switch (cell.getCellType()) {
            case STRING:
                return cell.getStringCellValue();
            case NUMERIC:
                if (org.apache.poi.ss.usermodel.DateUtil.isCellDateFormatted(cell)) {
                    Date date = cell.getDateCellValue();
                    return DateUtil.formatDateTime(date);
                } else{
                    return String.valueOf(cell.getNumericCellValue());
                }
            case BOOLEAN:
                return String.valueOf(cell.getBooleanCellValue());
            case FORMULA:
                return cell.getCellFormula();
            case BLANK:
                return "";
            default:
                return "";
        }
    }
}

