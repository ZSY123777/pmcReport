package com.poi.schedule;

import com.poi.mtrpart.MtrProjectMirrorService;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

/**
 * 每天凌晨把料号查询库四个视图全量复制到主库。
 */
@Slf4j
@Component
public class MtrViewMirrorJob {

    private final MtrProjectMirrorService mirrorService;

    public MtrViewMirrorJob(MtrProjectMirrorService mirrorService) {
        this.mirrorService = mirrorService;
    }

    public void run() {
        log.info("开始全量复制料号查询库视图");
        mirrorService.copyAll();
    }
}
