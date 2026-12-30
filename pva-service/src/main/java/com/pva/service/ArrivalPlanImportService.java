package com.pva.service;

import lombok.extern.slf4j.Slf4j;
import org.apache.poi.ss.usermodel.Cell;
import org.apache.poi.ss.usermodel.CellType;
import org.apache.poi.ss.usermodel.DataFormatter;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.ss.usermodel.Workbook;
import org.apache.poi.ss.util.CellRangeAddress;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.springframework.stereotype.Service;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * 线下回流：把采购下载回去改好的 xlsx 合并回总表。
 *
 * <p>为什么能按行号对齐：导出给采购的 xlsx 用的是「隐藏别人的行」而不是「删行」
 * （{@link ArrivalPlanEditorPrepService}），所以行号与总表完全一致。
 * 采购唯一能造成的结构变化就是自己插行/删行，用 {@code offset} 累积修正即可。</p>
 *
 * <p>越权防护：只认「采购列 = 本人」的行，别人行一律不读；采购列本身禁止修改；
 * 自己那组以外的位置不会被写入。</p>
 */
@Slf4j
@Service
public class ArrivalPlanImportService {

    /**
     * 单个 Sheet 允许插入的最大行数（熔断阈值）。
     *
     * <p>一个人一次导入不可能新增这么多行。超过就说明判定逻辑出问题了
     * （最典型的情况：误把整本总表当成「自己的文件」导入），
     * 此时必须停手，而不是继续 shiftRows —— 那会假死几分钟。</p>
     */
    private static final int MAX_INSERT_PER_SHEET = 200;

    /** 导入结果 */
    public static final class ImportResult {
        public byte[] bytes;
        /** 实际改动的格数 */
        public int changedCells;
        /** 新增的行数 */
        public int insertedRows;
        /** sheet 名 -> 该 sheet 的改动格数 */
        public Map<String, Integer> changedBySheet = new LinkedHashMap<String, Integer>();
        /** 被忽略的行 / 原因 */
        public List<String> skipped = new ArrayList<String>();
        /**
         * 被拒绝的「新增行」，结构化给前端弹窗用：{@code {sheet, partNo, rowNo, message}}。
         *
         * <p>采购不允许新增到料行，但直接吞掉会让人以为系统坏了。前端据此弹出
         * 「禁止新增 SHEET xxx 中主料 yyy 的到料行…」的明确提示。</p>
         */
        public List<Map<String, Object>> blockedInserts =
                new ArrayList<Map<String, Object>>();
        /**
         * 被拒绝的机种格改动：{@code {sheet, partNo, rowNo, oldValue, newValue, message}}。
         * 规则是只能改「到料计划」后面的编号，不能改成别的名字。
         */
        public List<Map<String, Object>> blockedModelEdits =
                new ArrayList<Map<String, Object>>();
        /**
         * 本次真正写入总表的格子：{@code {sheet, rowNo, cell, header, partNo, owner, oldValue, newValue}}。
         * 给汇总页「提交记录」展开用。
         */
        public List<Map<String, Object>> cellChanges =
                new ArrayList<Map<String, Object>>();
    }

    /**
     * 把「采购改好的 xlsx」合并回总表。
     *
     * <p><b>默认不允许新增行</b>：业务规则是「只有管理员在存档里新增到料行，
     * 采购只改已有行」。需要放行插行的调用方（管理员路径）用
     * {@link #merge(byte[], byte[], String, boolean)} 显式传 true。</p>
     *
     * @param master 总表原始字节
     * @param edited 采购下载回去改好的字节
     * @param viewer 采购登录名（会取中文名）
     */
    public ImportResult merge(byte[] master, byte[] edited, String viewer) throws IOException {
        return merge(master, edited, viewer, false);
    }

    /**
     * 把「改好的 xlsx」合并回总表。
     *
     * @param allowInsertRows true=允许把上传文件里多出来的行插入总表（管理员）；
     *                        false=只改已有行，多出来的行一律忽略（采购）
     */
    public ImportResult merge(byte[] master, byte[] edited, String viewer,
                              boolean allowInsertRows) throws IOException {
        return merge(master, edited, viewer, allowInsertRows, null);
    }

    /**
     * @param onlySheetName 非空时只合并该 Sheet（个人页仅「RD瓶颈（汇总)」）
     */
    public ImportResult merge(byte[] master, byte[] edited, String viewer,
                              boolean allowInsertRows, String onlySheetName) throws IOException {
        String me = ArrivalPlanArchiveFilter.plainName(viewer);
        if (me == null || me.isEmpty()) {
            throw new IllegalArgumentException("拿不到登录名，无法判断哪些行是你的");
        }
        ImportResult r = new ImportResult();
        DataFormatter fmt = new DataFormatter();
        long t0 = System.currentTimeMillis();
        try (Workbook mwb = new XSSFWorkbook(new ByteArrayInputStream(master));
             Workbook ewb = new XSSFWorkbook(new ByteArrayInputStream(edited))) {
            long openMs = System.currentTimeMillis() - t0;
            java.util.Set<String> editedSheets = new java.util.LinkedHashSet<String>();
            for (int ei = 0; ei < ewb.getNumberOfSheets(); ei++) {
                editedSheets.add(ewb.getSheetName(ei));
            }
            for (int si = 0; si < mwb.getNumberOfSheets(); si++) {
                Sheet ms = mwb.getSheetAt(si);
                if (ms == null) {
                    continue;
                }
                String name = ms.getSheetName();
                if (onlySheetName != null && !onlySheetName.equals(name)) {
                    continue;
                }
                if (!editedSheets.contains(name)) {
                    continue;
                }
                Sheet es = ewb.getSheet(name);
                if (es == null) {
                    r.skipped.add(name + "：上传文件里没有这个 Sheet，已跳过");
                    continue;
                }
                int n = mergeSheet(ms, es, me, fmt, r, allowInsertRows);
                if (n > 0) {
                    r.changedBySheet.put(name, n);
                }
            }
            if (r.changedCells == 0 && r.insertedRows == 0
                    && (r.blockedInserts == null || r.blockedInserts.isEmpty())
                    && (r.blockedModelEdits == null || r.blockedModelEdits.isEmpty())) {
                r.bytes = master;
                log.info("合并无改动 viewer={} 跳过写出 打开={}ms 总={}ms onlySheet={}",
                        me, openMs, System.currentTimeMillis() - t0, onlySheetName);
            } else {
                ByteArrayOutputStream out = new ByteArrayOutputStream(master.length / 2 + 8192);
                long w0 = System.currentTimeMillis();
                mwb.write(out);
                r.bytes = out.toByteArray();
                log.info("合并写回 xlsx viewer={} 打开={}ms 写出={}ms 总={}ms onlySheet={}",
                        me, openMs, System.currentTimeMillis() - w0,
                        System.currentTimeMillis() - t0, onlySheetName);
            }
        }
        log.info("线下导入完成 viewer={} 允许插行={} 改动格={} 新增行={} 跳过={}",
                me, allowInsertRows, r.changedCells, r.insertedRows, r.skipped.size());
        return r;
    }

