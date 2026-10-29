package com.poi.controller;

import com.poi.agent.AgentCommandDispatchRequest;
import com.poi.agent.AgentCommandFileService;
import com.poi.agent.AgentCommandService;
import com.poi.agent.AgentCommandUpdateRequest;
import com.poi.agent.AgentCommandView;
import com.poi.common.Result;
import com.poi.entity.AgentCommandFile;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.core.env.Environment;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.nio.charset.StandardCharsets;
import java.util.List;

@Slf4j
@RestController
@RequestMapping("/agent/commands")
public class AgentCommandController {

    @Autowired
    private AgentCommandService agentCommandService;

    @Autowired
    private AgentCommandFileService agentCommandFileService;

    @Autowired
    private Environment environment;

    /** 业务指令下发（飞书妙搭 → poi-service → desktop-agent） */
    @PostMapping
    public Result<AgentCommandView> dispatch(@RequestBody AgentCommandDispatchRequest request) {
        try {
            return Result.success(agentCommandService.dispatch(request));
        } catch (IllegalArgumentException e) {
            return Result.error(e.getMessage());
        } catch (IllegalStateException e) {
            return Result.error(e.getMessage());
        } catch (Exception e) {
            log.error("下发 Agent 指令失败", e);
            return Result.error("下发指令失败: " + e.getMessage());
        }
    }

    /**
     * 调试下发（GET）。生产禁用；开发环境仍需登录或 X-Agent-Api-Key。
     */
    @GetMapping("/dispatch")
    public Result<AgentCommandView> dispatchByGet(@RequestParam String businessType,
                                                  @RequestParam(required = false) String commandId,
                                                  @RequestParam(required = false) String source,
                                                  @RequestParam(required = false) String externalRef,
                                                  @RequestParam(required = false) String instruction) {
        String[] profiles = environment.getActiveProfiles();
        for (String p : profiles) {
            if ("prod".equalsIgnoreCase(p)) {
                return Result.error(403, "生产环境已禁用 GET /agent/commands/dispatch，请改用 POST");
            }
        }
        try {
            AgentCommandDispatchRequest request = new AgentCommandDispatchRequest();
            request.setBusinessType(businessType);
            request.setCommandId(commandId);
            request.setSource(source);
            request.setExternalRef(externalRef);
            request.setInstruction(instruction);
            return Result.success(agentCommandService.dispatch(request));
        } catch (IllegalArgumentException e) {
            return Result.error(e.getMessage());
        } catch (IllegalStateException e) {
            return Result.error(e.getMessage());
        } catch (Exception e) {
            log.error("GET 下发 Agent 指令失败", e);
            return Result.error("下发指令失败: " + e.getMessage());
        }
    }

    /** 指令执行反馈（轮询进度、终态、最近事件） */
    @GetMapping("/{commandId}")
    public Result<AgentCommandView> detail(@PathVariable String commandId) {
        try {
            return Result.success(agentCommandService.getByCommandId(commandId));
        } catch (IllegalArgumentException e) {
            return Result.error(e.getMessage());
        } catch (Exception e) {
            log.error("查询 Agent 指令失败, commandId={}", commandId, e);
            return Result.error("查询指令失败: " + e.getMessage());
        }
    }

    @GetMapping
    public Result<List<AgentCommandView>> list(@RequestParam(required = false) String businessType,
                                               @RequestParam(required = false) String status,
                                               @RequestParam(required = false) String externalRef,
                                               @RequestParam(required = false) Integer limit) {
        try {
            return Result.success(agentCommandService.list(businessType, status, externalRef, limit));
        } catch (Exception e) {
            log.error("查询 Agent 指令列表失败", e);
            return Result.error("查询指令列表失败: " + e.getMessage());
        }
    }

    @PutMapping("/{commandId}")
    public Result<AgentCommandView> update(@PathVariable String commandId,
                                           @RequestBody AgentCommandUpdateRequest request) {
        try {
            return Result.success(agentCommandService.update(commandId, request));
        } catch (IllegalArgumentException e) {
            return Result.error(e.getMessage());
        } catch (Exception e) {
            log.error("更新 Agent 指令失败, commandId={}", commandId, e);
            return Result.error("更新指令失败: " + e.getMessage());
        }
    }

    @PostMapping("/{commandId}/push-feishu")
    public Result<AgentCommandView> pushFeishu(@PathVariable String commandId) {
        try {
            return Result.success(agentCommandService.pushFeishu(commandId));
        } catch (IllegalArgumentException e) {
            return Result.error(e.getMessage());
        } catch (Exception e) {
            log.error("推送飞书失败, commandId={}", commandId, e);
            return Result.error("推送飞书失败: " + e.getMessage());
        }
    }

