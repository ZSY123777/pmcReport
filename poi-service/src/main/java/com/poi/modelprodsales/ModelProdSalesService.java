package com.poi.modelprodsales;

import org.springframework.web.multipart.MultipartFile;

import java.util.List;
import java.util.Map;

/**
 * 机种产销数据表 — 汇总 Sheet 生成服务（公式版 / 数据版）
 */
public interface ModelProdSalesService {

    String FILE_CATEGORY_PUBLIC = "model_prod_sales_public";
    /** 步骤 2：主数据模板 */
    String FILE_CATEGORY_MASTER = "model_prod_sales_master";
    /** 步骤 4：个人上传的产销数据（按月版本存 sheet_name=yyyy-MM） */
    String FILE_CATEGORY_PERSONAL = "model_prod_sales_personal";
    /**
     * 个人上传覆盖前快照（不出现在主列表）。
     * sheet_name = {@code yyyy-MM|c:{currentFileId}}，便于按当前行查历史。
     */
    String FILE_CATEGORY_PERSONAL_HIST = "model_prod_sales_personal_hist";
    /** 按月叠加后的集成文件（sheet_name=yyyy-MM） */
    String FILE_CATEGORY_PERSONAL_BUNDLE = "model_prod_sales_personal_bundle";
    String FILE_CATEGORY_FORMULA = "model_prod_sales_formula";
    String FILE_CATEGORY_DATA = "model_prod_sales_data";
    /** 第 4 步：手改后的产销表上传（sheet_name=yyyy-MM） */
    String FILE_CATEGORY_EDITED = "model_prod_sales_edited";
    /**
     * 第 5 步确认：每人每月仅一份（uploader + sheet_name=yyyy-MM）。
     * 第 6 步产销汇总只从本分类勾选。
     */
    String FILE_CATEGORY_CONFIRMED = "model_prod_sales_confirmed";
    /** 第 6 步：产销汇总结果（sheet_name=yyyy-MM） */
    String FILE_CATEGORY_ROLLUP = "model_prod_sales_rollup";

    Map<String, Object> integrateFormulaAndSave(MultipartFile file, String years) throws Exception;

    Map<String, Object> integrateDataAndSave(MultipartFile file, String years) throws Exception;

    Map<String, Object> generateTemplateAndSave(boolean formulaMode, String years, boolean includeSampleBlock)
            throws Exception;

    /** 清空公式/数据版导出历史（仅管理用户） */
    Map<String, Object> clearIntegrateHistory(String username);

    /**
     * 公式版 / 数据版导出历史（不含二进制）。
     * 普通用户仅本人；管理用户看全部。
     */
    List<Map<String, Object>> listIntegrateHistory(String username);

    /**
     * 六步「表头」弹窗：从库表读取列号 / 表头名 / 分行|合并，动态列按 period 展开。
     * @param stepKey public|master|export|output|confirm|rollup
     * @param period  yyyy-MM，可空（默认当月）
     */
    Map<String, Object> headerMeta(String stepKey, String period);

    /** 保存表头配置编辑（表头名、列顺序）。order 为产销表固定列 id，从左到右。 */
    Map<String, Object> saveHeaderColEdits(java.util.List<java.util.Map<String, Object>> edits,
                                            java.util.List<Long> order);

    /** 产销厂别配置（只读，进页即可） */
    Map<String, Object> getPlantConfig();

    /** 宏用的产销配置：厂别、表头现名、上部 Total、套内类别。与页面保存的是同一份。 */
    Map<String, Object> getMacroConfig();

    /**
     * 保存产销厂别和排序映射。仅页面管理用户 / 超级管理员。
     * @param plantCodes 厂别代码，如 1000、2000
     * @param sortRows 排序映射；null 表示这次不改映射
     */
    /**
     * @param formerCodes 与 plantCodes 对齐的旧页签；null 表示按厂别代码保留已记下的旧名称
     */
    Map<String, Object> savePlantConfig(java.util.List<String> plantCodes,
                                        java.util.List<java.util.List<String>> formerCodes,
                                        java.util.List<java.util.Map<String, String>> sortRows,
                                        java.util.List<String> topGroupLabels,
                                        java.util.List<String> topDeptNames,
                                        java.util.List<String> topDeptLabels,
                                        String username);

