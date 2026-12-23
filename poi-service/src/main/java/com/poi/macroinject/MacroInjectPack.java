package com.poi.macroinject;

/**
 * 已上架的一个宏包。bin / 功能区只给注入用，列表接口不返回这两项内容。
 */
public final class MacroInjectPack {

    private final String id;
    private final String title;
    private final String summary;
    private final String runHint;
    private final String replaceWarning;
    private final String binResource;
    private final String sourceResource;
    private final String customUiResource;
    private final String customUiTabId;

    public MacroInjectPack(String id, String title, String summary, String runHint,
                           String replaceWarning, String binResource,
                           String customUiResource, String customUiTabId) {
        this(id, title, summary, runHint, replaceWarning, binResource, "",
                customUiResource, customUiTabId);
    }

    public MacroInjectPack(String id, String title, String summary, String runHint,
                           String replaceWarning, String binResource, String sourceResource,
                           String customUiResource, String customUiTabId) {
        this.id = id;
        this.title = title;
        this.summary = summary;
        this.runHint = runHint;
        this.replaceWarning = replaceWarning;
        this.binResource = binResource;
        this.sourceResource = sourceResource;
        this.customUiResource = customUiResource;
        this.customUiTabId = customUiTabId;
    }

    public String getId() {
        return id;
    }

    public String getTitle() {
        return title;
    }

    public String getSummary() {
        return summary;
    }

    public String getRunHint() {
        return runHint;
    }

    public String getReplaceWarning() {
        return replaceWarning;
    }

    public String getBinResource() {
        return binResource;
    }

    public String getSourceResource() {
        return sourceResource;
    }

    public String getCustomUiResource() {
        return customUiResource;
    }

    public String getCustomUiTabId() {
        return customUiTabId;
    }

    public boolean hasCustomUi() {
        return customUiResource != null && !customUiResource.trim().isEmpty();
    }

    public boolean hasSource() {
        return sourceResource != null && !sourceResource.trim().isEmpty();
    }
}