    /**
     * 合并单个 Sheet，返回改动格数。
     *
     * <p>核心思路：采购只能改「自己那几行」，因此在自己那组内部的相对顺序不变。
     * 用 {@code offset} 累积「上传文件比总表多插入了几行」，逐行推算出对应的总表行号：</p>
     * <ul>
     *   <li>签名相同 → 同一行，逐格 diff 改值；</li>
     *   <li>签名不同、且下一行能与总表当前行对上 → 这一行是**新增**，插进去、offset+1；</li>
     *   <li>都不对 → 视为改值（行内多个格子被改）。</li>
     * </ul>
     *
     * @param allowInsertRows false 时（采购）多出来的行一律**忽略**，只在 skipped 里记一笔，
     *                        绝不插入总表 —— 新增到料行只能由管理员做。
     */
    private int mergeSheet(Sheet ms, Sheet es, String me, DataFormatter fmt, ImportResult r,
                           boolean allowInsertRows) {
        int eHdr = ArrivalPlanArchiveFilter.findHeaderRow(es, fmt);
        int eOwnerCol = ArrivalPlanArchiveFilter.findOwnerCol(es, eHdr, fmt);
        int mHdr = ArrivalPlanArchiveFilter.findHeaderRow(ms, fmt);
        int mOwnerCol = ArrivalPlanArchiveFilter.findOwnerCol(ms, mHdr, fmt);
        if (eOwnerCol < 0 || mOwnerCol < 0) {
            r.skipped.add(ms.getSheetName() + "：找不到采购列，已跳过");
            return 0;
        }
        Map<Integer, String> eMerged = mergedOwnerValues(es, eOwnerCol, fmt);
        Map<Integer, String> mMerged = mergedOwnerValues(ms, mOwnerCol, fmt);
        // 料号列按表头找（各 sheet 版式不同：CW 在 E 列、DSP 在 D 列），
        // 用于给前端弹出「禁止新增 SHEET xxx 中主料 yyy 的到料行…」。
        SheetCtx eCtx = new SheetCtx(es.getSheetName(), eHdr,
                findPartCol(es, eHdr, fmt), eMerged);
        SheetCtx mCtx = new SheetCtx(ms.getSheetName(), mHdr,
                findPartCol(ms, mHdr, fmt), mMerged);
        eCtx.fillParts(es, fmt);
        mCtx.fillParts(ms, fmt);
        // 「机种」列表头定位（用于限制只能改「到料计划」后面的编号）；-1=该表没有机种列
        int mModelCol = findModelCol(ms, mHdr, fmt);

        // 收集编辑器里「属于本人」的行。
        //
        // 不能只用「采购列 = 本人」当条件：采购在编辑器里插入的新行，
        // 采购列往往是空的（复制上一行时才有值），这类行会被直接丢掉。
        // 判据：个人视图里别人的行是隐藏的（zeroHeight），
        // 所以「非隐藏 + 采购列为空」只可能是本人新加的行。
        List<Integer> eRows = new ArrayList<Integer>();
        for (int i = eHdr + 1; i <= es.getLastRowNum(); i++) {
            Row row = es.getRow(i);
            if (row == null || isBlankRow(row, fmt)) {
                continue;
            }
            String owner = eMerged.containsKey(i) ? eMerged.get(i) : cellText(row, eOwnerCol, fmt);
            if (owner.isEmpty()) {
                // 采购列空：隐藏的是原表里别人的空采购行，跳过；可见的才是本人新增行
                if (!row.getZeroHeight()) {
                    eRows.add(i);
                }
            } else if (sameOwner(owner, me)) {
                eRows.add(i);
            }
        }
        if (eRows.isEmpty()) {
            return 0;
        }

        // ── 对齐：用「内容签名」把上传文件的行映射到总表的行 ──────────────
        //
        // 采购插行后，上传文件的行号与总表不再一一对应，不能直接用 er。
        // 做法：总表里「本人的行」按顺序排成序列，上传文件里本人的行也排成序列，
        // 做序列对齐（LCS）：
        //   - 能对上 → 同一行，逐格 diff 改值
        //   - 对不上 → 本人新增的行，插到「上一个匹配行的下面」
        List<Integer> mOwned = new ArrayList<Integer>();
        List<String> mSigs = new ArrayList<String>();
        for (int i = mHdr + 1; i <= ms.getLastRowNum(); i++) {
            Row row = ms.getRow(i);
            if (row == null || isBlankRow(row, fmt)) {
                continue;
            }
            String owner = mergedAt(mMerged, ms, i, mOwnerCol, fmt);
            if (sameOwner(owner, me)) {
                mOwned.add(i);
                mSigs.add(rowSignature(row, mOwnerCol, fmt));
            }
        }
        List<String> eSigs = new ArrayList<String>();
        for (int er : eRows) {
            eSigs.add(rowSignature(es.getRow(er), eOwnerCol, fmt));
        }

        // ══ 采购路径：只允许改「机种列含 到料计划」的行 ═══════════════════════
        //
        // 判据（用户原话）：
        //   1. 只能改到料计划那一行 —— 用固定机种列的「%到料计划」标记识别，
        //      不靠行号猜（行号会因别人插行/隐藏而错位）；
        //   2. 管理员在总表新增的到料行，缓存失效后会同步下来，采购能看到也能改；
        //   3. 行数有变动（采购自己加了行）→ 直接报错，整次保存取消。
        //
        // 匹配方式：上传文件里「属于本人的到料行」按顺序 ↔ 总表里「属于本人的
        // 到料行」按顺序一一配对。两边都只算到料行，所以非到料行（总需求/缺口行）
        // 永远不会被写，也就不可能被改坏。
        // ══ 采购路径（个人页）═══════════════════════════════════════════════
        //
        // 需求：只能改已有的到料行；只要新增行（行数变动）就报错、整次保存取消。
        //
        // 判据用「**整表最后行号**」而不是「本人行数」：
        //   个人视图是隐藏别人的行、不删行，所以行号与总表一一对应；
        //   采购在自己组里插 1 行，整表最后行号就会 +1。
        //
        // 为什么不能用「本人行数」或「行可见性」：
        //   ONLYOFFICE 保存回来的文件**不保留 zeroHeight**（隐藏属性被重置），
        //   于是「采购列为空的别人行」会被当成可见的新增行 —— 实测只加 1 行
        //   却算出 24 处新增，全是误判。
        if (!allowInsertRows) {
            boolean requireModelMark = mModelCol >= 0;

            // 1) 行数变动检测：最后行号变大 = 有人插了行
            int eLast = lastContentRow(es, eOwnerCol, fmt);
            int mLast = lastContentRow(ms, mOwnerCol, fmt);
            if (eLast > mLast) {
                String myPart = "";
                for (int rowIdx = mLast; rowIdx > mHdr; rowIdx--) {
                    if (sameOwner(mergedAt(mMerged, ms, rowIdx, mOwnerCol, fmt), me)) {
                        String p = mCtx.partOfCached(rowIdx);
                        if (!p.isEmpty()) {
                            myPart = p;
                            break;
                        }
                    }
                }
                // 组内插行：新行常在中间，尾行只是别人被推下去 —— 按行号对齐认插入点
                for (int rowIdx = mHdr + 1; rowIdx <= mLast; rowIdx++) {
                    Row mRow = ms.getRow(rowIdx);
                    Row eRow = es.getRow(rowIdx);
                    if (mRow == null || eRow == null || isBlankRow(mRow, fmt)) {
                        continue;
                    }
                    if (!sameOwner(mergedAt(mMerged, ms, rowIdx, mOwnerCol, fmt), me)) {
                        continue;
                    }
                    if (requireModelMark
                            && isArrivalModelRow(mRow, mModelCol, fmt)
                            && !isArrivalModelRow(eRow, mModelCol, fmt)) {
                        boolean insertLike = !onlyModelCellDiffers(eRow, mRow, eOwnerCol,
                                eOwnerCol, mModelCol, fmt)
                                || isInsertShiftBelow(es, rowIdx, mRow, eOwnerCol,
                                mOwnerCol, mModelCol, fmt);
                        if (insertLike) {
                            addBlockedInsertRow(eCtx, eRow, rowIdx + 1, fmt, r, mModelCol);
                        }
                    }
                }
                for (int er = mLast + 1; er <= eLast; er++) {
                    Row row = es.getRow(er);
                    if (row == null || isBlankRow(row, fmt)) {
                        continue;
                    }
                    String partNo = myPart;
                    if (partNo.isEmpty() && eCtx.partCol >= 0) {
                        partNo = cellText(row, eCtx.partCol, fmt);
                    }
                    if (partNo.isEmpty()) {
                        partNo = eCtx.partOfCached(er);
                    }
                    String msg = ArrivalPlanRowCountChangedException
                            .formatBlockedInsertMessage(eCtx.name, partNo);
                    Map<String, Object> hit = new LinkedHashMap<String, Object>();
                    hit.put("sheet", eCtx.name);
                    hit.put("partNo", partNo);
                    hit.put("rowNo", er + 1);
                    hit.put("message", msg);
                    r.blockedInserts.add(hit);
                    r.skipped.add(msg);
                }
                if (r.blockedInserts.isEmpty()) {
                    Map<String, Object> hit = new LinkedHashMap<String, Object>();
                    hit.put("sheet", eCtx.name);
                    hit.put("partNo", myPart);
                    hit.put("rowNo", mLast + 2);
                    hit.put("message", ArrivalPlanRowCountChangedException
                            .formatBlockedInsertMessage(eCtx.name, myPart));
                    r.blockedInserts.add(hit);
                }
                log.warn("采购新增到料行被拒绝 sheet={} 总表末行={} 上传末行={}",
                        ms.getSheetName(), mLast, eLast);
                throw new ArrivalPlanRowCountChangedException(r.blockedInserts);
            }

            // 2) 行数没变 → 按原始行号，只写「本行机种格含到料计划」的那一行。
            //    个人视图是隐藏别人的行、不删行，行号与总表一一对应。
            //    非到料行不写、不报错（公式重算导致的数值变化也忽略）。
            //    唯一需要立刻告诉前端的失败是上面的「新增行」。
            int changed = 0;
            int last = Math.min(mLast, eLast);
            for (int rowIdx = mHdr + 1; rowIdx <= last; rowIdx++) {
                Row mRow = ms.getRow(rowIdx);
                Row eRow = es.getRow(rowIdx);
                if (mRow == null || eRow == null || isBlankRow(mRow, fmt)) {
                    continue;
                }
                if (!sameOwner(mergedAt(mMerged, ms, rowIdx, mOwnerCol, fmt), me)) {
                    continue;
                }
                // 只看本行机种格，不向上继承、不把合并区摊到相邻行。
                if (requireModelMark && !isArrivalModelRow(mRow, mModelCol, fmt)) {
                    continue;
                }
                if (!sameRow(eRow, mRow, eOwnerCol, mOwnerCol, fmt)) {
                    changed += diffRow(eRow, mRow, eOwnerCol, mOwnerCol, fmt, r,
                            mCtx, mModelCol, rowIdx + 1);
                }
            }
            log.info("合并明细(采购) {} 总表末行={} 改动格={}",
                    ms.getSheetName(), mLast, changed);
            return changed;
        }

        // ── 管理员路径：允许新增行，用签名对齐（能识别「复制整行再插入」）──
        int[] matched = alignBySig(eSigs, mSigs);
        log.info("对齐 sheet={} 上传本人行={} 总表本人行={} 新增={}",
                ms.getSheetName(), eRows.size(), mOwned.size(), countNew(matched));

        int changed = 0;
        int inserted = 0;
        // lastAt：上一个「已确认属于本人」的总表行号（物理行号，会随插行增长）。
        // 新增行就插在 lastAt+1，等价于在 Excel 里对着自己那组按「插入行」。
        int lastAt = mHdr;
        for (int k = 0; k < eRows.size(); k++) {
            int er = eRows.get(k);
            Row eRow = es.getRow(er);
            if (eRow == null) {
                continue;
            }
            int idx = matched[k];
            if (idx < 0) {
                if (inserted >= MAX_INSERT_PER_SHEET) {
                    r.skipped.add(ms.getSheetName() + "：新增行超过上限 "
                            + MAX_INSERT_PER_SHEET + "，已忽略");
                    continue;
                }
                // 插在上一个本人行的下面；后面的行（含别人）整体下移
                int at = lastAt + 1;
                insertedRow(ms, eRow, at, mOwnerCol, me, fmt, r);
                inserted++;
                r.insertedRows++;
                lastAt = at;
                // 插行后，后续所有锚点物理行号 +1
                for (int j = 0; j < mOwned.size(); j++) {
                    if (mOwned.get(j) >= at) {
                        mOwned.set(j, mOwned.get(j) + 1);
                    }
                }
                continue;
            }
            int mr = mOwned.get(idx);
            Row mRow = ms.getRow(mr);
            if (mRow == null) {
                r.skipped.add(ms.getSheetName() + "：" + "第" + (er + 1) + "行在总表里不存在，已跳过");
                continue;
            }
            if (!sameRow(eRow, mRow, eOwnerCol, mOwnerCol, fmt)) {
                changed += diffRow(eRow, mRow, eOwnerCol, mOwnerCol, fmt, r,
                        mCtx, mModelCol, mr + 1);
            }
            lastAt = mr;
        }
        log.info("合并明细(管理员) {} 本人行={} 插入={} 改动格={} 跳过={}",
                ms.getSheetName(), eRows.size(), inserted, changed, r.skipped.size());
        return changed;
    }