    /**
     * 每个部门一套类别。不传 topDeptLabelSets 的保存仍走 savePlantConfig，各部门共用一份。
     * 不能和上面那个方法同名：List 和 List 的 List 擦除后是同一个方法。
     */
    Map<String, Object> savePlantConfigEach(java.util.List<String> plantCodes,
                                             java.util.List<java.util.List<String>> formerCodes,
                                             java.util.List<java.util.Map<String, String>> sortRows,
                                             java.util.List<String> topGroupLabels,
                                             java.util.List<String> topDeptNames,
                                             java.util.List<java.util.List<String>> topDeptLabelSets,
                                             String username);

    /** 保存年度窗口。仅管理用户。 */
    Map<String, Object> saveYearWindow(String effectiveFrom, String plantYears, String projectYears, String username);

    Map<String, Object> uploadPublicWorkbook(MultipartFile file, String sheetName, String username) throws Exception;

    /** 上传主数据模板（追加记录） */
    Map<String, Object> uploadMasterWorkbook(MultipartFile file, String username) throws Exception;

    /** 页面表格：表头 + 最新一份项目信息行。 */
    Map<String, Object> loadMasterGrid(String username);

    /** 页面表格保存，落成一份主数据，生成逻辑与上传 Excel 相同。 */
    Map<String, Object> saveMasterGrid(List<Map<String, String>> rows, String username) throws Exception;

    /**
     * 上传个人产销数据：取第一个 Sheet（不校验名），强校验表头与数据行，按月版本落库。
     * @param period 月版本 yyyy-MM
     * @param overwriteFileId 非空时覆盖该条当前记录（旧内容写入历史分类），不新增主列表行
     */
    Map<String, Object> uploadPersonalWorkbook(MultipartFile file, String username, String period,
                                               boolean acceptHeaderMismatch, Integer overwriteFileId)
            throws Exception;

    /** 某条个人当前记录的覆盖前历史（新→旧） */
    List<Map<String, Object>> listPersonalOverwriteHistory(Integer fileId, String username);

    /** 公共区按 Sheet 列表（覆盖关系，一行一个 Sheet） */
    List<Map<String, Object>> listPublicSheets();

    /** 当前用户主数据模板文件记录（新→旧） */
    List<Map<String, Object>> listMasterFiles(String username);

    /**
     * 个人产销数据（可按 period 过滤；period 空=可见范围内全部）。
     * 普通用户仅本人；管理用户看全部。
     */
    List<Map<String, Object>> listPersonalFiles(String username, String period);

    /**
     * 某月版本下个人上传列表。
     * 普通用户仅本人；管理用户看全员（收集进度）。
     */
    List<Map<String, Object>> listPersonalFilesByPeriod(String period, String username);

    /**
     * 按月集成结果列表。
     * 普通用户仅本人；管理用户看全部。
     */
    List<Map<String, Object>> listPersonalBundles(String username);

    /**
     * 四步轻量修订指纹（不含 file_data）：用于前端轮询比对，有变化再刷新对应步骤。
     * keys: public / master / collect / export
     */
    Map<String, Object> pageRevision(String period, String username);

    /** 公共坑位空表头模板（xlsx 字节） */
    ExcelFileWithAccess buildPublicSlotTemplate(String sheetName);

    /** 主数据模板空表 */
    ExcelFileWithAccess buildMasterTemplate();

    /**
     * 基于主数据模板 + 公共 PCS 生成「产销数据」模板；或仅表头空模板。
     *
     * @param period       月版本 yyyy-MM（决定滚动窗口锚点）
     * @param headerOnly   true=仅表头（不依赖主数据）
     * @param aggregateAll true=合并全部主数据文件为汇总版（忽略 fileId）
     */
    ExcelFileWithAccess buildMasterDateTemplate(String username, String years, Integer fileId,
                                                String period, boolean headerOnly, boolean aggregateAll);

    /** 同 {@link #buildMasterDateTemplate}；{@code suiteVersionId} 有值时按项目信息区该版生成。 */
    ExcelFileWithAccess buildMasterDateTemplate(String username, String years, Integer fileId,
                                                Long suiteVersionId, String period,
                                                boolean headerOnly, boolean aggregateAll);

    /**
     * 填写副本的产销数据模板。后端只算表头、列宽和文字；样式由文件里的宏整片填写。
     * {@code years} 保留与旧下载相同的参数，不参与列计算。
     */
    ExcelFileWithAccess buildFillMacroDateTemplate(String username, String years, Integer fileId,
                                                   String period, boolean headerOnly, boolean aggregateAll);

    /**
     * 填写副本模板；{@code suiteVersionId} 有值时按项目信息区该版（定版「当前」）生成，
     * 不再读主数据上传文件。
     */
    ExcelFileWithAccess buildFillMacroDateTemplate(String username, String years, Integer fileId,
                                                   Long suiteVersionId, String period,
                                                   boolean headerOnly, boolean aggregateAll);

