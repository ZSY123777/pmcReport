<template>
  <el-dialog
    :model-value="modelValue"
    width="1440px"
    top="3vh"
    align-center
    append-to-body
    destroy-on-close
    class="bn-guide-dialog"
    :z-index="3400"
    @update:model-value="emit('update:modelValue', $event)"
    @opened="onOpened"
  >
    <template #header="{ titleId, titleClass }">
      <span :id="titleId" :class="titleClass">瓶颈明细 · 操作说明</span>
    </template>
    <div class="guide-shell">
      <aside class="guide-sidebar">
        <div class="guide-sidebar-title">目录</div>
        <nav class="guide-toc">
          <a
            v-for="item in tocItems"
            :key="item.id"
            href="#"
            class="guide-toc-link"
            :class="{ 'is-active': activeSection === item.id }"
            @click.prevent="scrollTo(item.id)"
          >
            {{ item.label }}
          </a>
        </nav>
      </aside>
      <div ref="contentRef" class="guide-content" @scroll.passive="onContentScroll">
      <section id="g-biz" class="guide-sec">
        <h4>业务逻辑</h4>
        <table class="guide-table">
          <thead>
            <tr>
              <th style="width: 7em">步骤</th>
              <th>做什么</th>
              <th>结果</th>
            </tr>
          </thead>
          <tbody>
            <tr>
              <td>1. 认机种</td>
              <td>从「投产计划」取要做的机种</td>
              <td>一机种 → 一张输出表</td>
            </tr>
            <tr>
              <td>2. 拆料号</td>
              <td>用 BOM 对上机种/制程，按替代组并块</td>
              <td>每个料号块 5 行</td>
            </tr>
            <tr>
              <td>3. 算需求</td>
              <td>周投产 × 用量 × (1+超领)</td>
              <td>本机种每周要多少料</td>
            </tr>
            <tr>
              <td>4. 对供需</td>
              <td>库存 / 到料 / 其它项目需求 叠到同一周轴</td>
              <td>看哪周开始缺</td>
            </tr>
            <tr>
              <td>5. 算补单</td>
              <td>LT 内需求 vs 可用库存，再按 MOQ 取整</td>
              <td>尾部补单结论</td>
            </tr>
          </tbody>
        </table>
      </section>

      <section id="g-models" class="guide-sec">
        <h4>具体生成哪些机种</h4>
        <p class="guide-hint">生成谁 = <strong>可集成名单</strong> ∩ <strong>弹窗勾选</strong>。</p>
        <table class="guide-table">
          <thead>
            <tr>
              <th style="width: 8em">决定层</th>
              <th>要点</th>
            </tr>
          </thead>
          <tbody>
            <tr>
              <td>① 可集成名单</td>
              <td>投产计划有的机种，且 BOM + 制程能对上。</td>
            </tr>
            <tr>
              <td>② 弹窗勾选</td>
              <td>勾谁生成谁；默认全选。</td>
            </tr>
          </tbody>
        </table>
      </section>

      <section id="g-values" class="guide-sec">
        <h4>生成表怎么取值（按写入顺序）</h4>
        <p class="guide-hint">
          首块参照：行 5～9 为一块；列 <code>I</code> 料号 · <code>Q</code> 机种 · <code>R</code> 用量 · <code>S</code> 起周列 · <code>AV</code> 起尾部。
        </p>

        <h5 class="guide-subh">① 按行（周列 S 起，不同行写不同公式）</h5>
        <table class="guide-table">
          <thead>
            <tr>
              <th class="col-seq">序</th>
              <th class="col-row">行</th>
              <th class="col-label">Q 列标签</th>
              <th class="col-mean">含义</th>
              <th class="col-logic">周列公式</th>
              <th class="col-ex">示例 ①</th>
              <th class="col-ex">示例 ②</th>
            </tr>
          </thead>
          <tbody>
            <tr class="row-head">
              <td>1</td>
              <td>1</td>
              <td>天数</td>
              <td>累计日历跨度</td>
              <td>整行 LET 按列累计</td>
              <td><code class="formula">S1 =LET(h,INDEX($2:$2,COLUMN()),p,IF(COLUMN()=19,0,INDEX($1:$1,COLUMN()-1)),d,…,p+d)</code></td>
              <td><code class="formula">T1 =向右拖</code></td>
            </tr>
            <tr class="row-head">
              <td>2</td>
              <td>2</td>
              <td>列名表头</td>
              <td>固定列名 + 尾部表头</td>
              <td>文本（版式复制）</td>
              <td class="cell-muted">—</td>
              <td class="cell-muted">—</td>
            </tr>
            <tr>
              <td>3</td>
              <td>5</td>
              <td>机型</td>
              <td>本机种主需求</td>
              <td>投产周量 × 用量 × (1+超领)</td>
              <td><code class="formula">S5 =投产计划!S$12*$R$5*(1+N($N$5))</code></td>
              <td><code class="formula">T5 =投产计划!T$12*$R$5*(1+N($N$5))</code></td>
            </tr>
            <tr>
              <td>4</td>
              <td>6</td>
              <td>其他机种</td>
              <td>RD 其它项目需求</td>
              <td>SUMIFS：同料号、机种≠本机种</td>
              <td><code class="formula">S6 =SUMIFS(RD!周列,RD!料号,$I$5,RD!机种,"&lt;&gt;"&amp;$Q$5)</code></td>
              <td><code class="formula">S6 =SUMIFS(…,$I$5)+SUMIFS(…,$I$6)</code></td>
            </tr>
            <tr>
              <td>5</td>
              <td>7</td>
              <td>到料计划</td>
              <td>计划到货</td>
              <td>XLOOKUP 料号取到料周列</td>
              <td><code class="formula">S7 =XLOOKUP($I$5,到料!C:C,到料!S:S,0)</code></td>
              <td><code class="formula">T7 =XLOOKUP($I$5,到料!C:C,到料!T:T,0)</code></td>
            </tr>
            <tr>
              <td>6</td>
              <td>8</td>
              <td>投产缺口</td>
              <td>生产视角滚周缺口</td>
              <td>生产库存 − 累计(5+6) + 累计 7</td>
              <td><code class="formula">S8 =SUM($O$5:$O$9)+SUM($F$5:$F$9)-SUM($S$5:$S$6)+SUM($S$7:$S$7)</code></td>
              <td><code class="formula">T8 =…-SUM($S$5:$T$6)+SUM($S$7:$T$7)</code></td>
            </tr>
            <tr>
              <td>7</td>
              <td>9</td>
              <td>订单缺口</td>
              <td>订单视角滚周缺口</td>
              <td>(RD+未清+M厂) − 累计(5+6) + 在途</td>
              <td><code class="formula">S9 =SUM($O$5:$P$9)+SUM($F$5:$F$9)-SUM($S$5:$S$6)+SUM($G$5:$G$9)</code></td>
              <td><code class="formula">T9 =…-SUM($S$5:$T$6)+SUM($G$5:$G$9)</code></td>
            </tr>
          </tbody>
        </table>

        <h5 class="guide-subh">② 按列（固定竖列，每块内写入）</h5>
        <table class="guide-table">
          <thead>
            <tr>
              <th class="col-seq">序</th>
              <th class="col-letter">列</th>
              <th class="col-name">列名</th>
              <th class="col-rows">适用行</th>
              <th class="col-logic">取值 / 公式</th>
              <th class="col-ex">示例 ①</th>
              <th class="col-ex">示例 ②</th>
              <th class="col-src">来源</th>
            </tr>
          </thead>
          <tbody>
            <tr>
              <td>1</td>
              <td><code>Q</code></td>
              <td>项目</td>
              <td>5～9</td>
              <td>标签常量；第 5 行写机种名</td>
              <td><code class="formula">Q5 ="ABC-123"</code></td>
              <td class="cell-muted">Q6～Q9 固定文本</td>
              <td>版式</td>
            </tr>
            <tr>
              <td>2</td>
              <td><code>I</code></td>
              <td>BOM料号</td>
              <td>5～9</td>
              <td>常量；互替每组一行</td>
              <td><code class="formula">I5 ="504-12345"</code></td>
              <td><code class="formula">I6 ="504-67890"</code></td>
              <td>BOM</td>
            </tr>
            <tr>
              <td>3</td>
              <td><code>J/K/L/M</code></td>
              <td>版本/描述/供应商/L/T</td>
              <td>5～9</td>
              <td>XLOOKUP(本行料号)</td>
              <td><code class="formula">J5 =XLOOKUP($I$5,物料!C:C,物料!D:D,"")</code></td>
              <td><code class="formula">K5 =XLOOKUP($I$5,物料!C:C,物料!E:E,"")</code></td>
              <td>物料</td>
            </tr>
            <tr>
              <td>4</td>
              <td><code>C</code></td>
              <td>公用/专用</td>
              <td>仅 5</td>
              <td>BOM 取项目 → COUNTIFS RD</td>
              <td><code class="formula">C5 =LET(proj,…,IF(COUNTIFS(RD!C:C,$I$5,RD!E:E,"&lt;&gt;"&amp;proj)&gt;0,"公用","专用"))</code></td>
              <td class="cell-muted">—</td>
              <td>BOM+RD</td>
            </tr>
            <tr>
              <td>5</td>
              <td><code>R</code></td>
              <td>用量</td>
              <td>仅 5</td>
              <td>LET 匹配 BOM，取首条</td>
              <td><code class="formula">R5 =LET(…,XLOOKUP(1,(SEARCH($Q$5,cM))*(cP="PCBA")*(cPn=$I$5),cQ,0))</code></td>
              <td class="cell-muted">互替 R6～R9 空</td>
              <td>BOM</td>
            </tr>
            <tr>
              <td>6</td>
              <td><code>N</code></td>
              <td>超领</td>
              <td>仅 5</td>
              <td>XLOOKUP 装配报废率</td>
              <td><code class="formula">N5 =XLOOKUP($I$5,物料!C:C,物料!Y:Y,0)</code></td>
              <td class="cell-muted">—</td>
              <td>物料</td>
            </tr>
            <tr>
              <td>7</td>
              <td><code>O/F/G/P</code></td>
              <td>RD库存/未清/OPR</td>
              <td>5～9</td>
              <td>SUMIFS(料号+厂别+线边)；DO=是加 MFG</td>
              <td><code class="formula">O5 =LET(rd,SUMIFS(库存!G:G,库存!C:C,$I$5,库存!A:A,"1000",库存!B:B,"RD"),…)</code></td>
              <td><code class="formula">O6 =…$I$6…</code></td>
              <td>库存</td>
            </tr>
            <tr>
              <td>8</td>
              <td><code>AV</code></td>
              <td>缺料天数</td>
              <td>仅 5</td>
              <td>第 9 行周列首次为负 → 取第 1 行天数</td>
              <td><code class="formula">AV5 =INDEX($1:$1,MATCH(TRUE,$S$9:AU$9&lt;0,0))</code></td>
              <td class="cell-muted">—</td>
              <td>本块</td>
            </tr>
            <tr>
              <td>9</td>
              <td><code>AW/AX</code></td>
              <td>项目/总需求 L/T</td>
              <td>仅 5</td>
              <td>SUMPRODUCT(天数&lt;LT × 周列)</td>
              <td><code class="formula">AW5 =SUMPRODUCT(($1:$1&lt;LT)*($S$5:AU$5))</code></td>
              <td><code class="formula">AX5 =SUMPRODUCT(($1:$1&lt;LT)*($S$5:AU$5+$S$6:AU$6))</code></td>
              <td>周列</td>
            </tr>
            <tr>
              <td>10</td>
              <td><code>AY</code></td>
              <td>MOQ</td>
              <td>仅 5</td>
              <td>XLOOKUP 料号</td>
              <td><code class="formula">AY5 =IFERROR(XLOOKUP($I$5,物料!C:C,物料!J:J,0),0)</code></td>
              <td class="cell-muted">—</td>
              <td>物料</td>
            </tr>
            <tr>
              <td>11</td>
              <td><code>AZ/BA</code></td>
              <td>补单核算</td>
              <td>仅 5</td>
              <td>SUM(O+P+G) − L/T 需求</td>
              <td><code class="formula">AZ5 =SUM($O$5:$O$9)+SUM($P$5:$P$9)+SUM($G$5:$G$9)-AW5</code></td>
              <td><code class="formula">BA5 =…-AX5</code></td>
              <td>库存+LT</td>
            </tr>
            <tr>
              <td>12</td>
              <td><code>BB</code></td>
              <td>补单数量</td>
              <td>仅 5</td>
              <td>IFS(AZ,BA,MOQ,AW)</td>
              <td><code class="formula">BB5 =IFS(AND(AZ5&lt;0,BA5&lt;0),CEILING(ABS(MAX(AZ5,BA5)),AY5),…)</code></td>
              <td class="cell-muted">—</td>
              <td>补单</td>
            </tr>
            <tr>
              <td>13</td>
              <td><code>BC</code></td>
              <td>库存齐套</td>
              <td>仅 5</td>
              <td>SUM(O) ÷ (R×(1+N))</td>
              <td><code class="formula">BC5 =IF(R5*(1+N(N5))=0,"",SUM(O5:O9)/(R5*(1+N(N5))))</code></td>
              <td class="cell-muted">—</td>
              <td>库存</td>
            </tr>
          </tbody>
        </table>
      </section>
      </div>
    </div>
  </el-dialog>