    /** 统计新增行数。 */
    private static int countNew(int[] matched) {
        int n = 0;
        for (int v : matched) {
            if (v < 0) {
                n++;
            }
        }
        return n;
    }

    /**
     * 单次导入的上下文：把「按 sheet 找列」的结果缓存起来，
     * 避免为每个被拦截的行都重新扫表头。
     */
    private static final class SheetCtx {
        final String name;
        final int headerRow;
        final int partCol;
        /** 合并单元格摊平后的采购值 */
        final Map<Integer, String> mergedOwner;
        /**
         * 行号(0-based) -> 该行「所属组的第一个料号」。
         *
         * <p>提前算好放这里，是为了让 {@code diffRow} 不必再持有 Sheet 引用。
         * 「组的第一个料号」= 从本行往上找最近的非空料号：到料计划行本身常常
         * 不填料号（只填状态），料号写在组首行。</p>
         */
        final Map<Integer, String> partByRow;

        SheetCtx(String name, int headerRow, int partCol, Map<Integer, String> mergedOwner) {
            this.name = name;
            this.headerRow = headerRow;
            this.partCol = partCol;
            this.mergedOwner = mergedOwner;
            this.partByRow = new LinkedHashMap<Integer, String>();
        }

        /** 取该行的采购名（合并区已摊平）。 */
        String ownerOf(Sheet sheet, int row, int ownerCol, DataFormatter fmt) {
            if (mergedOwner.containsKey(row)) {
                return mergedOwner.get(row);
            }
            return cellText(sheet.getRow(row), ownerCol, fmt);
        }

        /** 扫描整表填充 {@link #partByRow}：每行记「向上最近的非空料号」。 */
        void fillParts(Sheet sheet, DataFormatter fmt) {
            if (partCol < 0) {
                return;
            }
            String carry = "";
            for (int r = headerRow + 1; r <= sheet.getLastRowNum(); r++) {
                String v = cellText(sheet.getRow(r), partCol, fmt);
                if (!v.isEmpty()) {
                    carry = v;
                }
                partByRow.put(r, carry);
            }
        }

        /** 取该行所属组的料号（未扫描时返回空串）。 */
        String partOfCached(int row) {
            String v = partByRow.get(row);
            return v == null ? "" : v;
        }
    }

    /**
     * 整表最后一个「有内容」的行号（0-based，含表头之后的数据区）。
     *
     * <p><b>为什么用它判「有没有插行」</b>：个人视图只隐藏别人的行、不删行，
     * 所以文件行号与总表一一对应。采购在自己组里插 1 行 → 最后行号 +1。
     * 这个判据不受 zeroHeight（隐藏属性）影响 —— 而 ONLYOFFICE 保存后
     * 恰好会把隐藏属性重置，所以「按可见性数行」一定会误判。</p>
     *
     * @return 最后一个非空行的下标；整表无数据时返回 -1
     */
    private static int lastContentRow(Sheet sheet, int ownerCol, DataFormatter fmt) {
        if (sheet == null) {
            return -1;
        }
        for (int r = sheet.getLastRowNum(); r >= 0; r--) {
            Row row = sheet.getRow(r);
            if (row == null) {
                continue;
            }
            // 只看「有真实内容」的行：全空的插入行不算，避免末行被空行撑大
            if (!isBlankRow(row, fmt)) {
                return r;
            }
        }
        return -1;
    }

    /**
     * 该行的「机种」格是不是到料计划行（用固定列上的 %到料计划 标记识别）。
     *
     * <p>这是「只能改到料计划那一行」的唯一判据：不看行号、不看内容签名。
     * 判据集中在 {@link ArrivalPlanModelCellRule#isArrivalPlanModel(String)}，
     * 与线上共享表页保持一致。</p>
     */
    private static boolean isArrivalModelRow(Row row, int modelCol, DataFormatter fmt) {
        if (row == null || modelCol < 0) {
            return false;
        }
        return ArrivalPlanModelCellRule.isArrivalPlanModel(cellText(row, modelCol, fmt));
    }

    /** 本人且机种含「到料计划」的行数（与总表末行判据互补，用于末行不变时的插行）。 */
    private static int countOwnedArrivalRows(Sheet sheet, int hdr, int ownerCol,
                                             Map<Integer, String> merged, String me,
                                             int modelCol, DataFormatter fmt) {
        int n = 0;
        int last = lastContentRow(sheet, ownerCol, fmt);
        for (int i = hdr + 1; i <= last; i++) {
            Row row = sheet.getRow(i);
            if (row == null || isBlankRow(row, fmt)) {
                continue;
            }
            String owner = mergedAt(merged, sheet, i, ownerCol, fmt);
            boolean owned = sameOwner(owner, me);
            if (!owned && owner.isEmpty() && !row.getZeroHeight()) {
                owned = true;
            }
            if (!owned) {
                continue;
            }
            if (isArrivalModelRow(row, modelCol, fmt)) {
                n++;
            }
        }
        return n;
    }

    /**
     * 中间插行后：原到料行整体下移一格，当前行号上只剩「机种为空」，
     * 下一行内容与总表当前行一致 —— 不能当成「清空机种」。
     */
    private static boolean isInsertShiftBelow(Sheet editor, int rowIdx, Row masterRow,
                                              int eOwnerCol, int mOwnerCol, int modelCol,
                                              DataFormatter fmt) {
        Row below = editor.getRow(rowIdx + 1);
        if (below == null || !isArrivalModelRow(below, modelCol, fmt)) {
            return false;
        }
        return sameRow(below, masterRow, eOwnerCol, mOwnerCol, fmt);
    }

    /** 仅机种格不同、其余列一致 → 属于改机种，不是插行。 */
    private static boolean onlyModelCellDiffers(Row eRow, Row mRow,
                                                int eOwnerCol, int mOwnerCol,
                                                int modelCol, DataFormatter fmt) {
        if (eRow == null || mRow == null || modelCol < 0) {
            return false;
        }
        int last = Math.max(Math.max(eRow.getLastCellNum(), mRow.getLastCellNum()), 0);
        for (int c = 0; c < last; c++) {
            if (c == eOwnerCol || c == mOwnerCol || c == modelCol) {
                continue;
            }
            if (!cellSig(eRow, c, fmt).equals(cellSig(mRow, c, fmt))) {
                return false;
            }
        }
        return true;
    }

    private static void addBlockedInsertRow(SheetCtx ctx, Row eRow, int excelRow,
                                           DataFormatter fmt, ImportResult r) {
        addBlockedInsertRow(ctx, eRow, excelRow, fmt, r, -1);
    }