    /** 叠加该月所选个人产销数据 →「N月集成」；表头不符时需 acceptStandardHeader=true 才继续 */
    Map<String, Object> integratePersonalPeriod(String period, String username, boolean acceptStandardHeader,
                                                List<Integer> selectedFileIds)
            throws Exception;

    /**
     * 将个人产销数据（含覆盖前历史版本）滚动生成下一月工作簿并直接下载，不入库。
     * 近窗平移；新进近窗的月列拆 4 周，数量÷4；良率/周期/投产厂别比例原样。
     */
    ExcelFileWithAccess buildPersonalNextMonthWorkbook(Integer fileId, String username) throws Exception;

    /**
     * 将生成产销表（公式/数据）或手改 Excel 滚动生成下一月并直接下载，不入库。
     * 只改列组合：周列留在原处，早于目标月的周默认折叠。不拆月成周，不重写公式。
     */
    ExcelFileWithAccess buildFinalNextMonthWorkbook(Integer fileId, String username) throws Exception;

    /**
     * 异步滚动生成下一月：校验通过后立即入队，真正入库完成后回调。
     * 刷新页面不中断；列表 Guard 可见「生成中」。公式/数据→直接生成区，手改→手改区。
     *
     * @param onSuccess 入库成功（含 file_id）；在后台线程调用
     * @param onError   失败信息；在后台线程调用（校验失败则本方法直接抛）
     */
    void enqueueRollFinalNextMonth(Integer fileId, String username,
                                   java.util.function.Consumer<Map<String, Object>> onSuccess,
                                   java.util.function.Consumer<String> onError);

    /** @deprecated 请用 {@link #listMasterFiles(String)} */
    Map<String, Object> getLatestMasterWorkbookMeta(String username);

    /** @deprecated 请用 {@link #listPersonalFiles(String, String)} */
    Map<String, Object> getLatestPersonalWorkbookMeta(String username);

    Map<String, Object> exportFinalReportAndSave(String mode, Integer bundleFileId, String username) throws Exception;

    /**
     * 当月已确认 + 手改源（第五步确认表 / 第四步手改 / 第六步勾选）。
     * 普通用户仅本人；管理用户看全部（汇总时需看所有已确认）。
     */
    List<Map<String, Object>> listRollupSources(String period, String username);

    /**
     * 同 {@link #listRollupSources(String, String)}。
     * {@code skipConfirm=true} 时列出第三步产销表存储（公式/数据/手改），不要求第四步定版。
     */
    List<Map<String, Object>> listRollupSources(String period, String username, boolean skipConfirm);

    /** 当前用户在该月可确认的候选（直接生成 + 手改） */
    List<Map<String, Object>> listConfirmCandidates(String period, String username);

    /** 当前用户该月已确认记录（0～1 条） */
    Map<String, Object> getMyConfirmed(String period, String username);

    /**
     * 确认产销表：源须为本月 formula/data/edited；同人同月覆盖为唯一一份。
     * @param sourceFileId 要确认的源文件 id
     */
    Map<String, Object> confirmProdSales(Integer sourceFileId, String username) throws Exception;

    /** 取消确认（回退）：删除本人该月确认记录 */
    Map<String, Object> unconfirmProdSales(String period, String username);

    /**
     * 上传手改产销表（按月入库，校验同月标准表头）。
     * 若「瓶颈投产-物料 &gt; 投产计划-DP」且未 {@code acceptBnDpWarning}，返回
     * {@code need_bn_dp_confirm=true} 与 warnings，不入库；确认后带 true 再传。
     */
    Map<String, Object> uploadRollupEditedWorkbook(MultipartFile file, String username, String period,
                                                   boolean acceptBnDpWarning)
            throws Exception;

    /**
     * 与四参数相同。{@code preferredName} 有内容时用作入库文件名（本机宏上传中文名）。
     */
    Map<String, Object> uploadRollupEditedWorkbook(MultipartFile file, String username, String period,
                                                   boolean acceptBnDpWarning, String preferredName)
            throws Exception;

    /**
     * 第四步 Luckysheet 保存：在原文件上只改动过的格子，再按手改产销表入库。
     * 未改动的公式保持原样。瓶颈超限时与上传手改相同，需确认后才入库。
     */
    Map<String, Object> saveHandEditFromPreview(Integer fileId, String period, String username,
                                                 boolean acceptBnDpWarning,
                                                 List<Map<String, Object>> changes)
            throws Exception;

