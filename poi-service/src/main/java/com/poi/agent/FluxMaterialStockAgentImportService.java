package com.poi.agent;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.poi.entity.AgentCommand;
import com.poi.entity.AgentCommandEvent;
import com.poi.mapper.AgentCommandEventMapper;
import com.poi.mapper.AgentCommandMapper;
import com.poi.service.FluxMaterialStockService;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;

/**
 * 联动：Agent「WMS材料库存导出（新）」SUCCESS 后，
 * 将暂存 zip/xlsx 导入材料库存库（解析 + 归档原文件）。
 */
@Slf4j
@Service
public class FluxMaterialStockAgentImportService {

    public static final String BIZ_FLUX = "wms_flux_material_stock";
    public static final String EVENT_OK = "flux_stock_imported";
    public static final String EVENT_FAIL = "flux_stock_import_failed";

    @Autowired
    private AgentCommandMapper commandMapper;

    @Autowired
    private AgentCommandEventMapper eventMapper;

    @Autowired
    private FluxMaterialStockService stockService;

    /**
     * 幂等导入：同一 commandId 已成功导入过则跳过。
     * @return skipped / imported / failed / no_file / ignored
     */
    public synchronized String importIfNeeded(AgentCommand command) {
        if (command == null || !"SUCCESS".equalsIgnoreCase(command.getStatus())) {
            return "ignored";
        }
        String biz = command.getBusinessType() == null ? "" : command.getBusinessType().trim();
        if (!BIZ_FLUX.equalsIgnoreCase(biz)) {
            return "ignored";
        }
        String commandId = command.getCommandId();
        if (!StringUtils.hasText(commandId)) {
            return "ignored";
        }
        if (alreadyImported(commandId)) {
            return "skipped";
        }
        String path = firstPath(command.getStagedPath(), command.getFilePath());
        if (!StringUtils.hasText(path)) {
            return "no_file";
        }
        Path file = Paths.get(path.trim());
        String filename = file.getFileName() == null ? path.trim() : file.getFileName().toString();
        if (!Files.isRegularFile(file)) {
            log.warn("材料库存联动：暂存文件不存在 commandId={} path={}", commandId, path);
            insertEvent(commandId, EVENT_FAIL,
                    "{\"message\":\"找不到暂存文件\",\"file\":\"" + esc(filename)
                            + "\",\"path\":\"" + esc(path.trim()) + "\"}");
            return "no_file";
        }
        try {
            // dataDate=null → 解析开始日作为导入分区；原文件归档后可供全量导出
            Map<String, Object> result = stockService.importStock(null, file.toAbsolutePath().toString());
            Object imported = result.get("imported");
            Object dataDate = result.get("dataDate");
            insertEvent(commandId, EVENT_OK,
                    "{\"message\":\"已导入材料库存\",\"file\":\"" + esc(filename)
                            + "\",\"path\":\"" + esc(path.trim())
                            + "\",\"dataDate\":\"" + esc(String.valueOf(dataDate))
                            + "\",\"imported\":" + (imported == null ? 0 : imported) + "}");
            log.info("材料库存联动导入成功 commandId={} file={} dataDate={} rows={}",
                    commandId, filename, dataDate, imported);
            return "imported";
        } catch (Exception e) {
            log.error("材料库存联动导入失败 commandId={} path={}", commandId, path, e);
            insertEvent(commandId, EVENT_FAIL,
                    "{\"message\":\"" + esc(e.getMessage())
                            + "\",\"file\":\"" + esc(filename)
                            + "\",\"path\":\"" + esc(path.trim()) + "\"}");
            return "failed";
        }
    }

    /** 定时/兜底：扫描最近 SUCCESS 的 FLUX 导出并导入。 */
    public void importPendingSuccessCommands() {
        List<AgentCommand> rows = commandMapper.selectList(
                new LambdaQueryWrapper<AgentCommand>()
                        .eq(AgentCommand::getStatus, "SUCCESS")
                        .eq(AgentCommand::getBusinessType, BIZ_FLUX)
                        .ge(AgentCommand::getUpdatedAt, LocalDateTime.now().minusDays(1))
                        .and(w -> w.isNotNull(AgentCommand::getStagedPath).or().isNotNull(AgentCommand::getFilePath))
                        .orderByDesc(AgentCommand::getUpdatedAt)
                        .last("OFFSET 0 ROWS FETCH NEXT 10 ROWS ONLY"));
        if (rows == null || rows.isEmpty()) {
            return;
        }
        for (AgentCommand row : rows) {
            try {
                importIfNeeded(row);
            } catch (Exception e) {
                log.warn("材料库存联动扫描失败 commandId={}: {}", row.getCommandId(), e.getMessage());
            }
        }
    }

    public boolean alreadyImported(String commandId) {
        if (!StringUtils.hasText(commandId)) {
            return false;
        }
        Long n = eventMapper.selectCount(new LambdaQueryWrapper<AgentCommandEvent>()
                .eq(AgentCommandEvent::getCommandId, commandId.trim())
                .eq(AgentCommandEvent::getEventType, EVENT_OK));
        return n != null && n > 0;
    }

    private void insertEvent(String commandId, String type, String payload) {
        AgentCommandEvent event = new AgentCommandEvent();
        event.setCommandId(commandId);
        event.setEventTime(LocalDateTime.now());
        event.setEventType(type);
        event.setPayloadJson(payload == null ? "{}" : payload);
        eventMapper.insert(event);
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

    private static String esc(String raw) {
        if (raw == null) {
            return "";
        }
        return raw.replace("\\", "\\\\").replace("\"", "\\\"");
    }
}