    /**
     * @param modelCol 「机种」列；-1 表示未知。料号优先从机种格的
     *                 「到料计划&lt;料号&gt;」后缀里取 —— 那才是这一组的主料号。
     */
    private static void addBlockedInsertRow(SheetCtx ctx, Row eRow, int excelRow,
                                           DataFormatter fmt, ImportResult r, int modelCol) {
        String partNo = "";
        // ① 机种格后缀（最准：「到料计划160-2297」）
        if (modelCol >= 0 && eRow != null) {
            partNo = ArrivalPlanModelCellRule.suffixOf(cellText(eRow, modelCol, fmt));
        }
        // ② 料号列
        if (partNo.isEmpty() && ctx.partCol >= 0 && eRow != null) {
            partNo = cellText(eRow, ctx.partCol, fmt);
        }
        // ③ 向上最近的非空料号
        if (partNo.isEmpty()) {
            partNo = ctx.partOfCached(excelRow - 1);
        }
        String msg = ArrivalPlanRowCountChangedException
                .formatBlockedInsertMessage(ctx.name, partNo);
        Map<String, Object> hit = new LinkedHashMap<String, Object>();
        hit.put("sheet", ctx.name);
        hit.put("partNo", partNo);
        hit.put("rowNo", excelRow);
        hit.put("message", msg);
        r.blockedInserts.add(hit);
        r.skipped.add(msg);
    }

    private static String partNoOfInsertHint(Sheet sheet, int hdr, int ownerCol,
                                             Map<Integer, String> merged, String me,
                                             int partCol, int modelCol, int masterArrivalCount,
                                             DataFormatter fmt) {
        int seen = 0;
        int last = lastContentRow(sheet, ownerCol, fmt);
        for (int i = hdr + 1; i <= last; i++) {
            Row row = sheet.getRow(i);
            if (row == null || isBlankRow(row, fmt)) {
                continue;
            }
            String owner = mergedAt(merged, sheet, i, ownerCol, fmt);
            boolean owned = sameOwner(owner, me)
                    || (owner.isEmpty() && !row.getZeroHeight());
            if (!owned) {
                continue;
            }
            boolean arrival = isArrivalModelRow(row, modelCol, fmt)
                    || (modelCol >= 0 && cellText(row, modelCol, fmt).isEmpty());
            if (!arrival) {
                continue;
            }
            seen++;
            if (seen > masterArrivalCount && partCol >= 0) {
                String p = cellText(row, partCol, fmt);
                if (!p.isEmpty()) {
                    return p;
                }
            }
        }
        return "";
    }

    /**
     * 「料号」列：优先精确匹配表头（料号 / 物料编码 / 料号编码 / PN / P/N），
     * 找不到再退回「描述 / 版本」左侧最近的一列。
     *
     * <p><b>不能写死列号</b>：真实存档里 {@code RD瓶颈汇总-CW} 的料号在 E 列，
     * 而 {@code RD瓶颈（DSP TIA Drv)} 在 D 列 —— 各 sheet 版式并不一致。</p>
     */
    static int findPartCol(Sheet sheet, int headerRow, DataFormatter fmt) {
        Row header = sheet.getRow(headerRow);
        if (header == null) {
            return -1;
        }
        String[] exact = {"料号", "物料编码", "物料编号", "料号编码", "pn", "p/n", "partno", "partno."};
        int last = Math.max(header.getLastCellNum(), 0);
        // 第一轮：精确匹配
        for (int c = 0; c < last; c++) {
            String raw = cellText(header, c, fmt);
            if (raw.isEmpty()) {
                continue;
            }
            String t = raw.replaceAll("\\s+", "").toLowerCase(Locale.ROOT);
            for (String e : exact) {
                if (t.equals(e)) {
                    return c;
                }
            }
        }
        // 第二轮：包含「料号」
        for (int c = 0; c < last; c++) {
            String t = cellText(header, c, fmt).replaceAll("\\s+", "");
            if (t.contains("料号") && !t.contains("外协") && !t.contains("替代")) {
                return c;
            }
        }
        return -1;
    }

    /** 构造 sheet 上下文（表头行 / 料号列 / 采购列合并值）。 */
    private static SheetCtx ctxOf(Sheet sheet, int headerRow, int ownerCol, DataFormatter fmt) {
        return new SheetCtx(sheet.getSheetName(), headerRow, findPartCol(sheet, headerRow, fmt),
                mergedOwnerValues(sheet, ownerCol, fmt));
    }

    /**
     * 「机种」列：表头精确匹配「机种」（不要「机种类型」）。
     *
     * <p>真实存档里 CW 表是 O 列、DSP 表是 N 列，同样不能写死。</p>
     */
    static int findModelCol(Sheet sheet, int headerRow, DataFormatter fmt) {
        Row header = sheet.getRow(headerRow);
        if (header == null) {
            return -1;
        }
        int last = Math.max(header.getLastCellNum(), 0);
        for (int c = 0; c < last; c++) {
            String t = cellText(header, c, fmt).replaceAll("\\s+", "");
            if ("机种".equals(t)) {
                return c;
            }
        }
        return -1;
    }

    /** 合并单元格摊平后取某行的采购名。 */
    private static String mergedAt(Map<Integer, String> merged, Sheet s, int row,
                                   int ownerCol, DataFormatter fmt) {
        if (merged.containsKey(row)) {
            return merged.get(row);
        }
        return cellText(s.getRow(row), ownerCol, fmt);
    }

    /** 行内容签名：拼接该行所有非采购列单元格的文本。 */
    private static String rowSignature(Row row, int ownerCol, DataFormatter fmt) {
        if (row == null) {
            return "";
        }
        StringBuilder sb = new StringBuilder();
        int last = Math.max(row.getLastCellNum(), 0);
        for (int c = 0; c < last; c++) {
            if (c == ownerCol) {
                continue;
            }
            sb.append(c).append('=').append(cellText(row, c, fmt)).append('\u0001');
        }
        return sb.toString();
    }

    /**
     * 序列对齐：找出 {@code e} 里每一行对应 {@code m} 的第几行。
     *
     * <p>为什么不用纯 LCS：采购「改了一个单元格的值」时，该行内容签名变了，
     * 纯 LCS 会认为「这一行消失、另一行新增」，把一个改值误判成插行 ——
     * 那样每次改值都会多插一行。</p>
     *
     * <p>所以用「两阶段」：</p>
     * <ol>
     *   <li>先用签名完全相同做锚点（LCS），把能确定的锁定；</li>
     *   <li>两个锚点之间剩下的行，按顺序一一配对（第 i 个上传行 ↔ 第 i 个总表行），
     *       配对上的算改值；多出来的（上传行更多）才算新增行。</li>
     * </ol>
     * <p>这样「改值」和「插行」就能正确区分：改值不会改变行数，
     * 只有上传文件在某个区间里多出行来，才算插入。</p>
     */
    private static int[] alignBySig(List<String> e, List<String> m) {
        int n = e.size();
        int k = m.size();
        int[] matched = new int[n];
        java.util.Arrays.fill(matched, -1);
        if (n == 0 || k == 0) {
            // 总表没有本人的行 → 上传的全是新增
            return matched;
        }

        // ── 阶段 1：签名完全相同的锚点（LCS）─────────────────────────
        int[][] dp = new int[n + 1][k + 1];
        for (int i = n - 1; i >= 0; i--) {
            for (int j = k - 1; j >= 0; j--) {
                if (e.get(i).equals(m.get(j))) {
                    dp[i][j] = dp[i + 1][j + 1] + 1;
                } else {
                    dp[i][j] = Math.max(dp[i + 1][j], dp[i][j + 1]);
                }
            }
        }
        boolean[] eAnchor = new boolean[n];
        boolean[] mAnchor = new boolean[k];
        int i = 0;
        int j = 0;
        while (i < n && j < k) {
            if (e.get(i).equals(m.get(j))) {
                matched[i] = j;
                eAnchor[i] = true;
                mAnchor[j] = true;
                i++;
                j++;
            } else if (dp[i + 1][j] >= dp[i][j + 1]) {
                i++;
            } else {
                j++;
            }
        }

        // ── 阶段 2：锚点之间的空隙，按顺序配对 ──────────────────────
        // prevE / prevM 都是「下标」（-1 表示还没遇到锚点）
        int prevE = -1;
        int prevM = -1;
        for (int end = 0; end <= n; end++) {
            boolean isAnchor = end < n && eAnchor[end];
            if (!isAnchor && end < n) {
                continue;
            }
            int endM = k;
            if (isAnchor) {
                endM = matched[end];
            }
            int eGap = end - prevE - 1;
            int mGap = endM - prevM - 1;
            // 上传行多于总表行 → 多出来的算「新增行」，且要排在配对行【之后】。
            // 例如 e=[改过的A, 新增, 原B]，m=[A, B]：
            //   应配成 e0→m0(改值), e1→-1(新增插在A下面), e2→m1
            int extra = Math.max(0, eGap - mGap);
            int pair = Math.min(eGap, mGap);
            for (int t = 0; t < extra; t++) {
                matched[prevE + 1 + pair + t] = -1;
            }
            for (int t = 0; t < pair; t++) {
                matched[prevE + 1 + t] = prevM + 1 + t;
            }
            // 多出来的上传行保持 -1（新增行），按顺序接在配对之后
            if (isAnchor) {
                prevE = end;
                prevM = endM;
            }
        }
        return matched;
    }

