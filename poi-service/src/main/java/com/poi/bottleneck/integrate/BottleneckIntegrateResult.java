package com.poi.bottleneck.integrate;

import lombok.Data;

import java.util.ArrayList;
import java.util.List;

/** 瓶颈集成落盘结果（公式版/数值版共用） */
@Data
public class BottleneckIntegrateResult {
    private byte[] workbookBytes;
    private String summary;
    private String skipLog;
    private List<String> outputSheetNames = new ArrayList<>();
    private int modelsDone;
    private int materialsIntegrated;
}
