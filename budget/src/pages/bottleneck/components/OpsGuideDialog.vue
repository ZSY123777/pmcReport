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

      <section id="g-upload-sop" class="guide-sec">
        <h4>上传 SOP</h4>
        <p class="guide-hint">
          导入瓶颈包前请核对以下两项，否则备注无法回写、分机种周需求可能对不上RD需求汇总。
        </p>
        <table class="guide-table">
          <thead>
            <tr>
              <th style="width: 8em">项</th>
              <th>要求</th>
            </tr>
          </thead>
          <tbody>
            <tr>
              <td>备注</td>
              <td>
                分机种页签上的<strong>备注 / 下单备注</strong>，请按<strong>投产计划「SHEET 名称」列（C 列）</strong>与导出后的分机种
                <strong>页签名称</strong>一一对应填写后再上传；页签名须与 C 列一致（不要用机种代号或其它别名）。
              </td>
            </tr>
            <tr>
              <td>投产计划首行</td>
              <td>
                周期列区域<strong>第 1 行</strong>（周/月表头上方的分组行）须与<strong>RD需求汇总</strong>一致，按列填写
                <code>瓶颈分配-物料</code> 或 <code>光学投产-DP</code>（与RD需求汇总该列分组名相同）。
                导出后分机种<strong>机型行</strong>周需求 = 本表制程组头该周数量 × 本行用量（不乘超领）；
                <strong>其他机种行</strong>才按 <code>瓶颈分配-物料</code> 去 RD 表 SUMIFS 汇总。
              </td>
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
              <td>版本/描述/L/T：物料 XLOOKUP(料号)；供应商：仅 BOM 机种+料号（不回退物料）</td>
              <td><code class="formula">L5 =LET(cM,BOM!机种,cPn,BOM!料号,cRet,BOM!Suppier,XLOOKUP(1,(机种命中)*(料号),cRet,""))</code></td>
              <td><code class="formula">J5 =XLOOKUP($I$5,物料!…)</code></td>
              <td>BOM+物料</td>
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
              <td>SUM(库存-SZ 块) ÷ SUM(各机种行用量)（超领已在 RD 总需求计过，不重复乘）</td>
              <td><code class="formula">BC5 =IF(SUM($V5:$V7)=0,0,SUM(S5:S9)/SUM($V5:$V7))</code></td>
              <td class="cell-muted">—</td>
              <td>库存</td>
            </tr>
          </tbody>
        </table>
      </section>

      <section id="g-source-match" class="guide-sec">
        <h4>源数据表匹配逻辑</h4>
        <p class="guide-hint">
          集成时各源表怎么对上行、怎么取值。表名优先精确匹配；列名先精确再包含（「料号」禁止子串误伤）。
          <strong>公式版与数值版个别字段不一致</strong>，见各表说明与文末速查。
          制程相关请先看下方「制程端详解」。
        </p>

        <h5 class="guide-subh">⓪ 制程端详解（重要）</h5>
        <p class="guide-hint">
          系统里有两套「制程」概念，不要混用：
        </p>
        <table class="guide-table">
          <thead>
            <tr>
              <th style="width: 7em">概念</th>
              <th>来源</th>
              <th>典型值</th>
              <th>作用</th>
            </tr>
          </thead>
          <tbody>
            <tr>
              <td>计划制程</td>
              <td>投产计划「制程端」列</td>
              <td><code>PCBA</code>、<code>BOSA</code>、<code>COC</code>、<code>CB</code>、<code>OE</code>、<code>Module</code>…</td>
              <td>决定输出表里有哪些<strong>制程组头</strong>；料号块挂在哪个组下</td>
            </tr>
            <tr>
              <td>BOM 制程端<br />/ PCBA料号</td>
              <td>BOM「制程端」或「PCBA料号」列</td>
              <td><code>504-2699</code>、<code>504-xxxx</code>、<code>BOSA</code>…</td>
              <td>决定该 BOM 行<strong>归入哪个计划制程</strong>，以及用量/文本匹配时要不要比制程</td>
            </tr>
          </tbody>
        </table>

        <p class="guide-hint" style="margin-top: 8px"><strong>A. BOM → 计划制程归类</strong>（<code>resolvePlanProcForBom</code>）</p>
        <table class="guide-table">
          <thead>
            <tr>
              <th style="width: 10em">BOM 制程端原值</th>
              <th>归入的计划制程</th>
              <th>说明</th>
            </tr>
          </thead>
          <tbody>
            <tr>
              <td>以 <code>504-</code> 开头<br />（如 <code>504-2699</code>）</td>
              <td><code>PCBA</code></td>
              <td>
                不论后缀是什么，一律归到投产计划的 <strong>PCBA</strong> 组。
                前提：该机种在投产计划里<strong>有 PCBA 行</strong>，否则该 BOM 行不进本机种输出。
              </td>
            </tr>
            <tr>
              <td>非 <code>504-</code><br />（如 <code>BOSA</code>、<code>COC</code>）</td>
              <td>原值本身（去空格）</td>
              <td>
                必须与投产计划该机种的某条「制程端」<strong>忽略大小写全等</strong>，
                才挂到对应组（BOSA 行只进 BOSA 组，不会进 PCBA）。
              </td>
            </tr>
            <tr>
              <td>空</td>
              <td>—</td>
              <td>无法归类，该行不进入料号块</td>
            </tr>
          </tbody>
        </table>

        <p class="guide-hint" style="margin-top: 8px"><strong>B. 在某个计划制程组下，再按 BOM 取数时怎么比特程</strong></p>
        <table class="guide-table">
          <thead>
            <tr>
              <th style="width: 8em">当前计划制程</th>
              <th style="width: 7em">用途</th>
              <th>BOM 制程端条件</th>
            </tr>
          </thead>
          <tbody>
            <tr>
              <td rowspan="3"><code>PCBA</code></td>
              <td>用量（求和）</td>
              <td>
                命中<strong>所有</strong>制程端以 <code>504-</code> 开头的 BOM 行（不同 504-xxx 都加进来），再按料号求和。
                例：同料号在 <code>504-A</code> 与 <code>504-B</code> 各有用量 → 相加。
              </td>
            </tr>
            <tr>
              <td>描述 / DO / 项目代码等</td>
              <td>同样要求 BOM 制程端以 <code>504-</code> 开头；多行取<strong>首条</strong></td>
            </tr>
            <tr>
              <td>供应商</td>
              <td><strong>不比</strong>制程端，只比机种+料号</td>
            </tr>
            <tr>
              <td rowspan="3">非 PCBA<br />（BOSA / COC…）</td>
              <td>用量（数值版）</td>
              <td>
                BOM 制程端须与<strong>当前计划制程全等</strong>（忽略大小写）。
                例：BOSA 组只加 BOM 制程端=<code>BOSA</code> 的行，不会把 CB/COC 混进来。
              </td>
            </tr>
            <tr>
              <td>描述等（公式侧）</td>
              <td>
                公式 <code>bomProcHit</code> 对非 PCBA 当前较松（几乎不比特程）；
                数值版按「制程端全等」。以数值版/用量规则为准更稳。
              </td>
            </tr>
            <tr>
              <td>供应商</td>
              <td>同样<strong>不比</strong>制程端</td>
            </tr>
          </tbody>
        </table>

        <p class="guide-hint" style="margin-top: 8px"><strong>C. 互替合并 vs 计划制程归类（不要混）</strong></p>
        <ul class="guide-list">
          <li>
            <strong>归到哪一组</strong>：看 <code>504-</code> → PCBA，或原值 → BOSA/COC…（见 A）。
          </li>
          <li>
            <strong>同组内谁和谁并成一块</strong>：优先 BOM「组号」；否则要求 BOM 制程端<strong>原值一模一样</strong>
            + 同一 AlternateGroup。注意：两个不同的 <code>504-xxx</code> / <code>504-yyy</code>
            虽然都归 PCBA，但原值不同 → <strong>不会因 ALT 相同就并成一块</strong>（避免不同 PCBA 料号误合并）。
          </li>
        </ul>

        <p class="guide-hint" style="margin-top: 8px"><strong>D. 投产计划怎么找组头行</strong></p>
        <ul class="guide-list">
          <li>键：机种双向包含 + 计划制程端与投产「制程端」列<strong>精确忽略大小写全等</strong> → 取首条。</li>
          <li>例：输出组头标签 <code>PCBA</code> 时，投产须有制程端正好为 <code>PCBA</code> 的行（不是 <code>504-…</code>）。</li>
        </ul>

        <p class="guide-hint" style="margin-top: 8px"><strong>E. 输出制程组顺序</strong></p>
        <ul class="guide-list">
          <li>优先顺序：<code>PCBA</code> → <code>COC</code> → <code>CB</code>（或 CB 前缀）→ <code>OE</code> → <code>BOSA</code> → <code>Module</code> → 其余按名排序。</li>
        </ul>

        <h5 class="guide-subh">① 投产计划</h5>
        <table class="guide-table">
          <thead>
            <tr>
              <th style="width: 6em">项</th>
              <th>规则</th>
            </tr>
          </thead>
          <tbody>
            <tr>
              <td>识别</td>
              <td>Sheet 名精确或含「投产计划」；表头锚点=机种/机型 + 制程端</td>
            </tr>
            <tr>
              <td>匹配键</td>
              <td>
                机种双向包含 + 制程端与计划制程<strong>精确全等</strong>（忽略大小写）→ 取首条。
                详见上方「⓪ 制程端详解 · D」。
              </td>
            </tr>
            <tr>
              <td>周期第 1 行</td>
              <td>
                各周期列上方第 1 行填 <code>瓶颈分配-物料</code> 或 <code>光学投产-DP</code>，与RD需求汇总分组一致（见「上传 SOP」）。
              </td>
            </tr>
            <tr>
              <td>SHEET 名称</td>
              <td>C 列：导出分机种页签名；备注回写按此名称识别 Sheet（见「上传 SOP」）。</td>
            </tr>
            <tr>
              <td>周列</td>
              <td>输出周序与计划表非空周/月头按序对齐；组头周量读该行该列</td>
            </tr>
            <tr>
              <td>输出</td>
              <td>制程组头周投产；料号块 Q 列机种；缺口用计划工厂等</td>
            </tr>
          </tbody>
        </table>

        <h5 class="guide-subh">② BOM清单</h5>
        <p class="guide-hint">
          Sheet 名含 <code>BOM</code>（如「BOM清单」）。不同字段命中条件<strong>目前不完全相同</strong>。
        </p>
        <table class="guide-table">
          <thead>
            <tr>
              <th style="width: 6em">条件</th>
              <th>怎么比</th>
            </tr>
          </thead>
          <tbody>
            <tr>
              <td>料号</td>
              <td>输出料号 = BOM 料号（去空格；数值版忽略大小写）</td>
            </tr>
            <tr>
              <td>机种</td>
              <td>
                精确相等或双向包含（如 <code>2699</code> ↔ <code>504-2699</code>）。任一侧为空 → 不命中。
              </td>
            </tr>
            <tr>
              <td>制程归类</td>
              <td>
                <code>504-*</code> → 计划制程 <code>PCBA</code>；否则 BOM 制程端原值须等于投产某制程。
                取数时 PCBA 组认所有 <code>504-*</code>；非 PCBA 组数值版要求制程端全等。详见「⓪」。
              </td>
            </tr>
            <tr>
              <td>多行命中</td>
              <td>文本列取<strong>首条</strong>；用量对匹配行<strong>求和</strong>（最多约 10 段）</td>
            </tr>
          </tbody>
        </table>
        <table class="guide-table" style="margin-top: 8px">
          <thead>
            <tr>
              <th style="width: 9em">用途</th>
              <th style="width: 3.5em">机种</th>
              <th style="width: 3.5em">料号</th>
              <th>制程</th>
              <th>说明</th>
            </tr>
          </thead>
          <tbody>
            <tr>
              <td>供应商</td>
              <td>✅</td>
              <td>✅</td>
              <td>❌ 不比</td>
              <td>
                只读 BOM <code>Suppier</code>/<code>供应商</code>；
                <strong>不回退</strong>物料主数据。简短 <code>LET+XLOOKUP</code>。
              </td>
            </tr>
            <tr>
              <td>描述 / DO / 项目代码等</td>
              <td>✅</td>
              <td>✅</td>
              <td>见「⓪ · B」</td>
              <td>
                公式版描述：有物料主数据时优先物料 XLOOKUP；无物料表才走 BOM。
                数值版描述：优先 BOM，空再物料。
              </td>
            </tr>
            <tr>
              <td>用量</td>
              <td>✅</td>
              <td>✅</td>
              <td>见「⓪ · B」</td>
              <td>
                PCBA：所有 <code>504-*</code> 行用量相加；非 PCBA（数值）：制程端须与计划制程相同。
                公式走 <code>_L1Meta</code> 匹配行相加。
              </td>
            </tr>
            <tr>
              <td>块合并 / 替代</td>
              <td colspan="3">见「⓪ · C」</td>
              <td>
                优先「组号」；否则制程端<strong>原值一模一样</strong> + AlternateGroup。
                不同 <code>504-xxx</code> 不因同 ALT 合并。互替块用量只计首料号。
              </td>
            </tr>
          </tbody>
        </table>
        <ul class="guide-list">
          <li>同一张 BOM，不同列可能命中不同行（供应商不比制程，用量要比制程）。</li>
          <li>超领已不读 BOM 报废率，改读物料主数据「装配报废率」（仅按料号）。</li>
        </ul>

        <h5 class="guide-subh">③ 物料主数据</h5>
        <table class="guide-table">
          <thead>
            <tr>
              <th style="width: 6em">项</th>
              <th>规则</th>
            </tr>
          </thead>
          <tbody>
            <tr>
              <td>识别</td>
              <td>Sheet 名精确或含「物料」；键列=物料号/料号</td>
            </tr>
            <tr>
              <td>匹配键</td>
              <td>仅<strong>料号</strong>（忽略大小写）；同料号保留<strong>首条</strong>；无机制程条件</td>
            </tr>
            <tr>
              <td>取值</td>
              <td>版本、描述、采购、L/T、品类、MOQ/最小包装、装配报废率（→超领）等</td>
            </tr>
            <tr>
              <td>公式/数值</td>
              <td>均为按料号 XLOOKUP/首条；描述与 BOM 的优先级见上节</td>
            </tr>
          </tbody>
        </table>

        <h5 class="guide-subh">④ 库存数据</h5>
        <table class="guide-table">
          <thead>
            <tr>
              <th style="width: 6em">项</th>
              <th>规则</th>
            </tr>
          </thead>
          <tbody>
            <tr>
              <td>识别</td>
              <td>Sheet 名精确或含「库存」</td>
            </tr>
            <tr>
              <td>匹配键</td>
              <td>料号精确 + 工厂精确 + 线边（RD/MFG，忽略大小写）→ <strong>求和</strong></td>
            </tr>
            <tr>
              <td>RD库存-厂</td>
              <td>
                对应工厂线边=<code>RD</code>；若 BOM「是否DO」=<code>是</code>，再加同厂
                <code>MFG</code>
              </td>
            </tr>
            <tr>
              <td>DO 判定</td>
              <td>
                回查 BOM：PCBA 用机种+料号+<code>504-*</code> 取首条；非 PCBA 用机种+计划制程+料号
              </td>
            </tr>
            <tr>
              <td>未清/OPR 总</td>
              <td>工厂 1000+2000+5000 的 RD（及 DO=是时的 MFG）合计</td>
            </tr>
            <tr>
              <td>特殊</td>
              <td>线边列<strong>保留源表公式</strong>，集成不固化写回</td>
            </tr>
          </tbody>
        </table>

        <h5 class="guide-subh">⑤ RD需求汇总（门户单独上传）</h5>
        <table class="guide-table">
          <thead>
            <tr>
              <th style="width: 6em">项</th>
              <th>规则</th>
            </tr>
          </thead>
          <tbody>
            <tr>
              <td>上传入口</td>
              <td>
                瓶颈源表 Excel <strong>无需</strong> 含「RD总需求」Sheet；请在 PVA 门户
                <strong>「RD需求汇总」</strong> 页上传（Sheet「BOM清单&amp;需求-DP」；第 4 行表头、第 1 行分配类型；
                兼容「RD需求汇总」「需求汇总」）。
              </td>
            </tr>
            <tr>
              <td>导出</td>
              <td>全量导出时由库内 RD 数据生成输出簿「RD总需求」「需求汇总」等，公式仍引用 RD总需求</td>
            </tr>
            <tr>
              <td>其他机种周</td>
              <td>
                料号匹配 + 机种 <strong>≠</strong> 当前机种 → 周列<strong>求和</strong>（数据来自 RD 导入库）
              </td>
            </tr>
            <tr>
              <td>公用/专用</td>
              <td>
                先从 BOM 取项目代码；RD 同料号若存在<strong>不同项目</strong>→「公用」，否则「专用」
              </td>
            </tr>
          </tbody>
        </table>

        <h5 class="guide-subh">⑥ 到料计划</h5>
        <table class="guide-table">
          <thead>
            <tr>
              <th style="width: 6em">项</th>
              <th>规则</th>
            </tr>
          </thead>
          <tbody>
            <tr>
              <td>识别</td>
              <td>优先精确「到料计划」；跳过「到料计划-整/非整」等展开表</td>
            </tr>
            <tr>
              <td>匹配键</td>
              <td>料号精确（表头「料号/物料号/BOM料号/PN」）</td>
            </tr>
            <tr>
              <td>周列</td>
              <td>与输出周头精确优先，否则周头模糊匹配</td>
            </tr>
            <tr>
              <td>公式 vs 数值</td>
              <td>
                <strong>公式</strong>：<code>XLOOKUP(料号→周列)</code> 取<strong>首条</strong>；
                <strong>数值</strong>：同料号各行按周<strong>求和</strong>后再映射
              </td>
            </tr>
            <tr>
              <td>输出</td>
              <td>「到料计划」行各周；参与投产缺口累计</td>
            </tr>
          </tbody>
        </table>

        <h5 class="guide-subh">⑦ 替代组（可选）</h5>
        <table class="guide-table">
          <thead>
            <tr>
              <th style="width: 6em">项</th>
              <th>规则</th>
            </tr>
          </thead>
          <tbody>
            <tr>
              <td>识别</td>
              <td>Sheet 名「替代组」（非必需）</td>
            </tr>
            <tr>
              <td>匹配键</td>
              <td>机种模糊 + 料号 → 映射 AlternateGroup（可补 BOM 空替代）</td>
            </tr>
            <tr>
              <td>BOM 内组号</td>
              <td>
                预处理按 机种 + 制程端原值 + AlternateGroup + Priority 写「组号」；
                同机种同制程同 ALT → 同组
              </td>
            </tr>
            <tr>
              <td>输出影响</td>
              <td>互替料号合成一块；用量只计首料号</td>
            </tr>
          </tbody>
        </table>

        <h5 class="guide-subh">⑧ 公式版 vs 数值版速查</h5>
        <table class="guide-table">
          <thead>
            <tr>
              <th style="width: 7em">项</th>
              <th>公式版</th>
              <th>数值版</th>
            </tr>
          </thead>
          <tbody>
            <tr>
              <td>描述</td>
              <td>优先物料主数据</td>
              <td>优先 BOM，空则物料</td>
            </tr>
            <tr>
              <td>供应商</td>
              <td colspan="2">只读 BOM（机种+料号），不回退物料</td>
            </tr>
            <tr>
              <td>到料</td>
              <td>XLOOKUP 首条</td>
              <td>同 PN 周列求和</td>
            </tr>
            <tr>
              <td>用量</td>
              <td><code>_L1Meta</code> 匹配行相加</td>
              <td><code>sumBomQtyByPlanProc</code></td>
            </tr>
            <tr>
              <td>库存 / 超领 / RD其他</td>
              <td colspan="2">语义对齐；数值版预读索引加速</td>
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
  { id: 'g-upload-sop', label: '上传 SOP' },
  { id: 'g-models', label: '生成哪些机种' },
  { id: 'g-values', label: '生成表怎么取值' },
  { id: 'g-source-match', label: '源表匹配逻辑' }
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

.guide-list {
  margin: 0 0 8px;
  padding-left: 1.25em;
  font-size: 12px;
  line-height: 1.55;
  color: #5c564c;
}

.guide-list li {
  margin: 4px 0;
}

.guide-list code {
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