</template>

<script setup>
import { nextTick, ref, watch } from 'vue'

defineOptions({ name: 'BottleneckOpsGuideDialog' })

const props = defineProps({
  modelValue: { type: Boolean, default: false },
  section: { type: String, default: '' }
})

const emit = defineEmits(['update:modelValue'])

const tocItems = [
  { id: 'g-biz', label: '业务逻辑' },
  { id: 'g-models', label: '生成哪些机种' },
  { id: 'g-values', label: '生成表怎么取值' }
]

const contentRef = ref(null)
const activeSection = ref('g-biz')

function scrollTo(id) {
  const root = contentRef.value
  const targetId = id || 'g-biz'
  if (!root || !targetId) return
  const el = root.querySelector(`#${CSS.escape(targetId)}`)
  if (!el) return
  activeSection.value = targetId
  root.scrollTop = Math.max(0, el.offsetTop - 4)
}

function syncActiveSection() {
  const root = contentRef.value
  if (!root) return
  const sections = tocItems
    .map(item => ({ id: item.id, el: root.querySelector(`#${CSS.escape(item.id)}`) }))
    .filter(x => x.el)
  const top = root.scrollTop + 12
  let current = sections[0]?.id || 'g-biz'
  for (const sec of sections) {
    if (sec.el.offsetTop <= top) current = sec.id
  }
  activeSection.value = current
}