    /** 取某个总表行的采购名（合并单元格摊平后再取）。 */
    private static String ownerAt(Sheet ms, Map<Integer, String> merged, int row,
                                  int ownerCol, DataFormatter fmt) {
        if (merged.containsKey(row)) {
            return merged.get(row);
        }
        return cellText(ms.getRow(row), ownerCol, fmt);
    }

    /** 两行的内容是否一致（忽略采购列）。用 {@link #cellSig} 比对，公式按公式文本比。 */
    private static boolean sameRow(Row a, Row b, int aOwnerCol, int bOwnerCol, DataFormatter fmt) {
        int last = Math.max(Math.max(a.getLastCellNum(), b.getLastCellNum()), 0);
        for (int c = 0; c < last; c++) {
            if (c == aOwnerCol || c == bOwnerCol) {
                continue;
            }
            if (!cellSig(a, c, fmt).equals(cellSig(b, c, fmt))) {
                return false;
            }
        }
        return true;
    }

    /**
     * 公式单元格的「内容指纹」：有公式用公式文本（去 $ 便于比较），否则用值文本。
     *
     * <p>为什么不能直接比值：插行后 ONLYOFFICE 会重算公式，缓存值全变，
     * 但公式本身可能只是引用位移（$U13 → $U14）。按值比会误判成「内容不同」，
     * 把「插入行」当成「改值」覆盖掉相邻行。</p>
     */
    private static String cellSig(Row row, int col, DataFormatter fmt) {
        if (row == null || col < 0) {
            return "";
        }
        Cell cell = row.getCell(col);
        if (cell == null) {
            return "";
        }
        if (cell.getCellType() == CellType.FORMULA) {
            String f = cell.getCellFormula();
            return f == null ? "" : "=" + f.replace("$", "");
        }
        return cellText(row, col, fmt);
    }

    /**
     * 快速校验（保存前，秒级返回）：<b>只查两件事</b>。
     *
     * <ol>
     *   <li><b>新增了到料行</b> —— 行数变多 → 拒绝；</li>
     *   <li><b>改动了「不含到料计划」的行</b> —— 拒绝。</li>
     * </ol>
     *
     * <p>刻意<b>只读汇总这一张表</b>、只做结构比对，不做整本 POI 合并，
     * 所以大表也能几秒内给结论。命中就立刻把结果写给前端，用户马上看到红色提示，
     * 不必等 40～80 秒的后台合并。</p>
     *
     * <p><b>公式重算不算改动</b>：比对用的是 {@link #cellSig}，
     * 有公式就比公式文本（去掉 {@code $}），不看缓存值 ——
     * 公式引用位移导致数值变化属于正常现象，不会被误判。</p>
     *
     * @param master      主表（瘦身后的即可）
     * @param edited      编辑器回传
     * @param viewer      采购名
     * @param sheetName   只校验这张表（个人页是「RD瓶颈（汇总)」）
     * @return 校验结果；{@code ok=true} 表示没发现这两类问题
     */
    /**
     * 采购保存/导入前的「禁止新增到料行」探测（在线与线下同一套）。
     *
     * <p>既看相对个人视图的空白行被填，也看到料计划行条数变多（例如在原来第 31 行插行、
     * 末行不变），提示只带料号、不带行号。</p>
     */
    public List<Map<String, Object>> probeProcurementNewRows(byte[] ownerBaseline, byte[] master,
                                                             byte[] edited, String viewer,
                                                             String sheetName) throws IOException {
        List<Map<String, Object>> blocked = new ArrayList<Map<String, Object>>();
        if (ownerBaseline == null || master == null || edited == null
                || sheetName == null || sheetName.trim().isEmpty()) {
            return blocked;
        }
        String me = ArrivalPlanArchiveFilter.plainName(viewer);
        if (me == null || me.isEmpty()) {
            return blocked;
        }
        java.util.Set<Integer> baseRows = XlsxLastRowProbe.contentRows(ownerBaseline, sheetName);
        java.util.Set<Integer> editRows = XlsxLastRowProbe.contentRows(edited, sheetName);
        Integer firstNewRow = null;
        for (Integer rowNo : editRows) {
            if (!baseRows.contains(rowNo)) {
                firstNewRow = rowNo;
                break;
            }
        }
        DataFormatter fmt = new DataFormatter();
        try (Workbook mwb = new XSSFWorkbook(new ByteArrayInputStream(master));
             Workbook ewb = new XSSFWorkbook(new ByteArrayInputStream(edited))) {
            Sheet ms = mwb.getSheet(sheetName);
            Sheet es = ewb.getSheet(sheetName);
            if (ms == null || es == null) {
                return blocked;
            }
            int mHdr = ArrivalPlanArchiveFilter.findHeaderRow(ms, fmt);
            int eHdr = ArrivalPlanArchiveFilter.findHeaderRow(es, fmt);
            int mOwnerCol = ArrivalPlanArchiveFilter.findOwnerCol(ms, mHdr, fmt);
            int eOwnerCol = ArrivalPlanArchiveFilter.findOwnerCol(es, eHdr, fmt);
            if (mOwnerCol < 0 || eOwnerCol < 0) {
                return blocked;
            }
            int mModelCol = findModelCol(ms, mHdr, fmt);
            Map<Integer, String> mMerged = mergedOwnerValues(ms, mOwnerCol, fmt);
            Map<Integer, String> eMerged = mergedOwnerValues(es, eOwnerCol, fmt);

            if (firstNewRow != null) {
                int poiRow = firstNewRow.intValue() - 1;
                Row eRow = es.getRow(poiRow);
                SheetCtx eCtx = new SheetCtx(es.getSheetName(), eHdr,
                        findPartCol(es, eHdr, fmt), eMerged);
                eCtx.fillParts(es, fmt);
                ImportResult scratch = new ImportResult();
                addBlockedInsertRow(eCtx, eRow, firstNewRow.intValue(), fmt, scratch, mModelCol);
                if (!scratch.blockedInserts.isEmpty()) {
                    return scratch.blockedInserts;
                }
            }

            int mArrival = countOwnedArrivalRows(ms, mHdr, mOwnerCol, mMerged, me,
                    mModelCol, fmt);
            int eArrival = countOwnedArrivalRows(es, eHdr, eOwnerCol, eMerged, me,
                    mModelCol, fmt);
            if (eArrival > mArrival) {
                int ePartCol = findPartCol(es, eHdr, fmt);
                String partNo = partNoOfInsertHint(es, eHdr, eOwnerCol, eMerged, me,
                        ePartCol, mModelCol, mArrival, fmt);
                if (partNo.isEmpty()) {
                    SheetCtx mCtx = new SheetCtx(ms.getSheetName(), mHdr,
                            findPartCol(ms, mHdr, fmt), mMerged);
                    mCtx.fillParts(ms, fmt);
                    int mLast = lastContentRow(ms, mOwnerCol, fmt);
                    for (int r = mLast; r > mHdr && partNo.isEmpty(); r--) {
                        partNo = mCtx.partOfCached(r);
                    }
                }
                Map<String, Object> hit = new LinkedHashMap<String, Object>();
                hit.put("sheet", sheetName);
                hit.put("partNo", partNo);
                hit.put("message", ArrivalPlanRowCountChangedException
                        .formatBlockedInsertMessage(sheetName, partNo));
                blocked.add(hit);
                return blocked;
            }

            int mLast = lastContentRow(ms, mOwnerCol, fmt);
            int eLast = lastContentRow(es, eOwnerCol, fmt);
            if (eLast > mLast) {
                String partNo = "";
                int ePartCol = findPartCol(es, eHdr, fmt);
                for (int er = mLast + 1; er <= eLast && partNo.isEmpty(); er++) {
                    Row row = es.getRow(er);
                    if (row == null || isBlankRow(row, fmt)) {
                        continue;
                    }
                    if (ePartCol >= 0) {
                        partNo = cellText(row, ePartCol, fmt);
                    }
                }
                if (partNo.isEmpty()) {
                    SheetCtx mCtx = new SheetCtx(ms.getSheetName(), mHdr,
                            findPartCol(ms, mHdr, fmt), mMerged);
                    mCtx.fillParts(ms, fmt);
                    for (int r = mLast; r > mHdr; r--) {
                        String p = mCtx.partOfCached(r);
                        if (!p.isEmpty()) {
                            partNo = p;
                            break;
                        }
                    }
                }
                Map<String, Object> hit = new LinkedHashMap<String, Object>();
                hit.put("sheet", sheetName);
                hit.put("partNo", partNo);
                hit.put("message", ArrivalPlanRowCountChangedException
                        .formatBlockedInsertMessage(sheetName, partNo));
                blocked.add(hit);
            }
        }
        return blocked;
    }