    /**
     * 勾选「已确认」产销表生成第 6 步产销汇总；mode=formula|data。
     * 仅管理用户可执行。
     */
    Map<String, Object> rollupProdSalesAndSave(String period, List<Integer> selectedFileIds, String username,
                                               String mode)
            throws Exception;

    /**
     * 同 {@link #rollupProdSalesAndSave(String, List, String, String)}。
     * {@code skipConfirm=true} 时允许第三步 formula/data/edited，仍须管理用户。
     */
    Map<String, Object> rollupProdSalesAndSave(String period, List<Integer> selectedFileIds, String username,
                                               String mode, boolean skipConfirm)
            throws Exception;

    /** 管理用户把一份 Excel 直接存成当月终表，不改表内公式。 */
    Map<String, Object> uploadFinalRollup(org.springframework.web.multipart.MultipartFile file,
                                           String username, String period) throws Exception;

    /**
     * 按「RD/智禾 PC」拆终表。不删行，只隐藏别人的套。
     * 每人一份写入手改产销表，文件名以「拆分_」开头。
     */
    Map<String, Object> splitRollupToEdited(Integer fileId, String username) throws Exception;

    /** 终表上的人，供页面拆分时选择。与宏①问人用同一列。 */
    List<String> listRollupSplitPeople(Integer fileId, String username) throws Exception;

    /**
     * 按宏①拆给一个人：只留项目和分厂，清空上部合计和返修，下载 xlsm。
     * 不写入手改区，不改原终表。
     */
    ExcelFileWithAccess downloadRollupSplit(Integer fileId, String pc, String username) throws Exception;

    /**
     * 按宏①给终表上的每个人各拆一份，打成一个压缩包下载。
     * 不写入手改区，不改原终表。
     */
    ExcelFileWithAccess downloadRollupSplitAll(Integer fileId, String username) throws Exception;

    /**
     * 与上面相同。saveEachPerson 为 true 时，每拆完一个人就写入手改区，上传人是这个「RD/智禾 PC」。
     * 同一份终表、同一个人再拆，覆盖这一份。不改原终表。
     */
    ExcelFileWithAccess downloadRollupSplitAll(Integer fileId, String username, boolean saveEachPerson)
            throws Exception;

    /**
     * 单独功能：按当前配置重写分厂上部 Total，并重建「集团汇总」。
     * 另存为新终表，不改原文件，不跑拆分。
     */
    Map<String, Object> rebuildRollupTopTotalAndGroup(Integer fileId, String username) throws Exception;

    /**
     * 产销汇总结果历史（普通用户与管理用户均可看全部）。
     */
    List<Map<String, Object>> listRollupHistory(String period);

    /**
     * 当前用户在机种产销页的角色：普通 / 管理。
     * 判定来自门户 pageKey（modelProdSales / modelProdSalesManager）；超级管理员恒为管理且无限制。
     * keys: isPageManager, roleLabel, isGlobalManager
     */
    Map<String, Object> getPageManagerMe(String username);

    /**
     * 删除已上传文件。
     * 公共/主数据：登录用户可删；个人相关与终表：本人或管理用户可删。
     */
    Map<String, Object> deleteUploadedFile(Integer fileId, String username);

    ExcelFileWithAccess getDownloadableFile(Integer fileId, String username);

    /**
     * kind=project：项目对分厂，看项目信息有没有被改掉。
     * kind=group：集团汇总对分厂合计，差额作为校验值。
     */
    Map<String, Object> checkSheets(Integer fileId, String kind, String username);

    /**
     * 同一套校验另存一本新的结果表，只有「校验」这一页。不改原文件。
     */
    ExcelFileWithAccess checkSheetsWorkbook(Integer fileId, String kind, String username);

    final class ExcelFileWithAccess {
        private final byte[] fileData;
        private final String fileName;
        private final String contentType;
        /** 非阻断提醒（如 PCS 未匹配）；无则 null */
        private final String warningMessage;

        public ExcelFileWithAccess(byte[] fileData, String fileName, String contentType) {
            this(fileData, fileName, contentType, null);
        }

        public ExcelFileWithAccess(byte[] fileData, String fileName, String contentType,
                                   String warningMessage) {
            this.fileData = fileData;
            this.fileName = fileName;
            this.contentType = contentType;
            this.warningMessage = warningMessage;
        }

        public byte[] getFileData() {
            return fileData;
        }

        public String getFileName() {
            return fileName;
        }

        public String getContentType() {
            return contentType;
        }

        public String getWarningMessage() {
            return warningMessage;
        }
    }
}
