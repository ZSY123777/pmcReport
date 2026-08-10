package com.poi.service.impl;

import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.poi.entity.ExcelAppDocument;
import com.poi.entity.ExcelAppDocumentVersion;
import com.poi.mapper.ExcelAppDocumentMapper;
import com.poi.mapper.ExcelAppDocumentVersionMapper;
import com.poi.service.ExcelAppDocumentService;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;
import org.springframework.web.multipart.MultipartFile;

import java.time.LocalDateTime;
import java.util.*;

/**
 * 存储策略：上传的 byte[] 原样写入 file_data，下载时原样写出，不做 POI 解析、不拆 Sheet/单元格。
 * 后续数据分析应另读 file_data 或导出副本，勿在本服务的上传/下载链路中改写内容。
 */
@Slf4j
@Service
public class ExcelAppDocumentServiceImpl implements ExcelAppDocumentService {

    @Autowired
    private ExcelAppDocumentMapper excelAppDocumentMapper;

    @Autowired
    private ExcelAppDocumentVersionMapper excelAppDocumentVersionMapper;

    @Override
    @Transactional(rollbackFor = Exception.class)
    public Map<String, Object> create(String docKey, MultipartFile file, String remark, String createdBy) throws Exception {
        validateDocKey(docKey);
        byte[] data = readAndValidate(file);
        String key = normalizeStoredDocKey(docKey);
        if (findActiveMetaByDocKeyCandidates(docKey) != null) {
            throw new IllegalArgumentException("文档键已存在：" + docKey);
        }
        ExcelAppDocument doc = buildEntity(key, file.getOriginalFilename(), file.getContentType(), data, remark, createdBy);
        doc.setVersionNo(1);
        doc.setCreatedAt(LocalDateTime.now());
        doc.setUpdatedAt(doc.getCreatedAt());
        doc.setDeleted(false);
        excelAppDocumentMapper.insert(doc);
        return toMetaMap(doc);
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public Map<String, Object> createAnyFile(String docKey, MultipartFile file, String remark, String createdBy) throws Exception {
        validateDocKey(docKey);
        byte[] data = readAndValidateAny(file);
        String key = normalizeStoredDocKey(docKey);
        if (findActiveMetaByDocKeyCandidates(docKey) != null) {
            throw new IllegalArgumentException("文档键已存在：" + docKey);
        }
        ExcelAppDocument doc = buildEntityAny(key, file.getOriginalFilename(), file.getContentType(), data, remark, createdBy);
        doc.setVersionNo(1);
        doc.setCreatedAt(LocalDateTime.now());
        doc.setUpdatedAt(doc.getCreatedAt());
        doc.setDeleted(false);
        excelAppDocumentMapper.insert(doc);
        return toMetaMap(doc);
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public Map<String, Object> createContentBytes(String docKey, byte[] data, String fileName, String contentType,
                                                  String remark, String createdBy) throws Exception {
        validateDocKey(docKey);
        if (data == null || data.length == 0) {
            throw new IllegalArgumentException("文件内容不能为空");
        }
        if (data.length > MAX_FILE_SIZE) {
            throw new IllegalArgumentException("文件大小不能超过50MB");
        }
        String key = normalizeStoredDocKey(docKey);
        if (findActiveMetaByDocKeyCandidates(docKey) != null) {
            throw new IllegalArgumentException("文档键已存在：" + docKey);
        }
        if (!StringUtils.hasText(fileName)) {
            fileName = key + ".xlsm";
        }
        ExcelAppDocument doc = buildEntity(key, fileName, contentType, data, remark, createdBy);
        doc.setVersionNo(1);
        doc.setDeleted(false);
        doc.setCreatedAt(LocalDateTime.now());
        doc.setUpdatedAt(doc.getCreatedAt());
        excelAppDocumentMapper.insert(doc);
        return toMetaMap(doc);
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public Map<String, Object> updateContent(String docKey, MultipartFile file, String updatedBy) throws Exception {
        return updateContentBytes(docKey, readAndValidate(file), file.getOriginalFilename(), file.getContentType(), null, updatedBy);
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public Map<String, Object> updateContentBytes(String docKey, byte[] data, String fileName, String contentType,
                                                  String remark, String updatedBy) throws Exception {
        validateDocKey(docKey);
        if (data == null || data.length == 0) {
            throw new IllegalArgumentException("文件内容不能为空");
        }
        if (data.length > MAX_FILE_SIZE) {
            throw new IllegalArgumentException("文件大小不能超过50MB");
        }
        ExcelAppDocument existing = findActiveWithFileDataByDocKeyCandidates(docKey);
        if (existing == null) {
            throw new IllegalArgumentException("文档不存在：" + docKey);
        }
        archiveCurrentVersion(existing);
        int newVer = existing.getVersionNo() == null ? 1 : existing.getVersionNo() + 1;
        LambdaUpdateWrapper<ExcelAppDocument> uw = new LambdaUpdateWrapper<>();
        uw.eq(ExcelAppDocument::getId, existing.getId())
                .set(ExcelAppDocument::getFileData, data)
                .set(ExcelAppDocument::getFileSize, (long) data.length)
                .set(ExcelAppDocument::getVersionNo, newVer)
                .set(ExcelAppDocument::getUpdatedAt, LocalDateTime.now());
        if (StringUtils.hasText(remark)) {
            uw.set(ExcelAppDocument::getRemark, remark.trim());
        }
        if (StringUtils.hasText(updatedBy)) {
            uw.set(ExcelAppDocument::getCreatedBy, updatedBy.trim());
        }
        excelAppDocumentMapper.update(null, uw);
        return getMeta(docKey);
    }

    @Override
    public ExcelAppDocument getActiveForDownload(String docKey) throws Exception {
        return getForDownload(docKey, null);
    }

    @Override
    public ExcelAppDocument getForDownload(String docKey, Integer versionNo) throws Exception {
        validateDocKey(docKey);
        ExcelAppDocument activeMeta = findActiveMetaByDocKeyCandidates(docKey);
        if (activeMeta == null) {
            throw new IllegalArgumentException("文档不存在：" + docKey);
        }
        String storedKey = activeMeta.getDocKey();
        if (versionNo == null || versionNo <= 0) {
            ExcelAppDocument doc = findActiveWithFileDataByDocKey(storedKey);
            if (doc == null || doc.getFileData() == null || doc.getFileData().length == 0) {
                throw new IllegalArgumentException("文档不存在：" + docKey);
            }
            return doc;
        }
        if (activeMeta.getVersionNo() != null && activeMeta.getVersionNo().equals(versionNo)) {
            ExcelAppDocument doc = findActiveWithFileDataByDocKey(storedKey);
            if (doc == null || doc.getFileData() == null || doc.getFileData().length == 0) {
                throw new IllegalArgumentException("版本不存在：v" + versionNo);
            }
            return doc;
        }
        ExcelAppDocumentVersion hist = excelAppDocumentVersionMapper.selectWithFileDataByDocKeyAndVersion(storedKey, versionNo);
        if (hist == null || hist.getFileData() == null || hist.getFileData().length == 0) {
            throw new IllegalArgumentException("版本不存在：v" + versionNo + "（" + docKey + "）");
        }
        return toDownloadView(activeMeta, hist);
    }

    @Override
    public Map<String, Object> getMeta(String docKey) throws Exception {
        ExcelAppDocument doc = findActiveMetaDocByDocKeyCandidates(docKey);
        if (doc == null) {
            throw new IllegalArgumentException("文档不存在：" + docKey);
        }
        return toMetaDocMap(doc);
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public Map<String, Object> updateRemarkMeta(String docKey, String remark, String updatedBy) throws Exception {
        validateDocKey(docKey);
        ExcelAppDocument existing = findActiveMetaByDocKeyCandidates(docKey);
        if (existing == null) {
            throw new IllegalArgumentException("文档不存在：" + docKey);
        }
        LambdaUpdateWrapper<ExcelAppDocument> uw = new LambdaUpdateWrapper<>();
        uw.eq(ExcelAppDocument::getId, existing.getId())
                .set(ExcelAppDocument::getRemark, remark != null ? remark.trim() : "")
                .set(ExcelAppDocument::getUpdatedAt, LocalDateTime.now());
        if (StringUtils.hasText(updatedBy)) {
            uw.set(ExcelAppDocument::getCreatedBy, updatedBy.trim());
        }
        excelAppDocumentMapper.update(null, uw);
        return getMeta(docKey);
    }

    @Override
    public List<Map<String, Object>> listActiveMeta() throws Exception {
        List<ExcelAppDocument> list = excelAppDocumentMapper.selectListActiveMeta();
        List<Map<String, Object>> out = new ArrayList<>();
        for (ExcelAppDocument d : list) {
            out.add(toListMetaMap(d));
        }
        return out;
    }

    @Override
    public List<Map<String, Object>> listMetaDocByDocKeyPrefix(String prefix) throws Exception {
        if (!StringUtils.hasText(prefix)) {
            throw new IllegalArgumentException("前缀不能为空");
        }
        String like = normalizeStoredDocKey(prefix).replace("%", "").replace("_", "[_]") + "%";
        List<ExcelAppDocument> list = excelAppDocumentMapper.selectListMetaDocByDocKeyPrefix(like);
        List<Map<String, Object>> out = new ArrayList<>();
        for (ExcelAppDocument d : list) {
            out.add(toMetaDocMap(d));
        }
        return out;
    }

    @Override
    public List<Map<String, Object>> listVersionMetas(String docKey) throws Exception {
        validateDocKey(docKey);
        ExcelAppDocument active = findActiveMetaDocByDocKeyCandidates(docKey);
        if (active == null) {
            throw new IllegalArgumentException("文档不存在：" + docKey);
        }
        String storedKey = active.getDocKey();
        Map<Integer, Map<String, Object>> byVer = new LinkedHashMap<>();
        try {
            List<ExcelAppDocumentVersion> hist = excelAppDocumentVersionMapper.selectListMetaByDocKey(storedKey);
            if (hist != null) {
                for (ExcelAppDocumentVersion v : hist) {
                    byVer.put(v.getVersionNo(), toVersionMetaMap(v, null, null));
                }
            }
        } catch (Exception e) {
            if (!isMissingVersionTable(e)) {
                throw e;
            }
        }
        Integer curVer = active.getVersionNo();
        if (curVer != null) {
            byVer.put(curVer, toVersionMetaMap(null, active, curVer));
        }
        List<Map<String, Object>> out = new ArrayList<>(byVer.values());
        out.sort((a, b) -> {
            int va = (Integer) a.get("versionNo");
            int vb = (Integer) b.get("versionNo");
            return Integer.compare(vb, va);
        });
        return out;
    }

    @Override
    public List<Map<String, Object>> listSheetMetasByBaseKey(String baseKey) throws Exception {
        validateDocKey(baseKey);
        String base = normalizeStoredDocKey(baseKey);
        // 兼容历史单下划线：demo_workbook_业务数据A 与标准双下划线：demo_workbook__业务数据A
        String likePrefix = base + "_%";
        List<ExcelAppDocument> list = excelAppDocumentMapper.selectListMetaByDocKeyPrefix(likePrefix);
        Map<String, Map<String, Object>> bySheet = new LinkedHashMap<>();
        String canonicalPrefix = base + "__";
        for (ExcelAppDocument d : list) {
            String sheetName = extractSheetNameFromDocKey(d.getDocKey(), base);
            if (!StringUtils.hasText(sheetName)) {
                continue;
            }
            Map<String, Object> m = toListMetaMap(d);
            m.put("sheetName", sheetName);
            m.put("storedDocKey", d.getDocKey());
            if (!bySheet.containsKey(sheetName)) {
                bySheet.put(sheetName, m);
                continue;
            }
            // 同一 Sheet 若同时存在单/双下划线键，优先保留标准 __ 键
            String existingKey = String.valueOf(bySheet.get(sheetName).get("storedDocKey"));
            if (d.getDocKey().startsWith(canonicalPrefix) && !existingKey.startsWith(canonicalPrefix)) {
                bySheet.put(sheetName, m);
            }
        }
        return new ArrayList<>(bySheet.values());
    }

    @Override
    public boolean existsActive(String docKey) throws Exception {
        return existsVersion(docKey, null);
    }

    @Override
    public boolean existsVersion(String docKey, Integer versionNo) throws Exception {
        validateDocKey(docKey);
        ExcelAppDocument active = findActiveMetaByDocKeyCandidates(docKey);
        if (active == null) {
            return false;
        }
        if (versionNo == null || versionNo <= 0) {
            return true;
        }
        if (active.getVersionNo() != null && active.getVersionNo().equals(versionNo)) {
            return true;
        }
        try {
            return excelAppDocumentVersionMapper.selectMetaByDocKeyAndVersion(active.getDocKey(), versionNo) != null;
        } catch (Exception e) {
            if (isMissingVersionTable(e)) {
                return false;
            }
            throw e;
        }
    }

    private void archiveCurrentVersion(ExcelAppDocument existing) {
        if (existing.getVersionNo() == null || existing.getFileData() == null) {
            return;
        }
        try {
            String key = existing.getDocKey();
            int ver = existing.getVersionNo();
            ExcelAppDocumentVersion old = excelAppDocumentVersionMapper.selectMetaByDocKeyAndVersion(key, ver);
            if (old != null) {
                return;
            }
            ExcelAppDocumentVersion row = new ExcelAppDocumentVersion();
            row.setDocumentId(existing.getId());
            row.setDocKey(key);
            row.setVersionNo(ver);
            row.setFileName(existing.getFileName());
            row.setContentType(existing.getContentType());
            row.setFileData(existing.getFileData());
            row.setFileSize(existing.getFileSize());
            row.setCreatedAt(LocalDateTime.now());
            excelAppDocumentVersionMapper.insert(row);
        } catch (Exception e) {
            if (isMissingVersionTable(e)) {
                log.warn("历史版本表 excel_app_document_version 未创建，跳过归档（上传仍会继续）");
                return;
            }
            throw e;
        }
    }

    private boolean isMissingVersionTable(Throwable e) {
        while (e != null) {
            String msg = e.getMessage();
            if (msg != null && msg.contains("excel_app_document_version")) {
                return true;
            }
            e = e.getCause();
        }
        return false;
    }

    private ExcelAppDocument toDownloadView(ExcelAppDocument active, ExcelAppDocumentVersion hist) {
        ExcelAppDocument doc = new ExcelAppDocument();
        doc.setId(active.getId());
        doc.setDocKey(active.getDocKey());
        doc.setFileName(hist.getFileName());
        doc.setContentType(hist.getContentType());
        doc.setFileData(hist.getFileData());
        doc.setFileSize(hist.getFileSize());
        doc.setVersionNo(hist.getVersionNo());
        return doc;
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public void delete(String docKey) throws Exception {
        validateDocKey(docKey);
        ExcelAppDocument existing = findActiveMetaByDocKeyCandidates(docKey);
        if (existing == null) {
            throw new IllegalArgumentException("文档不存在：" + docKey);
        }
        LambdaUpdateWrapper<ExcelAppDocument> uw = new LambdaUpdateWrapper<>();
        uw.eq(ExcelAppDocument::getId, existing.getId())
                .set(ExcelAppDocument::getDeleted, true)
                .set(ExcelAppDocument::getUpdatedAt, LocalDateTime.now());
        excelAppDocumentMapper.update(null, uw);
    }

    private byte[] readAndValidate(MultipartFile file) throws Exception {
        if (file == null || file.isEmpty()) {
            throw new IllegalArgumentException("文件不能为空");
        }
        if (file.getSize() > MAX_FILE_SIZE) {
            throw new IllegalArgumentException("文件大小不能超过50MB");
        }
        String fileName = file.getOriginalFilename();
        validateFileName(fileName);
        return file.getBytes();
    }

    private byte[] readAndValidateAny(MultipartFile file) throws Exception {
        if (file == null || file.isEmpty()) {
            throw new IllegalArgumentException("文件不能为空");
        }
        if (file.getSize() > MAX_FILE_SIZE) {
            throw new IllegalArgumentException("文件大小不能超过50MB");
        }
        if (!StringUtils.hasText(file.getOriginalFilename())) {
            throw new IllegalArgumentException("文件名不能为空");
        }
        return file.getBytes();
    }

    /** 从库中 doc_key 解析 Sheet 名（兼容 base__sheet 与 base_sheet） */
    private String extractSheetNameFromDocKey(String docKey, String baseKey) {
        String base = normalizeStoredDocKey(baseKey);
        String key = normalizeStoredDocKey(docKey);
        if (!StringUtils.hasText(base) || !StringUtils.hasText(key)) {
            return null;
        }
        String prefixDouble = base + "__";
        String prefixSingle = base + "_";
        if (key.startsWith(prefixDouble)) {
            return key.substring(prefixDouble.length());
        }
        if (key.startsWith(prefixSingle)) {
            return key.substring(prefixSingle.length());
        }
        return null;
    }

    private List<String> docKeyLookupCandidates(String docKey) {
        String canonical = normalizeStoredDocKey(docKey);
        List<String> candidates = new ArrayList<>();
        if (!StringUtils.hasText(canonical)) {
            return candidates;
        }
        candidates.add(canonical);
        String legacy = toLegacySingleSepDocKey(canonical);
        if (StringUtils.hasText(legacy) && !legacy.equals(canonical)) {
            candidates.add(legacy);
        }
        return candidates;
    }

    /** demo_workbook__业务数据A -> demo_workbook_业务数据A */
    private String toLegacySingleSepDocKey(String canonical) {
        if (!StringUtils.hasText(canonical)) {
            return canonical;
        }
        int idx = canonical.indexOf("__");
        if (idx < 0) {
            return canonical;
        }
        return canonical.substring(0, idx) + "_" + canonical.substring(idx + 2);
    }

    private ExcelAppDocument findActiveMetaByDocKeyCandidates(String docKey) {
        for (String key : docKeyLookupCandidates(docKey)) {
            ExcelAppDocument doc = excelAppDocumentMapper.selectActiveMetaByDocKey(key);
            if (doc != null) {
                return doc;
            }
        }
        return null;
    }

    private ExcelAppDocument findActiveMetaDocByDocKeyCandidates(String docKey) {
        for (String key : docKeyLookupCandidates(docKey)) {
            ExcelAppDocument doc = excelAppDocumentMapper.selectActiveMetaDocByDocKey(key);
            if (doc != null) {
                return doc;
            }
        }
        return null;
    }

    private ExcelAppDocument findActiveWithFileDataByDocKeyCandidates(String docKey) {
        for (String key : docKeyLookupCandidates(docKey)) {
            ExcelAppDocument doc = findActiveWithFileDataByDocKey(key);
            if (doc != null) {
                return doc;
            }
        }
        return null;
    }

    private ExcelAppDocument findActiveWithFileDataByDocKey(String docKey) {
        return excelAppDocumentMapper.selectActiveWithFileDataByDocKey(normalizeStoredDocKey(docKey));
    }

    private String normalizeStoredDocKey(String docKey) {
        if (docKey == null) {
            return null;
        }
        String s = docKey.trim();
        while (s.startsWith("?")) {
            s = s.substring(1).trim();
        }
        s = s.replace("\uFEFF", "").replace("\u00A0", "");
        return s.trim();
    }

    private void validateDocKey(String docKey) {
        if (!StringUtils.hasText(docKey)) {
            throw new IllegalArgumentException("文档键 docKey 不能为空");
        }
        if (docKey.trim().length() > 120) {
            throw new IllegalArgumentException("文档键长度不能超过120");
        }
    }

    private void validateFileName(String fileName) {
        if (!StringUtils.hasText(fileName)) {
            throw new IllegalArgumentException("文件名不能为空");
        }
        String lower = fileName.toLowerCase(Locale.ROOT);
        if (!lower.endsWith(".xlsx") && !lower.endsWith(".xlsm") && !lower.endsWith(".xls")) {
            throw new IllegalArgumentException("仅支持 .xlsx / .xlsm / .xls");
        }
    }

    private String resolveContentType(String fileName, String contentType) {
        if (StringUtils.hasText(contentType)) {
            return contentType;
        }
        String lower = fileName.toLowerCase(Locale.ROOT);
        if (lower.endsWith(".xlsm")) {
            return "application/vnd.ms-excel.sheet.macroEnabled.12";
        }
        if (lower.endsWith(".xlsx")) {
            return "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet";
        }
        return "application/vnd.ms-excel";
    }

    private ExcelAppDocument buildEntity(String docKey, String fileName, String contentType, byte[] data,
                                         String remark, String createdBy) {
        validateFileName(fileName);
        ExcelAppDocument doc = new ExcelAppDocument();
        doc.setDocKey(docKey);
        doc.setFileName(fileName.trim());
        doc.setContentType(resolveContentType(fileName, contentType));
        doc.setFileData(data);
        doc.setFileSize((long) data.length);
        doc.setRemark(remark);
        doc.setCreatedBy(createdBy);
        return doc;
    }

    private ExcelAppDocument buildEntityAny(String docKey, String fileName, String contentType, byte[] data,
                                            String remark, String createdBy) {
        if (!StringUtils.hasText(fileName)) {
            throw new IllegalArgumentException("文件名不能为空");
        }
        ExcelAppDocument doc = new ExcelAppDocument();
        doc.setDocKey(docKey);
        doc.setFileName(fileName.trim());
        doc.setContentType(resolveContentTypeAny(fileName, contentType));
        doc.setFileData(data);
        doc.setFileSize((long) data.length);
        doc.setRemark(remark);
        doc.setCreatedBy(createdBy);
        return doc;
    }

    private String resolveContentTypeAny(String fileName, String contentType) {
        if (StringUtils.hasText(contentType)) {
            return contentType;
        }
        String lower = fileName.toLowerCase(Locale.ROOT);
        if (lower.endsWith(".xlsm") || lower.endsWith(".xlsx") || lower.endsWith(".xls")) {
            return resolveContentType(fileName, null);
        }
        return "application/octet-stream";
    }

    /** 刷新列表 /documents/sheets：仅元数据字段，不含 file_data */
    private Map<String, Object> toListMetaMap(ExcelAppDocument doc) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("id", doc.getId());
        m.put("docKey", doc.getDocKey());
        m.put("versionNo", doc.getVersionNo());
        m.put("remark", doc.getRemark());
        m.put("createdBy", doc.getCreatedBy());
        m.put("deleted", doc.getDeleted());
        m.put("createdAt", doc.getCreatedAt());
        m.put("updatedAt", doc.getUpdatedAt());
        return m;
    }

    /** 单条 /documents/{docKey}：元数据 + 文件名/大小，仍不含 file_data */
    private Map<String, Object> toMetaDocMap(ExcelAppDocument doc) {
        Map<String, Object> m = toListMetaMap(doc);
        m.put("fileName", doc.getFileName());
        m.put("fileSize", doc.getFileSize());
        m.put("contentType", doc.getContentType());
        return m;
    }

    private Map<String, Object> toMetaMap(ExcelAppDocument doc) {
        return toMetaDocMap(doc);
    }

    private Map<String, Object> toVersionMetaMap(ExcelAppDocumentVersion hist, ExcelAppDocument active, Integer versionNo) {
        Map<String, Object> m = new LinkedHashMap<>();
        if (hist != null) {
            m.put("versionNo", hist.getVersionNo());
            m.put("fileName", hist.getFileName());
            m.put("fileSize", hist.getFileSize());
            m.put("createdAt", hist.getCreatedAt());
            m.put("operator", null);
            m.put("note", null);
        } else if (active != null && versionNo != null) {
            m.put("versionNo", versionNo);
            m.put("fileName", active.getFileName());
            m.put("fileSize", active.getFileSize());
            m.put("createdAt", active.getUpdatedAt() != null ? active.getUpdatedAt() : active.getCreatedAt());
            m.put("operator", active.getCreatedBy());
            m.put("note", null);
        }
        return m;
    }
}