    public ValidateResult validateBeforeMerge(byte[] master, byte[] edited, String viewer,
                                              String sheetName) {
        ValidateResult out = new ValidateResult();
        String me = ArrivalPlanArchiveFilter.plainName(viewer);
        if (me == null || me.isEmpty()) {
            out.ok = false;
            out.message = "无法识别修改人，拒绝保存";
            return out;
        }
        DataFormatter fmt = new DataFormatter();
        long t0 = System.currentTimeMillis();
        try (Workbook mwb = new XSSFWorkbook(new ByteArrayInputStream(master));
             Workbook ewb = new XSSFWorkbook(new ByteArrayInputStream(edited))) {
            Sheet ms = sheetName == null ? null : mwb.getSheet(sheetName);
            Sheet es = sheetName == null ? null : ewb.getSheet(sheetName);
            if (ms == null || es == null) {
                // 找不到就交给后续正式合并去判定，这里不拦
                out.ok = true;
                return out;
            }
            int mHdr = ArrivalPlanArchiveFilter.findHeaderRow(ms, fmt);
            int mOwnerCol = ArrivalPlanArchiveFilter.findOwnerCol(ms, mHdr, fmt);
            int eHdr = ArrivalPlanArchiveFilter.findHeaderRow(es, fmt);
            int eOwnerCol = ArrivalPlanArchiveFilter.findOwnerCol(es, eHdr, fmt);
            if (mOwnerCol < 0 || eOwnerCol < 0) {
                out.ok = true;
                return out;
            }
            Map<Integer, String> mMerged = mergedOwnerValues(ms, mOwnerCol, fmt);
            SheetCtx mCtx = new SheetCtx(ms.getSheetName(), mHdr,
                    findPartCol(ms, mHdr, fmt), mMerged);
            mCtx.fillParts(ms, fmt);

            int mLast = lastContentRow(ms, mOwnerCol, fmt);
            int eLast = lastContentRow(es, eOwnerCol, fmt);

            // ① 新增行：末行变大
            if (eLast > mLast) {
                String partNo = "";
                int eCtxPartCol = findPartCol(es, eHdr, fmt);
                for (int er = mLast + 1; er <= eLast && partNo.isEmpty(); er++) {
                    Row row = es.getRow(er);
                    if (row == null || isBlankRow(row, fmt)) {
                        continue;
                    }
                    if (eCtxPartCol >= 0) {
                        partNo = cellText(row, eCtxPartCol, fmt);
                    }
                }
                if (partNo.isEmpty()) {
                    for (int r = mLast; r > mHdr; r--) {
                        String p = mCtx.partOfCached(r);
                        if (!p.isEmpty()) {
                            partNo = p;
                            break;
                        }
                    }
                }
                Map<String, Object> hit = new LinkedHashMap<String, Object>();
                hit.put("sheet", ms.getSheetName());
                hit.put("partNo", partNo);
                hit.put("rowNo", eLast + 1);
                hit.put("message", ArrivalPlanRowCountChangedException
                        .formatBlockedInsertMessage(ms.getSheetName(), partNo));
                out.blockedInserts.add(hit);
                out.ok = false;
                out.message = hit.get("message").toString();
                log.info("快速校验：拒绝新增行 id_sheet={} 总表末行={} 上传末行={} 耗时={}ms",
                        ms.getSheetName(), mLast, eLast, System.currentTimeMillis() - t0);
                return out;
            }

            // 非到料行不在这里报错：行号对齐后只提交到料计划行，其余行不写。
            log.info("快速校验通过（无新增行） {} 耗时={}ms", ms.getSheetName(),
                    System.currentTimeMillis() - t0);
            out.ok = true;
            return out;
        } catch (Exception e) {
            // 校验本身出错不能挡住保存：交给后面的正式合并做权威判定
            log.warn("快速校验异常（放行给正式合并）：{}", e.getMessage());
            out.ok = true;
            return out;
        }
    }

    /** 快速校验结果。 */
    public static final class ValidateResult {
        public boolean ok = true;
        public String message = "";
        public final List<Map<String, Object>> blockedInserts =
                new ArrayList<Map<String, Object>>();
        public final List<Map<String, Object>> blockedModelEdits =
                new ArrayList<Map<String, Object>>();
    }

    /**
     * 取「用于报错文案」的料号。
     *
     * <p>顺序：① 本行料号列 → ② 机种格「到料计划xxx」后缀 → ③ 向上最近的非空料号。</p>
     *
     * <p><b>只用于提示文案</b>，不参与「能不能改」的判断 ——
     * 之前拿它当判据，导致「料号 160-2384 的非到料行」这种张冠李戴的报错。</p>
     */
    private static String resolvePartNo(Sheet sheet, int rowIdx, int partCol, int modelCol,
                                        Map<Integer, String> mergedModel, DataFormatter fmt) {
        // ① 本行料号列
        if (partCol >= 0) {
            String p = cellText(sheet.getRow(rowIdx), partCol, fmt);
            if (!p.isEmpty()) {
                return p;
            }
        }
        // ② 机种格后缀（「到料计划160-2297」→ 160-2297）
        if (modelCol >= 0) {
            String model = valAt(sheet, rowIdx, modelCol, mergedModel, fmt);
            String suffix = ArrivalPlanModelCellRule.suffixOf(model);
            if (!suffix.isEmpty()) {
                return suffix;
            }
        }
        // ③ 向上最近的非空料号
        if (partCol >= 0) {
            for (int r = rowIdx - 1; r >= 0; r--) {
                String p = cellText(sheet.getRow(r), partCol, fmt);
                if (!p.isEmpty()) {
                    return p;
                }
            }
        }
        return "";
    }

    /** 逐格 diff 写回，返回改动格数。 */
    /**
     * 逐格 diff 写回，返回改动格数。
     *
     * <p><b>公式保护</b>：如果总表这一格本来是公式、编辑器回传的也是公式，
     * 就按公式文本写回；绝不用「缓存值」把公式覆盖成死数字 ——
     * 那会让整列 SUM/VLOOKUP 链断掉，是不可逆的数据损坏。</p>
     */
    private int diffRow(Row eRow, Row mRow, int eOwnerCol, int mOwnerCol,
                        DataFormatter fmt, ImportResult r) {
        return diffRow(eRow, mRow, eOwnerCol, mOwnerCol, fmt, r, null, -1, -1);
    }

    /**
     * 逐格 diff 写回（带「机种格」业务校验）。
     *
     * @param ctx       sheet 上下文（取料号用于提示）；null 表示不做机种校验
     * @param modelCol  「机种」列（0-based）；-1 表示该 sheet 没有机种列
     * @param excelRow  该行 Excel 行号（1-based，仅用于提示文案）
     */
    private int diffRow(Row eRow, Row mRow, int eOwnerCol, int mOwnerCol,
                        DataFormatter fmt, ImportResult r, SheetCtx ctx,
                        int modelCol, int excelRow) {
        int n = 0;
        int last = Math.max(eRow.getLastCellNum(), 0);
        for (int c = 0; c < last; c++) {
            if (c == eOwnerCol || c == mOwnerCol) {
                continue; // 采购列不可改
            }
            Cell eCell = eRow.getCell(c);
            Cell mCell = mRow.getCell(c);
            boolean eFormula = eCell != null && eCell.getCellType() == CellType.FORMULA;
            boolean mFormula = mCell != null && mCell.getCellType() == CellType.FORMULA;

            if (eFormula && mFormula) {
                // 两边都是公式：公式文本一致就跳过（缓存值差异不算改动）
                String ef = eCell.getCellFormula() == null ? "" : eCell.getCellFormula();
                String mf = mCell.getCellFormula() == null ? "" : mCell.getCellFormula();
                if (ef.replace("$", "").equals(mf.replace("$", ""))) {
                    continue;
                }
                // 公式本身变了（采购改了公式）→ 按公式写回，保留公式能力
                mCell.setCellFormula(ef);
                r.changedCells++;
                n++;
                recordCellChange(r, mRow, ctx, excelRow, c, fmt, "=" + mf, "=" + ef);
                continue;
            }

            String nv = cellText(eRow, c, fmt);
            String ov = cellText(mRow, c, fmt);
            if (nv.equals(ov)) {
                continue;
            }
            // ── 机种格业务校验 ────────────────────────────────────────
            // 采购可以改「到料计划」后面的编号（到料计划 → 到料计划&C8、
            // 到料计划180-2223 → 到料计划180-2224），但不能改成别的名字、也不能清空。
            // 放开了会让这行不再是「到料计划行」，下次打开整行消失，等于数据丢失。
            if (modelCol >= 0 && c == modelCol
                    && !ArrivalPlanModelCellRule.isAllowedChange(ov, nv)) {
                String partNo = ctx == null ? "" : ctx.partOfCached(excelRow - 1);
                String msg = "机种格只允许改「到料计划」后面的编号（如 到料计划&C8、到料计划180-2223），"
                        + "不能改成别的名字或清空";
                r.skipped.add("SHEET " + (ctx == null ? "" : ctx.name)
                        + (partNo.isEmpty() ? "" : " · 料号 " + partNo)
                        + " · 第 " + excelRow + " 行：当前值「" + ov + "」→ 你改成了「"
                        + nv + "」，已忽略。" + msg);
                if (ctx != null) {
                    Map<String, Object> hit = new LinkedHashMap<String, Object>();
                    hit.put("sheet", ctx.name);
                    hit.put("partNo", partNo);
                    hit.put("rowNo", excelRow);
                    hit.put("oldValue", ov);
                    hit.put("newValue", nv);
                    hit.put("message", msg);
                    r.blockedModelEdits.add(hit);
                }
                continue;
            }
            Cell cell = mCell == null ? mRow.createCell(c) : mCell;
            writeValue(cell, nv);
            r.changedCells++;
            n++;
            recordCellChange(r, mRow, ctx, excelRow, c, fmt, ov, nv);
        }
        return n;
    }

