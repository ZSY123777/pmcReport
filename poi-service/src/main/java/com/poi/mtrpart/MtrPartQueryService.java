package com.poi.mtrpart;

import lombok.extern.slf4j.Slf4j;
import org.apache.poi.ss.usermodel.*;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

@Slf4j
@Service
public class MtrPartQueryService {

    private static final String PART_NO_HEADER = "料号";
    private static final String[] EXPORT_HEADERS = {
            "料号", "项目号", "项目名称", "PM", "外部品名", "制造商"
    };

    private final MaterialBasicInfoRepository repository;

    public MtrPartQueryService(MaterialBasicInfoRepository repository) {
        this.repository = repository;
    }

    /**
     * 根据料号列表查询并聚合物料基础信息，严格保持输入顺序。
     */
    public List<MaterialBasicInfoDTO> queryByPartNos(List<String> partNoList) {
        List<String> normalized = MaterialBasicInfoAggregator.normalizePartNoList(partNoList);
        if (normalized.isEmpty()) {
            throw new IllegalArgumentException("请提供至少一个料号");
        }

        List<String> queryKeys = MaterialBasicInfoAggregator.distinctPartNos(normalized);
        log.info("料号查询: 输入 {} 个，去重后查询 {} 个", normalized.size(), queryKeys.size());

        Map<String, String> extPnByPartNo = MaterialBasicInfoRepository.toExtPnMap(
                repository.findBasicInfoByPartNos(queryKeys));
        Map<String, List<MtrProjectRow>> projectsByPartNo = MaterialBasicInfoRepository.groupProjects(
                repository.findProjectsByPartNos(queryKeys));
        Map<String, List<MtrMpnRow>> mpnByPartNo = MaterialBasicInfoRepository.groupMpn(
                repository.findMpnByPartNos(queryKeys));

        return MaterialBasicInfoAggregator.aggregate(
                normalized, extPnByPartNo, projectsByPartNo, mpnByPartNo);
    }

    /**
     * 外发泰国新增物料：按料号批量回填项目 / 项目号 / 描述。
     * 一次 IN 查询（分批），同料号多项目取 ProjCode 排序后首条。
     */
    public List<MaterialAutofillDTO> autofillByPartNos(List<String> partNoList) {
        List<String> normalized = MaterialBasicInfoAggregator.normalizePartNoList(partNoList);
        if (normalized.isEmpty()) {
            throw new IllegalArgumentException("请先填写料号");
        }
        List<String> queryKeys = MaterialBasicInfoAggregator.distinctPartNos(normalized);
        log.info("料号自动获取: 输入 {} 个，去重后查询 {} 个", normalized.size(), queryKeys.size());

        List<MtrBasicInfoRow> basicRows = repository.findBasicInfoByPartNos(queryKeys);
        Map<String, String> descByPartNo = MaterialBasicInfoRepository.toDescTxtMap(basicRows);
        Map<String, List<MtrProjectRow>> projectsByPartNo = MaterialBasicInfoRepository.groupProjects(
                repository.findProjectsByPartNos(queryKeys));

        List<MaterialAutofillDTO> out = new ArrayList<>(queryKeys.size());
        for (String partNo : queryKeys) {
            MaterialAutofillDTO dto = new MaterialAutofillDTO();
            dto.setPartNo(partNo);
            String desc = descByPartNo.getOrDefault(partNo, "");
            dto.setDescription(desc);
            List<MtrProjectRow> projects = projectsByPartNo.get(partNo);
            if (projects != null && !projects.isEmpty()) {
                MtrProjectRow first = projects.get(0);
                dto.setProjectNo(nullToEmpty(first.getProjCode()));
                dto.setProject(nullToEmpty(first.getProjName()));
            } else {
                dto.setProjectNo("");
                dto.setProject("");
            }
            boolean found = !desc.isEmpty()
                    || !dto.getProject().isEmpty()
                    || !dto.getProjectNo().isEmpty()
                    || descByPartNo.containsKey(partNo)
                    || (projects != null && !projects.isEmpty());
            dto.setFound(found);
            out.add(dto);
        }
        return out;
    }

    /** 便于前端按料号回填：LinkedHashMap 保序 */
    public Map<String, MaterialAutofillDTO> autofillMapByPartNos(List<String> partNoList) {
        List<MaterialAutofillDTO> list = autofillByPartNos(partNoList);
        Map<String, MaterialAutofillDTO> map = new LinkedHashMap<>(list.size());
        for (MaterialAutofillDTO dto : list) {
            map.put(dto.getPartNo(), dto);
        }
        return map;
    }

