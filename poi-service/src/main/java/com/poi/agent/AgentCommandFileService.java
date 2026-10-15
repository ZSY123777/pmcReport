package com.poi.agent;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.poi.entity.AgentCommand;
import com.poi.entity.AgentCommandFile;
import com.poi.mapper.AgentCommandFileMapper;
import com.poi.mapper.AgentCommandMapper;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;

/**
 * Agent 导出文件入库：从 staging 读取文件 → zip 解压 → 逐文件存 varbinary，
 * 供「执行记录」在线下载。惰性持久化（下发后无轮询也会在首次下载时兜底入库）。
 */
@Slf4j
@Service
public class AgentCommandFileService {

    @Autowired
    private AgentCommandFileMapper fileMapper;

    @Autowired
    private AgentCommandMapper commandMapper;

    /** 单个内层文件上限（避免异常 zip 撑爆内存）：200MB。 */
    private static final int MAX_ENTRY_BYTES = 200 * 1024 * 1024;

    /** 幂等入库：SUCCESS 且 staging 文件存在时，写库；已写入同文件名同大小则跳过。 */
    public void persistIfNeeded(String commandId) {
        if (!StringUtils.hasText(commandId)) {
            return;
        }
        AgentCommand command = commandMapper.selectOne(new LambdaQueryWrapper<AgentCommand>()
                .eq(AgentCommand::getCommandId, commandId.trim()));
        if (command == null || !"SUCCESS".equalsIgnoreCase(command.getStatus())) {
            return;
        }
        String path = firstPath(command.getStagedPath(), command.getFilePath());
        if (!StringUtils.hasText(path)) {
            return;
        }
        Path file = Paths.get(path.trim());
        if (!Files.isRegularFile(file)) {
            return;
        }
        String baseName = file.getFileName() == null ? path.trim() : file.getFileName().toString();
        try {
            byte[] bytes = Files.readAllBytes(file);
            if (bytes.length == 0) {
                return;
            }
            if (baseName.toLowerCase(Locale.ROOT).endsWith(".zip")) {
                // zip 先解压再入库
                for (Entry entry : readZipEntries(bytes, baseName)) {
                    insertIfAbsent(commandId.trim(), entry.name, entry.contentType, entry.data);
                }
            } else {
                insertIfAbsent(commandId.trim(), baseName, contentTypeOf(baseName), bytes);
            }
        } catch (IOException e) {
            log.warn("Agent 导出文件入库失败 commandId={} path={}: {}", commandId, path, e.getMessage());
        }
    }

    private void insertIfAbsent(String commandId, String fileName, String contentType, byte[] data) {
        if (!StringUtils.hasText(fileName) || data == null || data.length == 0) {
            return;
        }
        long size = data.length;
        Long count = fileMapper.selectCount(new LambdaQueryWrapper<AgentCommandFile>()
                .eq(AgentCommandFile::getCommandId, commandId)
                .eq(AgentCommandFile::getFileName, fileName)
                .eq(AgentCommandFile::getFileSize, size));
        if (count != null && count > 0) {
            return;
        }
        AgentCommandFile entity = new AgentCommandFile();
        entity.setCommandId(commandId);
        entity.setFileName(fileName);
        entity.setFileExt(extOf(fileName));
        entity.setContentType(StringUtils.hasText(contentType) ? contentType : contentStringType(data));
        entity.setFileSize(size);
        entity.setFileData(data);
        entity.setCreatedAt(LocalDateTime.now());
        fileMapper.insert(entity);
    }

    public boolean hasAny(String commandId) {
        if (!StringUtils.hasText(commandId)) {
            return false;
        }
        Long count = fileMapper.selectCount(new LambdaQueryWrapper<AgentCommandFile>()
                .eq(AgentCommandFile::getCommandId, commandId.trim()));
        return count != null && count > 0;
    }

    /** 元数据列表（不含 file_data，避免拉大字段）。 */
    public List<AgentCommandFile> list(String commandId) {
        return fileMapper.selectList(new LambdaQueryWrapper<AgentCommandFile>()
                .select(AgentCommandFile::getId, AgentCommandFile::getCommandId,
                        AgentCommandFile::getFileName, AgentCommandFile::getFileExt,
                        AgentCommandFile::getContentType, AgentCommandFile::getFileSize,
                        AgentCommandFile::getCreatedAt)
                .eq(AgentCommandFile::getCommandId, commandId.trim())
                .orderByAsc(AgentCommandFile::getId));
    }