    /** 把一格改动记进提交明细；超过上限只计数，避免一次保存撑爆记录文件。 */
    private static void recordCellChange(ImportResult r, Row mRow, SheetCtx ctx, int excelRow,
                                         int col, DataFormatter fmt, String oldValue, String newValue) {
        if (r == null || r.cellChanges.size() >= ArrivalPlanWorkbookDiff.MAX_CHANGES) {
            return;
        }
        Sheet sheet = mRow == null ? null : mRow.getSheet();
        int headerRow = ctx == null ? -1 : ctx.headerRow;
        int ownerCol = sheet == null ? -1 : ArrivalPlanArchiveFilter.findOwnerCol(sheet, headerRow, fmt);
        int partCol = ctx == null ? -1 : ctx.partCol;
        ArrivalPlanWorkbookDiff.CellSnap ov = new ArrivalPlanWorkbookDiff.CellSnap();
        ov.text = oldValue == null ? "" : oldValue;
        ArrivalPlanWorkbookDiff.CellSnap nv = new ArrivalPlanWorkbookDiff.CellSnap();
        nv.text = newValue == null ? "" : newValue;
        r.cellChanges.add(ArrivalPlanWorkbookDiff.changeOf(
                ctx == null ? (sheet == null ? "" : sheet.getSheetName()) : ctx.name,
                sheet, headerRow, ownerCol, partCol,
                excelRow <= 0 ? 0 : excelRow - 1, col, ov, nv, fmt));
    }

    /**
     * 把新增行插入总表 mr 位置，后面的行自动下移；采购列填本人。
     *
     * <p><b>为什么不能只调 shiftRows：</b>POI 的 {@code shiftRows} 只搬
     * row / cell（含行高、单元格样式），<b>不搬「区域型」对象</b>：
     * 合并单元格、条件格式、数据有效性等一律留在原坐标。</p>
     *
     * <p>结果就是：值下移了、格式没动 → 值和格式错位 → 用户看到「串行」。
     * 这张表首个 sheet 就有 31 个合并区 + 25 个条件格式，
     * 所以插一行后整组往下全都对不上。</p>
     *
     * <p>因此这里在 shift 之前先把区域对象按插入点重排。</p>
     */
    /**
     * 把一行插进总表 mr 位置（格式、合并、条件格式一起搬），采购列填本人。
     *
     * <p><b>顺序严格不能变</b>：先搬「区域型对象」（合并区域 / 条件格式），
     * 再 {@code shiftRows}，最后建行。反过来会重复偏移。</p>
     *
     * <p><b>样式必须显式复制</b>：{@code shiftRows(..., copyRowHeight=true, ...)}
     * 只搬行高和已有单元格的 {@code s=} 索引，新建的行是空白的。
     * 所以这里逐格 {@code setCellStyle}，把模板行（上面那行）的样式抄过来，
     * 这样新行的边框、底色、数字格式、字体都和原表一致。</p>
     */
    private void insertedRow(Sheet ms, Row src, int mr, int mOwnerCol, String me,
                             DataFormatter fmt, ImportResult r) {
        int last = ms.getLastRowNum();
        if (mr <= last) {
            shiftMergedRegions(ms, mr);
            shiftConditionalFormattings(ms, mr);
            ms.shiftRows(mr, last, 1, true, false);
        }
        // shiftRows 把原 mr 行推到 mr+1，mr 位置上仍挂着旧 Row 引用，先清空内容
        Row target = ms.getRow(mr);
        if (target == null) {
            target = ms.createRow(mr);
        } else {
            int existingLast = Math.max(target.getLastCellNum(), 0);
            for (int c = 0; c < existingLast; c++) {
                Cell old = target.getCell(c);
                if (old != null) {
                    old.setBlank();
                }
            }
        }

        // 模板行：用【上面那一行】。shiftRows 之后 mr+1 是刚被推下去的原 mr 行，
        // 但 mr 位置上原本挂着的是空 Row（还没有内容），拿它当模板会得到白板样式。
        // 采购在 Excel 里插行时，新行的格式默认继承上面一行 —— 这里保持一致。
        Row template = mr > 0 ? ms.getRow(mr - 1) : null;
        if (template == null) {
            template = src;
        }
        // 行高原样继承
        if (template != null) {
            try {
                target.setHeight(template.getHeight());
                target.setZeroHeight(template.getZeroHeight());
            } catch (Exception ignore) {
                // 行高搬不过去不影响数据
            }
        }

        // 列范围：必须取「模板行」和「上传新行」的较大值。
        //
        // 这里是边框缺失的根因：原来只按 src（上传文件里的新行）的列数遍历，
        // 采购实际只填了前几列 → getLastCellNum() 很小 → 后面几十列
        // 根本没创建单元格 → 没有 s= 样式索引 → 没有边框/底色。
        // 改成按模板行的列数为主，整行所有列都建出来并继承样式。
        int srcLast = Math.max(src.getLastCellNum(), 0);
        int tplLast = template == null ? 0 : Math.max(template.getLastCellNum(), 0);
        int lastCell = Math.max(srcLast, tplLast);
        for (int c = 0; c < lastCell; c++) {
            if (c == mOwnerCol) {
                continue;
            }
            Cell t = target.getCell(c);
            if (t == null) {
                t = target.createCell(c);
            }
            // 关键：样式必须显式复制，否则新行没有边框/底色/数字格式
            if (template != null) {
                Cell tpl = template.getCell(c);
                if (tpl != null) {
                    try {
                        t.setCellStyle(tpl.getCellStyle());
                    } catch (Exception ignore) {
                        // 样式复制失败不影响值
                    }
                }
            }
            if (c >= srcLast) {
                // 模板行有、上传新行没有的列：只继承样式，不写值
                continue;
            }
            // 公式要保留成公式，不能写成死值
            Cell srcCell = src.getCell(c);
            if (srcCell != null
                    && srcCell.getCellType() == org.apache.poi.ss.usermodel.CellType.FORMULA) {
                try {
                    t.setCellFormula(srcCell.getCellFormula());
                    continue;
                } catch (Exception ignore) {
                    // 落到写值
                }
            }
            writeValue(t, cellText(src, c, fmt));
        }
        // 采购列：既有值也要继承样式
        Cell ownerCell = target.getCell(mOwnerCol);
        if (ownerCell == null) {
            ownerCell = target.createCell(mOwnerCol);
        }
        if (template != null) {
            Cell tplOwner = template.getCell(mOwnerCol);
            if (tplOwner != null) {
                try {
                    ownerCell.setCellStyle(tplOwner.getCellStyle());
                } catch (Exception ignore) {
                    // 忽略
                }
            }
        }
        ownerCell.setCellValue(me);
        r.changedCells += lastCell;
    }

    /** 按值类型写入：数字写数字，其余写字符串；空值清空内容但保留样式。 */
    private static void writeValue(Cell cell, String value) {
        if (value == null || value.isEmpty()) {
            cell.setBlank();
            return;
        }
        String s = value.trim();
        if (s.matches("-?\\d+(\\.\\d+)?")) {
            try {
                cell.setCellValue(Double.parseDouble(s));
                return;
            } catch (NumberFormatException ignore) {
                // 落到字符串
            }
        }
        cell.setCellValue(s);
    }

    /**
     * 合并单元格跟着插入位下移。
     *
     * <ul>
     *   <li>整个区域在插入位下方 → 整体 +1</li>
     *   <li>插入位落在区域内部 → 下边界 +1（把新行纳入合并，与 Excel 一致）</li>
     *   <li>整个区域在插入位上方 → 不动</li>
     * </ul>
     */
    private static void shiftMergedRegions(Sheet ms, int insertAt) {
        java.util.List<CellRangeAddress> all =
                new java.util.ArrayList<CellRangeAddress>();
        for (CellRangeAddress r : ms.getMergedRegions()) {
            all.add(new CellRangeAddress(
                    r.getFirstRow(), r.getLastRow(),
                    r.getFirstColumn(), r.getLastColumn()));
        }
        if (all.isEmpty()) {
            return;
        }
        // POI 只能按下标移除，且移除后下标会变 —— 反复删第 0 个最稳妥
        int guard = 0;
        while (!ms.getMergedRegions().isEmpty() && guard++ < 10000) {
            try {
                ms.removeMergedRegion(0);
            } catch (Exception e) {
                break;
            }
        }
        for (CellRangeAddress r : all) {
            int nf = r.getFirstRow();
            int nl = r.getLastRow();
            if (r.getFirstRow() >= insertAt) {
                nf = r.getFirstRow() + 1;
                nl = r.getLastRow() + 1;
            } else if (r.getLastRow() >= insertAt) {
                nl = r.getLastRow() + 1;
            }
            try {
                ms.addMergedRegion(new CellRangeAddress(
                        nf, nl, r.getFirstColumn(), r.getLastColumn()));
            } catch (Exception e) {
                // 重建失败就把原区域加回去，宁可少移也不要丢结构
                try {
                    ms.addMergedRegion(r);
                } catch (Exception ignore) {
                    // 放弃该区域
                }
            }
        }
    }