    /**
     * 按项目号批量解析项目名称。
     * 同项目号多条取首条 ProjName。
     */
    public Map<String, MaterialAutofillDTO> resolveProjectsByProjectNos(List<String> projectNoList) {
        List<String> normalized = MaterialBasicInfoAggregator.normalizePartNoList(projectNoList);
        if (normalized.isEmpty()) {
            return new LinkedHashMap<>();
        }
        List<String> queryKeys = MaterialBasicInfoAggregator.distinctPartNos(normalized);
        log.info("项目号自动获取: 输入 {} 个，去重后查询 {} 个", normalized.size(), queryKeys.size());

        Map<String, String> nameByCode = MaterialBasicInfoRepository.toProjNameByCodeMap(
                repository.findProjectsByProjCodes(queryKeys));

        Map<String, MaterialAutofillDTO> out = new LinkedHashMap<>(queryKeys.size());
        for (String code : queryKeys) {
            MaterialAutofillDTO dto = new MaterialAutofillDTO();
            dto.setProjectNo(code);
            String name = nameByCode.getOrDefault(code, "");
            dto.setProject(name);
            dto.setDescription("");
            dto.setPartNo("");
            dto.setFound(nameByCode.containsKey(code) || !name.isEmpty());
            out.put(code, dto);
        }
        return out;
    }

    /**
     * 按料号取 Vw_MtrBasicInfo.Rev 列表（同料号多行合并去重）。
     */
    public Map<String, List<String>> revsByPartNos(List<String> partNoList) {
        List<String> normalized = MaterialBasicInfoAggregator.normalizePartNoList(partNoList);
        if (normalized.isEmpty()) {
            return new LinkedHashMap<>();
        }
        List<String> queryKeys = MaterialBasicInfoAggregator.distinctPartNos(normalized);
        Map<String, List<String>> found = MaterialBasicInfoRepository.toRevsByPartNoMap(
                repository.findBasicInfoRevsByPartNos(queryKeys));
        Map<String, List<String>> out = new LinkedHashMap<>(queryKeys.size());
        for (String partNo : queryKeys) {
            out.put(partNo, found.getOrDefault(partNo, List.of()));
        }
        return out;
    }

    /**
     * 校验料号+版本：版本须落在同料号的 Rev 集合中。
     * @throws IllegalArgumentException 不通过时抛出可读中文错误
     */
    public void assertVersionInRevs(String partNo, String version) {
        String model = nullToEmpty(partNo);
        String ver = nullToEmpty(version);
        if (model.isEmpty() || ver.isEmpty()) {
            return;
        }
        Map<String, List<String>> revsMap = revsByPartNos(List.of(model));
        List<String> revs = revsMap.getOrDefault(model, List.of());
        if (revs.isEmpty()) {
            throw new IllegalArgumentException(
                    "料号「" + model + "」在物料库 Vw_MtrBasicInfo 中未找到版本(Rev)，无法校验「" + ver + "」");
        }
        for (String rev : revs) {
            if (ver.equalsIgnoreCase(nullToEmpty(rev))) {
                return;
            }
        }
        throw new IllegalArgumentException(
                "料号「" + model + "」的版本「" + ver + "」不在物料库 Rev 中（允许：" + String.join("、", revs) + "）");
    }

    private static String nullToEmpty(String value) {
        return value == null ? "" : value.trim();
    }

    public ResponseEntity<byte[]> buildTemplateDownload() throws Exception {
        try (Workbook workbook = new XSSFWorkbook()) {
            Sheet sheet = workbook.createSheet("料号");
            Row header = sheet.createRow(0);
            header.createCell(0).setCellValue(PART_NO_HEADER);
            sheet.setColumnWidth(0, 20 * 256);
            return buildExcelResponse(workbook, "料号查询模板.xlsx");
        }
    }

    public ResponseEntity<byte[]> importAndExport(MultipartFile file) throws Exception {
        List<String> partNos = parsePartNosFromExcel(file);
        List<MaterialBasicInfoDTO> items = queryByPartNos(partNos);
        return buildResultExcel(items, "料号查询结果.xlsx");
    }

    public ResponseEntity<byte[]> exportResults(List<MaterialBasicInfoDTO> items) throws Exception {
        if (items == null || items.isEmpty()) {
            throw new IllegalArgumentException("没有可导出的数据");
        }
        return buildResultExcel(items, "料号查询结果.xlsx");
    }