    /** 下载：按 id 取，含 file_data；下载前惰性入库兜底由 controller 触发。 */
    public AgentCommandFile get(String commandId, Long fileId) {
        if (fileId == null) {
            return latest(commandId);
        }
        AgentCommandFile f = fileMapper.selectById(fileId);
        return (f != null && commandId.trim().equals(f.getCommandId())) ? f : null;
    }

    private AgentCommandFile latest(String commandId) {
        List<AgentCommandFile> rows = fileMapper.selectList(new LambdaQueryWrapper<AgentCommandFile>()
                .eq(AgentCommandFile::getCommandId, commandId.trim())
                .orderByDesc(AgentCommandFile::getId)
                .last("OFFSET 0 ROWS FETCH NEXT 1 ROWS ONLY"));
        return (rows == null || rows.isEmpty()) ? null : rows.get(0);
    }

    private static List<Entry> readZipEntries(byte[] zipBytes, String zipBaseName) throws IOException {
        List<Entry> out = new ArrayList<>();
        try (ZipInputStream zin = new ZipInputStream(new ByteArrayInputStream(zipBytes))) {
            ZipEntry entry;
            while ((entry = zin.getNextEntry()) != null) {
                if (entry.isDirectory()) {
                    continue;
                }
                byte[] data = readAll(zin, MAX_ENTRY_BYTES);
                String name = entry.getName();
                if (name == null || name.trim().isEmpty()) {
                    name = zipBaseName.replaceFirst("(?i)\\.zip$", "") + "_" + (out.size() + 1) + ".bin";
                }
                out.add(new Entry(name, contentTypeOf(name), data));
            }
        }
        if (out.isEmpty()) {
            throw new IOException("zip 内无文件");
        }
        return out;
    }

    private static byte[] readAll(java.io.InputStream in, int cap) throws IOException {
        ByteArrayOutputStream bos = new ByteArrayOutputStream();
        byte[] buf = new byte[8192];
        int n;
        int total = 0;
        while ((n = in.read(buf)) >= 0) {
            total += n;
            if (total > cap) {
                throw new IOException("zip 内层文件超过上限 " + cap + " 字节");
            }
            bos.write(buf, 0, n);
        }
        return bos.toByteArray();
    }

    private static String contentTypeOf(String fileName) {
        String ext = extOf(fileName);
        if (ext == null) {
            return "application/octet-stream";
        }
        switch (ext) {
            case "xlsx":
                return "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet";
            case "xls":
                return "application/vnd.ms-excel";
            case "csv":
                return "text/csv; charset=UTF-8";
            case "pdf":
                return "application/pdf";
            case "zip":
                return "application/zip";
            case "png":
                return "image/png";
            case "jpg":
            case "jpeg":
                return "image/jpeg";
            default:
                return "application/octet-stream";
        }
    }

    /** 嗅探非 zip 内容类型（xlsx zip 容器也会被消费到这一步，靠扩展名已命中）。 */
    private static String contentStringType(byte[] data) {
        if (data.length > 4 && data[0] == 'P' && data[1] == 'K' && data[2] == 3 && data[3] == 4) {
            return "application/zip";
        }
        return "application/octet-stream";
    }

    private static String extOf(String fileName) {
        if (fileName == null) {
            return null;
        }
        int i = fileName.lastIndexOf('.');
        if (i < 0 || i == fileName.length() - 1) {
            return null;
        }
        return fileName.substring(i + 1).toLowerCase(Locale.ROOT);
    }

    private static String firstPath(String staged, String file) {
        if (StringUtils.hasText(staged)) {
            return staged.trim();
        }
        if (StringUtils.hasText(file)) {
            return file.trim();
        }
        return null;
    }

    private static class Entry {
        final String name;
        final String contentType;
        final byte[] data;

        Entry(String name, String contentType, byte[] data) {
            this.name = name;
            this.contentType = contentType;
            this.data = data;
        }
    }
}