function onContentScroll() {
  syncActiveSection()
}

async function onOpened() {
  await nextTick()
  if (props.section) {
    scrollTo(props.section)
  } else {
    syncActiveSection()
  }
}

watch(
  () => props.section,
  (id) => {
    if (props.modelValue && id) {
      nextTick(() => scrollTo(id))
    }
  }
)
</script>

<style scoped>
.guide-shell {
  display: grid;
  grid-template-columns: 132px 1fr;
  gap: 20px;
  height: min(82vh, 720px);
  min-height: 0;
  overflow: hidden;
}

.guide-sidebar {
  min-height: 0;
  overflow: auto;
  border-right: 1px solid #e6ddd0;
  padding-right: 8px;
}

.guide-sidebar-title {
  font-size: 12px;
  color: #8a8276;
  margin-bottom: 8px;
}

.guide-toc {
  display: flex;
  flex-direction: column;
  gap: 4px;
}

.guide-toc-link {
  display: block;
  padding: 6px 8px;
  border-radius: 6px;
  color: #5c564c;
  text-decoration: none;
  font-size: 13px;
}

.guide-toc-link:hover,
.guide-toc-link.is-active {
  background: rgba(184, 149, 106, 0.14);
  color: #6b4f2e;
}

.guide-content {
  min-height: 0;
  min-width: 0;
  overflow: auto;
  padding-right: 4px;
  overscroll-behavior: contain;
  -webkit-overflow-scrolling: touch;
}

