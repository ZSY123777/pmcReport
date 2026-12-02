package com.pva.service;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.nio.file.StandardCopyOption;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * 到料计划 ONLYOFFICE 保存结果（供前端轮询 {@code /last-save}）。
 *
 * <p>不能只放内存：DS 回调可能打到另一台/另一个端口的 PVA，而浏览器仍轮询用户
 * 当前连着的实例。与存档共用目录落盘，多实例共享数据盘时轮询可命中。</p>
 */
@Slf4j
@Service
public class ArrivalPlanLastSaveStore {

  private static final String SUBDIR = "last-save";

  @Value("${pva.arrival-plan-archive.directory:./data/arrival-plan-archive}")
  private String directory;

  private final ObjectMapper mapper = new ObjectMapper();

  private Path baseDir() {
    return Paths.get(directory).resolve(SUBDIR);
  }

  private Path fileFor(String archiveId) {
    String id = archiveId == null ? "" : archiveId.trim();
    if (id.isEmpty() || id.contains("..") || id.contains("/") || id.contains("\\")) {
      throw new IllegalArgumentException("存档 id 不合法");
    }
    return baseDir().resolve(id + ".json");
  }

  public synchronized void put(String archiveId, Map<String, Object> payload) throws IOException {
    if (payload == null) {
      return;
    }
    Files.createDirectories(baseDir());
    Path target = fileFor(archiveId);
    Path tmp = target.resolveSibling(target.getFileName() + ".tmp");
    mapper.writerWithDefaultPrettyPrinter().writeValue(tmp.toFile(), payload);
    Files.move(tmp, target, StandardCopyOption.REPLACE_EXISTING);
  }

  public synchronized Map<String, Object> get(String archiveId) {
    try {
      Path path = fileFor(archiveId);
      if (!Files.isRegularFile(path)) {
        return null;
      }
      return mapper.readValue(path.toFile(), new TypeReference<LinkedHashMap<String, Object>>() {});
    } catch (Exception e) {
      log.warn("读取 last-save 失败 id={}: {}", archiveId, e.getMessage());
      return null;
    }
  }
}