    /**
     * 条件格式跟着插入位下移。
     *
     * <p>用底层 OOXML（{@code CTWorksheet.getConditionalFormattingList()}）操作：
     * 高位 API {@code SheetConditionalFormatting} 没有枚举/移动条件格式的方法，
     * 只能新增，改不了已有区域。底层 {@code CTConditionalFormatting.setSqref}
     * 可以直接改区域字符串，规则和 dxf 样式都不用碰 —— 最安全。</p>
     */
    private static void shiftConditionalFormattings(Sheet ms, int insertAt) {
        if (!(ms instanceof org.apache.poi.xssf.usermodel.XSSFSheet)) {
            return;
        }
        try {
            org.openxmlformats.schemas.spreadsheetml.x2006.main.CTWorksheet ct =
                    ((org.apache.poi.xssf.usermodel.XSSFSheet) ms).getCTWorksheet();
            if (ct == null) {
                return;
            }
            java.util.List<org.openxmlformats.schemas.spreadsheetml.x2006.main.CTConditionalFormatting> list;
            try {
                list = ct.getConditionalFormattingList();
            } catch (Throwable t) {
                return;
            }
            if (list == null || list.isEmpty()) {
                return;
            }
            for (org.openxmlformats.schemas.spreadsheetml.x2006.main.CTConditionalFormatting cf
                    : list) {
                java.util.List<String> sqref = cf.getSqref();
                if (sqref == null || sqref.isEmpty()) {
                    continue;
                }
                java.util.List<String> moved = new java.util.ArrayList<String>();
                boolean anyChanged = false;
                for (String one : sqref) {
                    String s = shiftSqrefRows(one, insertAt);
                    if (s == null) {
                        // 有解析不了的，整条跳过不动，避免写坏
                        moved = null;
                        break;
                    }
                    if (!s.equals(one)) {
                        anyChanged = true;
                    }
                    moved.add(s);
                }
                if (moved != null && anyChanged) {
                    cf.setSqref(moved);
                }
            }
        } catch (Throwable t) {
            // 底层结构在不同 POI 版本里可能略有差异，失败就放弃移动，
            // 宁可条件格式少移也不要让整次保存失败。
            log.debug("移动条件格式失败（已跳过）: {}", t.getMessage());
        }
    }

    /**
     * 把 A1 引用串（如 {@code "A1:H650 A3:D9"}）里所有行号按插入点下移。
     *
     * @return 新的引用串；解析不了返回 null
     */
    private static String shiftSqrefRows(String sqref, int insertAt) {
        if (sqref == null || sqref.trim().isEmpty()) {
            return null;
        }
        String[] parts = sqref.trim().split("\\s+");
        StringBuilder sb = new StringBuilder();
        java.util.regex.Pattern p = java.util.regex.Pattern.compile(
                "(\\$?[A-Z]+\\$?)(\\d+)(?::(\\$?[A-Z]+\\$?)(\\d+))?");
        for (int i = 0; i < parts.length; i++) {
            String part = parts[i];
            java.util.regex.Matcher m = p.matcher(part);
            if (!m.matches()) {
                return null; // 有看不懂的引用，整体放弃，避免写坏
            }
            String col1 = m.group(1);
            int row1 = Integer.parseInt(m.group(2));
            String col2 = m.group(3);
            int row2 = m.group(4) == null ? row1 : Integer.parseInt(m.group(4));

            int nr1 = row1;
            int nr2 = row2;
            if (row1 >= insertAt) {
                nr1 = row1 + 1;
                nr2 = row2 + 1;
            } else if (row2 >= insertAt) {
                nr2 = row2 + 1;
            }
            if (i > 0) {
                sb.append(' ');
            }
            if (col2 == null) {
                sb.append(col1).append(nr1);
            } else {
                sb.append(col1).append(nr1).append(':').append(col2).append(nr2);
            }
        }
        return sb.toString();
    }

    /** 采购名比对：「Eva 战思宇」与「战思宇」视为同一人。 */
    private static boolean sameOwner(String owner, String me) {
        if (owner == null || owner.isEmpty()) {
            return false;
        }
        return ArrivalPlanArchiveFilter.plainName(owner).equalsIgnoreCase(me);
    }

    /** 把「采购」列上合并区域的值摊到区域内每一行。 */
    /**
     * 机种列「合并单元格摊平」：行号 → 机种值。
     *
     * <p>为什么必须摊平：到料计划行的「机种」格常与上下行合并，
     * 只有合并区左上角有「…%到料计划%」文本，其余行读出来是空的。
     * 不摊平就会把同组的其他行误判成「非到料计划行」，
     * 用户改自己的到料行反而被拒绝（实测就踩了这个坑）。</p>
     */
    private static Map<Integer, String> mergedColValues(Sheet sheet, int col, DataFormatter fmt) {
        Map<Integer, String> out = new LinkedHashMap<Integer, String>();
        if (col < 0) {
            return out;
        }
        for (CellRangeAddress range : sheet.getMergedRegions()) {
            if (col < range.getFirstColumn() || col > range.getLastColumn()) {
                continue;
            }
            String value = cellText(sheet.getRow(range.getFirstRow()), col, fmt);
            if (value.isEmpty()) {
                continue;
            }
            for (int r = range.getFirstRow(); r <= range.getLastRow(); r++) {
                out.put(r, value);
            }
        }
        return out;
    }

    /**
     * 该行是否允许改动。
     *
     * <p><b>规则（用户口径）</b>：采购只能看到自己的行；在自己这些行里，
     * 只要该行是「到料计划」相关就允许改。<b>不要求本行机种格严格等于某个值</b> ——
     * 真实数据里同一块内不同行的机种格写法不统一（有的写 {@code 到料计划160-2297}、
     * 有的只写 {@code 到料计划}、还有 {@code 到料计划-160-2204（UMT）}），
     * 拿「本行必须含某固定值」当判据会大量误拒。</p>
     *
     * <p>判据只有一条：<b>本行机种格含「到料计划」</b>。
     * 不把合并区、也不把同料号块的上一行继承过来。</p>
     */
    private static boolean isArrivalRowResolved(Sheet sheet, int rowIdx, int modelCol,
                                                Map<Integer, String> mergedModel,
                                                DataFormatter fmt) {
        return isArrivalRowResolved(sheet, rowIdx, modelCol, mergedModel, -1, fmt);
    }

    private static boolean isArrivalRowResolved(Sheet sheet, int rowIdx, int modelCol,
                                                Map<Integer, String> mergedModel,
                                                int partCol, DataFormatter fmt) {
        if (rowIdx < 0 || modelCol < 0) {
            return false;
        }
        // 只认本行机种格。个人视图保留原始行号，不把合并区或上一行的标记继承下来。
        Row row = sheet.getRow(rowIdx);
        return ArrivalPlanModelCellRule.isArrivalPlanModel(cellText(row, modelCol, fmt));
    }

    /** 该行所属块的首个料号：向上找最近的非空料号。 */
    private static String blockPartOf(Sheet sheet, int rowIdx, int partCol, DataFormatter fmt) {
        for (int r = rowIdx; r >= 0; r--) {
            Row row = sheet.getRow(r);
            if (row == null) {
                continue;
            }
            String p = cellText(row, partCol, fmt);
            if (!p.isEmpty()) {
                return p;
            }
        }
        return "";
    }

    /** 该行所属块的料号：向上找最近的非空料号。 */
    private static String blockPartOfLegacyRemoved(Sheet sheet, int rowIdx, int partCol, DataFormatter fmt) {
        for (int r = rowIdx; r >= 0; r--) {
            Row row = sheet.getRow(r);
            if (row == null) {
                continue;
            }
            String p = cellText(row, partCol, fmt);
            if (!p.isEmpty()) {
                return p;
            }
        }
        return "";
    }

    private static String valAt(Sheet sheet, int row, int col,
                                Map<Integer, String> merged, DataFormatter fmt) {
        if (merged != null && merged.containsKey(row)) {
            return merged.get(row);
        }
        Row r = sheet.getRow(row);
        return r == null ? "" : cellText(r, col, fmt);
    }

    private static Map<Integer, String> mergedOwnerValues(Sheet sheet, int ownerCol, DataFormatter fmt) {
        Map<Integer, String> out = new LinkedHashMap<Integer, String>();
        for (CellRangeAddress range : sheet.getMergedRegions()) {
            if (ownerCol < range.getFirstColumn() || ownerCol > range.getLastColumn()) {
                continue;
            }
            Row first = sheet.getRow(range.getFirstRow());
            String value = cellText(first, ownerCol, fmt);
            if (value.isEmpty()) {
                continue;
            }
            for (int r = range.getFirstRow(); r <= range.getLastRow(); r++) {
                out.put(r, value);
            }
        }
        return out;
    }

    private static boolean isBlankRow(Row row, DataFormatter fmt) {
        for (int c = 0; c < Math.max(row.getLastCellNum(), 0); c++) {
            if (!cellText(row, c, fmt).isEmpty()) {
                return false;
            }
        }
        return true;
    }

    /** 取单元格文本（公式取缓存值）。统一委托，避免各处口径不一致。 */
    private static String cellText(Row row, int col, DataFormatter fmt) {
        return ArrivalPlanArchiveFilter.cellText(row, col, fmt);
    }
}