.guide-sec {
  margin-bottom: 20px;
}

.guide-sec:last-child {
  margin-bottom: 0;
}

.guide-sec h4 {
  margin: 0 0 8px;
  font-size: 15px;
  color: #2c2820;
}

.guide-subh {
  margin: 14px 0 8px;
  font-size: 13px;
  font-weight: 650;
  color: #6b4f2e;
}

.guide-subh:first-of-type {
  margin-top: 4px;
}

.guide-hint {
  margin: 0 0 8px;
  font-size: 12px;
  line-height: 1.55;
  color: #9a9286;
}

.guide-hint code {
  font-family: ui-monospace, Menlo, Consolas, monospace;
  font-size: 11px;
  color: #6b4f2e;
  background: rgba(184, 149, 106, 0.1);
  padding: 0 3px;
  border-radius: 3px;
}

.guide-table {
  width: 100%;
  border-collapse: collapse;
  font-size: 12px;
  line-height: 1.45;
  color: #5c564c;
}

.guide-table th,
.guide-table td {
  border: 1px solid #e6ddd0;
  padding: 6px 8px;
  vertical-align: top;
  text-align: left;
}

.guide-table th {
  background: #f7f1e6;
  color: #6b4f2e;
  font-weight: 650;
}

.guide-table .row-head td {
  background: #faf6ef;
}

