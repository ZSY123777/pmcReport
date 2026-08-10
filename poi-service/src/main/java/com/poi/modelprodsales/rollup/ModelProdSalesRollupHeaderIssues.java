package com.poi.modelprodsales.rollup;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * 单个来源的表头/结构问题：缺标准表头、多余非标准表头、缺 Sheet、无表头行等。
 */
public final class ModelProdSalesRollupHeaderIssues {
    private final String fileLabel;
    /** 可为 null：表示整簿级问题（如缺必要 Sheet） */
    private final String sheetName;
    private final List<String> missingHeaders;
    private final List<String> unexpectedHeaders;
    private final String note;

    public ModelProdSalesRollupHeaderIssues(String fileLabel, String sheetName,
                                            List<String> missingHeaders,
                                            List<String> unexpectedHeaders,
                                            String note) {
        this.fileLabel = fileLabel == null ? "未命名文件" : fileLabel;
        this.sheetName = sheetName;
        this.missingHeaders = freeze(missingHeaders);
        this.unexpectedHeaders = freeze(unexpectedHeaders);
        this.note = note == null ? "" : note.trim();
    }

    /** 兼容旧构造：仅缺表头 */
    public ModelProdSalesRollupHeaderIssues(String fileLabel, String sheetName, List<String> missingHeaders) {
        this(fileLabel, sheetName, missingHeaders, null, null);
    }

    public static ModelProdSalesRollupHeaderIssues workbookNote(String fileLabel, String note) {
        return new ModelProdSalesRollupHeaderIssues(fileLabel, null, null, null, note);
    }

    public static ModelProdSalesRollupHeaderIssues sheetNote(String fileLabel, String sheetName, String note) {
        return new ModelProdSalesRollupHeaderIssues(fileLabel, sheetName, null, null, note);
    }

    private static List<String> freeze(List<String> list) {
        if (list == null || list.isEmpty()) {
            return Collections.emptyList();
        }
        return Collections.unmodifiableList(new ArrayList<String>(list));
    }

    public String getFileLabel() {
        return fileLabel;
    }

    public String getSheetName() {
        return sheetName;
    }

    public List<String> getMissingHeaders() {
        return missingHeaders;
    }

    public List<String> getUnexpectedHeaders() {
        return unexpectedHeaders;
    }

    public String getNote() {
        return note;
    }

    public boolean hasProblem() {
        return !note.isEmpty() || !missingHeaders.isEmpty() || !unexpectedHeaders.isEmpty();
    }

    /** 给人看的一条完整说明（业务向） */
    public String describe() {
        StringBuilder sb = new StringBuilder();
        sb.append("文件「").append(fileLabel).append("」");
        if (sheetName != null && !sheetName.isEmpty()) {
            sb.append("（").append(sheetName).append("）");
        }
        List<String> parts = new ArrayList<String>();
        if (!note.isEmpty()) {
            parts.add(note);
        }
        if (!missingHeaders.isEmpty()) {
            parts.add("缺了这些表头列：" + String.join("、", missingHeaders));
        }
        if (!unexpectedHeaders.isEmpty()) {
            parts.add("多了不该有的列：" + String.join("、", unexpectedHeaders));
        }
        if (parts.isEmpty()) {
            parts.add("表头不对，与当月标准不一致");
        }
        sb.append("：").append(String.join("；", parts));
        return sb.toString();
    }

    @Override
    public String toString() {
        return describe();
    }
}