    /**
     * 统一停止执行（GET，固定地址，无需拼接 commandId）：
     * GET /agent/commands/cancel
     * 可选 ?businessType=out_th_export 只停某一业务；可选 ?commandId=xxx 停指定任务。
     */
    @GetMapping("/cancel")
    public Result<?> cancelByGet(@RequestParam(required = false) String commandId,
                                 @RequestParam(required = false) String businessType) {
        try {
            List<AgentCommandView> stopped = agentCommandService.cancelRunning(commandId, businessType);
            if (stopped.size() == 1) {
                return Result.success(stopped.get(0));
            }
            return Result.success(stopped);
        } catch (IllegalArgumentException e) {
            return Result.error(e.getMessage());
        } catch (IllegalStateException e) {
            return Result.error(e.getMessage());
        } catch (Exception e) {
            log.error("取消 Agent 指令失败, commandId={}, businessType={}", commandId, businessType, e);
            return Result.error("取消指令失败: " + e.getMessage());
        }
    }

    @PostMapping("/{commandId}/cancel")
    public Result<AgentCommandView> cancel(@PathVariable String commandId) {
        try {
            return Result.success(agentCommandService.cancel(commandId));
        } catch (IllegalArgumentException e) {
            return Result.error(e.getMessage());
        } catch (IllegalStateException e) {
            return Result.error(e.getMessage());
        } catch (Exception e) {
            log.error("取消 Agent 指令失败, commandId={}", commandId, e);
            return Result.error("取消指令失败: " + e.getMessage());
        }
    }

    @DeleteMapping("/{commandId}")
    public Result<Void> delete(@PathVariable String commandId) {
        try {
            agentCommandService.delete(commandId);
            return Result.success();
        } catch (IllegalArgumentException e) {
            return Result.error(e.getMessage());
        } catch (Exception e) {
            log.error("删除 Agent 指令失败, commandId={}", commandId, e);
            return Result.error("删除指令失败: " + e.getMessage());
        }
    }

    /** 执行记录 → 导出文件的元数据列表（不含二进制）。 */
    @GetMapping("/{commandId}/files")
    public Result<List<AgentCommandFile>> files(@PathVariable String commandId) {
        try {
            agentCommandFileService.persistIfNeeded(commandId);
            return Result.success(agentCommandFileService.list(commandId));
        } catch (Exception e) {
            log.error("查询导出文件列表失败, commandId={}", commandId, e);
            return Result.error("查询导出文件失败: " + e.getMessage());
        }
    }

    /** 下载该指令最新的导出文件（解压后的内层文件）。 */
    @GetMapping("/{commandId}/file")
    public ResponseEntity<byte[]> downloadLatest(@PathVariable String commandId) {
        agentCommandFileService.persistIfNeeded(commandId);
        AgentCommandFile file = agentCommandFileService.get(commandId, null);
        return toFileResponse(file);
    }

    /** 按文件 id 下载（id 取自 /files 列表）。 */
    @GetMapping("/{commandId}/file/{fileId}")
    public ResponseEntity<byte[]> download(@PathVariable String commandId, @PathVariable Long fileId) {
        agentCommandFileService.persistIfNeeded(commandId);
        AgentCommandFile file = agentCommandFileService.get(commandId, fileId);
        return toFileResponse(file);
    }

    private ResponseEntity<byte[]> toFileResponse(AgentCommandFile file) {
        if (file == null || file.getFileData() == null) {
            return ResponseEntity.notFound().build();
        }
        String name = file.getFileName() == null ? "export-" + (file.getId() == null ? "" : file.getId()) : file.getFileName();
        name = name.replaceAll("[\\\\/]", "_");
        MediaType mediaType = MediaType.APPLICATION_OCTET_STREAM;
        try {
            mediaType = MediaType.parseMediaType(
                    file.getContentType() == null || file.getContentType().trim().isEmpty()
                            ? "application/octet-stream" : file.getContentType());
        } catch (Exception ignored) {
            // 非法 content-type 时回落默认
        }
        return ResponseEntity.ok()
                .contentType(mediaType)
                .contentLength(file.getFileData().length)
                .header(HttpHeaders.CONTENT_DISPOSITION,
                        ContentDisposition.attachment().filename(name, StandardCharsets.UTF_8).build().toString())
                .body(file.getFileData());
    }
}