    private List<String> parsePartNosFromExcel(MultipartFile file) throws Exception {
        if (file == null || file.isEmpty()) {
            throw new IllegalArgumentException("文件不能为空");
        }
        String originalName = file.getOriginalFilename();
        if (originalName == null || (!originalName.endsWith(".xlsx") && !originalName.endsWith(".xls"))) {
            throw new IllegalArgumentException("只支持 Excel 文件（.xlsx / .xls）");
        }

        byte[] raw = file.getBytes();
        if (raw.length < 4) {
            throw new IllegalArgumentException("文件内容为空或已损坏，请重新选择 .xlsx 文件");
        }

        List<String> partNos = new java.util.ArrayList<>();
        DataFormatter formatter = new DataFormatter();
        try (Workbook workbook = openWorkbook(raw, originalName)) {
            Sheet sheet = workbook.getSheetAt(0);
            if (sheet == null) {
                throw new IllegalArgumentException("Excel 中没有工作表");
            }

            int partNoColumn = resolvePartNoColumn(sheet);
            int firstRow = sheet.getFirstRowNum();
            int lastRow = sheet.getLastRowNum();
            for (int r = firstRow + 1; r <= lastRow; r++) {
                Row row = sheet.getRow(r);
                if (row == null) {
                    continue;
                }
                String value = readCellAsString(row.getCell(partNoColumn), formatter);
                if (!value.isEmpty()) {
                    partNos.add(value);
                }
            }
        } catch (IllegalArgumentException e) {
            throw e;
        } catch (Exception e) {
            throw new IllegalArgumentException(formatParseError(originalName, e), e);
        }

        List<String> normalized = MaterialBasicInfoAggregator.normalizePartNoList(partNos);
        if (normalized.isEmpty()) {
            throw new IllegalArgumentException(
                    "Excel 中未找到有效料号：请在「料号」列（或 A 列）表头下至少填写一行料号后再选文件");
        }
        return normalized;
    }

    private static Workbook openWorkbook(byte[] raw, String originalName) throws Exception {
        if (raw[0] == 'P' && raw[1] == 'K') {
            try (ByteArrayInputStream in = new ByteArrayInputStream(raw)) {
                return WorkbookFactory.create(in);
            }
        }
        String lower = originalName == null ? "" : originalName.toLowerCase();
        if (lower.endsWith(".xlsx")) {
            try (ByteArrayInputStream in = new ByteArrayInputStream(raw)) {
                return new XSSFWorkbook(in);
            }
        }
        try (ByteArrayInputStream in = new ByteArrayInputStream(raw)) {
            return WorkbookFactory.create(in);
        }
    }

    private static String formatParseError(String originalName, Exception e) {
        String detail = e.getMessage() == null ? e.getClass().getSimpleName() : e.getMessage();
        if (detail.contains("UNKNOWN") || detail.contains("unsupported file type")) {
            return "无法识别 Excel 格式（" + nullToEmpty(originalName)
                    + "）。请使用本页「模板」下载的 .xlsx，或另存为 Excel 工作簿 (*.xlsx) 后再上传";
        }
        return "读取 Excel 失败：" + detail;
    }

    private int resolvePartNoColumn(Sheet sheet) {
        Row headerRow = sheet.getRow(sheet.getFirstRowNum());
        if (headerRow != null) {
            short lastCell = headerRow.getLastCellNum();
            for (int c = 0; c < lastCell; c++) {
                String text = readCellAsString(headerRow.getCell(c), new DataFormatter());
                if (PART_NO_HEADER.equals(text) || "PartNo".equalsIgnoreCase(text)) {
                    return c;
                }
            }
        }
        return 0;
    }

    private ResponseEntity<byte[]> buildResultExcel(List<MaterialBasicInfoDTO> items, String fileName) throws Exception {
        try (Workbook workbook = new XSSFWorkbook()) {
            Sheet sheet = workbook.createSheet("查询结果");
            Row header = sheet.createRow(0);
            for (int i = 0; i < EXPORT_HEADERS.length; i++) {
                header.createCell(i).setCellValue(EXPORT_HEADERS[i]);
                sheet.setColumnWidth(i, i == 5 ? 40 * 256 : 18 * 256);
            }

            int rowIndex = 1;
            for (MaterialBasicInfoDTO item : items) {
                Row row = sheet.createRow(rowIndex++);
                row.createCell(0).setCellValue(nullToEmpty(item.getPartNo()));
                row.createCell(1).setCellValue(nullToEmpty(item.getProjCode()));
                row.createCell(2).setCellValue(nullToEmpty(item.getProjName()));
                row.createCell(3).setCellValue(nullToEmpty(item.getPm()));
                row.createCell(4).setCellValue(nullToEmpty(item.getExtPN()));
                row.createCell(5).setCellValue(nullToEmpty(item.getManufacturerInfo()));
            }

            return buildExcelResponse(workbook, fileName);
        }
    }

    private ResponseEntity<byte[]> buildExcelResponse(Workbook workbook, String fileName) throws Exception {
        byte[] bytes;
        try (ByteArrayOutputStream bos = new ByteArrayOutputStream()) {
            workbook.write(bos);
            bytes = bos.toByteArray();
        }

        String encoded = URLEncoder.encode(fileName, StandardCharsets.UTF_8.name()).replace("+", "%20");
        HttpHeaders headers = new HttpHeaders();
        headers.setContentType(MediaType.APPLICATION_OCTET_STREAM);
        headers.add(HttpHeaders.CONTENT_DISPOSITION,
                "attachment; filename*=UTF-8''" + encoded);
        return ResponseEntity.ok().headers(headers).body(bytes);
    }

    private static String readCellAsString(Cell cell, DataFormatter formatter) {
        if (cell == null) {
            return "";
        }
        try {
            String text = formatter.formatCellValue(cell);
            return text == null ? "" : text.trim();
        } catch (Exception e) {
            return "";
        }
    }
}
