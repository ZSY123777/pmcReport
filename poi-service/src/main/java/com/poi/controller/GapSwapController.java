package com.poi.controller;

import com.poi.service.impl.GapSwapServiceImpl;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

/**
 * GAP 行对调接口
 */
@Slf4j
@RestController
@RequestMapping("/gapSwap")
public class GapSwapController {

    @Autowired
    private GapSwapServiceImpl gapSwapService;

    /**
     * 上传Excel并返回处理后的下载流
     */
    @PostMapping("/process-download")
    public ResponseEntity<byte[]> processAndDownload(@RequestParam("file") MultipartFile file) {
        try {
            return gapSwapService.processAndBuildDownload(file);
        } catch (Exception e) {
            log.error("GAP对调处理失败", e);
            return ResponseEntity.internalServerError().build();
        }
    }
}