.guide-table .col-seq {
  width: 2.2em;
  white-space: nowrap;
}

.guide-table .col-row {
  width: 4.5em;
  white-space: nowrap;
}

.guide-table .col-letter {
  width: 2.5em;
  text-align: center;
}

.guide-table .col-label {
  width: 6em;
}

.guide-table .col-name {
  width: 6.5em;
}

.guide-table .col-rows {
  width: 5em;
  white-space: nowrap;
}

.guide-table .col-src {
  width: 4.5em;
  white-space: nowrap;
}

.guide-table .col-ex {
  min-width: 180px;
}

.guide-table code,
.guide-table .formula {
  font-family: ui-monospace, SFMono-Regular, Menlo, Consolas, monospace;
  font-size: 10.5px;
  color: #6b4f2e;
  background: rgba(184, 149, 106, 0.1);
  padding: 1px 3px;
  border-radius: 3px;
  word-break: break-all;
}

.guide-table .cell-muted {
  color: #9a9286;
  font-size: 11px;
}
</style>

<style>
.bn-guide-dialog.el-dialog {
  width: min(1440px, 98vw) !important;
  max-width: 1440px;
  border-radius: 12px;
  overflow: hidden;
}

.bn-guide-dialog .el-dialog__header {
  margin-right: 0;
  padding: 14px 18px 10px;
  border-bottom: 1px solid #e6ddd0;
}

.bn-guide-dialog .el-dialog__title,
.bn-guide-dialog .el-dialog__header span {
  color: #2c2820;
  font-weight: 650;
}

.bn-guide-dialog .el-dialog__body {
  padding: 14px 18px 18px;
  background: #fffdf8;
}
</style>
