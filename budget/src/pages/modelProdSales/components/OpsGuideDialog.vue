<template>
  <el-dialog
    :model-value="modelValue"
    :width="dialogWidthPx"
    align-center
    append-to-body
    destroy-on-close
    class="mps-guide-dialog"
    :class="{ 'is-maximized': isMaximized }"
    modal-class="mps-guide-dialog-modal"
    :z-index="3400"
    :style="dialogCssVars"
    @update:model-value="emit('update:modelValue', $event)"
    @opened="onOpened"
    @closed="onClosed"
  >
    <template #header="{ titleId, titleClass, close }">
      <div class="guide-dialog-header">
        <span :id="titleId" :class="titleClass">机种产销数据表 · 操作说明</span>
        <div class="guide-dialog-header-actions">
          <button type="button" class="guide-size-btn" @click="toggleMaximize">
            {{ isMaximized ? '还原' : '放大' }}
          </button>
          <button type="button" class="guide-size-btn guide-close-btn" aria-label="关闭" @click="close">
            ×
          </button>
        </div>
      </div>
    </template>
    <div class="guide-shell">
      <aside class="guide-sidebar">
        <div class="guide-sidebar-title">目录</div>
        <nav class="guide-toc">
          <template v-for="item in tocItems" :key="item.id || item.label">
            <div v-if="item.type === 'group'" class="guide-toc-group">{{ item.label }}</div>
            <a
              v-else
              href="#"
              class="guide-toc-link"
              :class="{ 'is-active': activeSection === item.id }"
              @click.prevent="scrollTo(item.id)"
            >
              {{ item.label }}
            </a>
          </template>
        </nav>
      </aside>
      <div ref="contentRef" class="guide-content" @scroll.passive="onContentScroll">
        <section id="g-swim" class="guide-sec">
          <h4>泳道图（总览）</h4>
          <p class="guide-lead">
            操作路径与规则逻辑拆成两张竖向泳道图，浏览器新开页查看；点节点看白话详情。细则仍以本说明书表格为准。
          </p>
          <div class="guide-swim-actions">
            <button type="button" class="guide-swim-btn" @click="openSwim('ops')">
              打开 · 操作泳道图
            </button>
            <button type="button" class="guide-swim-btn guide-swim-btn--alt" @click="openSwim('rules')">
              打开 · 规则逻辑泳道图
            </button>
          </div>
          <ul class="guide-list">
            <li><strong>操作泳道图</strong>：点哪里、选哪月、确认 / 汇总 / 生成下月怎么走。</li>
            <li><strong>规则逻辑泳道图</strong>：填写行、厂别公式、BN-DP 标红、Sheet 名与下载文件名。</li>
          </ul>
        </section>

        <section id="g-flow" class="guide-sec">
          <h4>六步总览</h4>
          <p class="guide-lead">
            登录后按左栏六步：公共与项目信息 → 上传填写并生成个人产销表 → 产出区确认（可生成下月）→ 管理用户汇总终表。
            普通用户可走 1～5 步并查看终表历史；汇总执行需「产销汇总（管理）」权限（或全局超管）。
          </p>
          <div class="mps-flowmap" aria-label="机种产销六步流程">
            <div class="mps-flowmap-vtrack">
              <div class="mps-flowmap-node mps-flowmap-node--root">
                <strong>需登录</strong>
              </div>

              <div class="mps-flowmap-arrows" aria-hidden="true">
                <span>↓</span><span>↓</span><span>↓</span>
              </div>

              <div class="mps-flowmap-stage">
                <div class="mps-flowmap-stage-title">一、公共数据</div>
                <div class="mps-flowmap-node mps-flowmap-node--system">
                  <span class="mps-flowmap-idx">1</span>
                  <div>
                    <strong>公共数据</strong>
                    <em>Sheet 须含 PCS_DP_DETAIL</em>
                  </div>
                </div>
              </div>

              <div class="mps-flowmap-arrows" aria-hidden="true">
                <span>↓</span><span>↓</span><span>↓</span>
              </div>

              <div class="mps-flowmap-stage">
                <div class="mps-flowmap-stage-title">二、项目信息区</div>
                <div class="mps-flowmap-node mps-flowmap-node--personal">
                  <div>
                    <strong>项目信息 → 产销填写模板</strong>
                    <em>选月生成填报 Excel</em>
                  </div>
                </div>
              </div>

              <div class="mps-flowmap-arrow-row">
                <div class="mps-flowmap-arrows" aria-hidden="true">
                  <span>↓</span><span>↓</span><span>↓</span>
                </div>
                <span class="mps-flowmap-arrow-tag">上传填写表</span>
              </div>

              <div class="mps-flowmap-node mps-flowmap-node--personal mps-flowmap-node--output">
                <div>
                  <strong>三、生成产销表</strong>
                  <em>公式版 / 数据版 · 弹窗选月</em>
                </div>
              </div>

              <div class="mps-flowmap-arrow-row">
                <div class="mps-flowmap-arrows" aria-hidden="true">
                  <span>↓</span><span>↓</span><span>↓</span>
                </div>
                <span class="mps-flowmap-arrow-tag mps-flowmap-arrow-tag--accent">写入产出</span>
              </div>

              <div class="mps-flowmap-stage mps-flowmap-stage--highlight">
                <div class="mps-flowmap-stage-title">四、产销表存储 · 手改</div>
                <div class="mps-flowmap-join mps-flowmap-join--wide">
                  <div class="mps-flowmap-parallel">
                    <div class="mps-flowmap-join-col">
                      <div class="mps-flowmap-node mps-flowmap-node--output">
                        <div>
                          <strong>直接生成区</strong>
                          <em>公式 / 数据 · 可生成下月</em>
                        </div>
                      </div>
                    </div>
                    <span class="mps-flowmap-parallel-mark" aria-hidden="true">∥</span>
                    <div class="mps-flowmap-join-col">
                      <div class="mps-flowmap-node mps-flowmap-node--output mps-flowmap-node--optional">
                        <span class="mps-flowmap-idx">可选</span>
                        <div>
                          <strong>手改回传</strong>
                          <em>同月标准表头 · 可生成下月</em>
                        </div>
                      </div>
                    </div>
                  </div>
                </div>
              </div>

              <div class="mps-flowmap-arrows" aria-hidden="true">
                <span>↓</span><span>↓</span><span>↓</span>
              </div>

              <div class="mps-flowmap-stage">
                <div class="mps-flowmap-stage-title">五、确认产销表</div>
                <div class="mps-flowmap-node mps-flowmap-node--action">
                  <div>
                    <strong>人 + 月唯一确认</strong>
                    <em>本月仅一份生效；可取消后换表</em>
                  </div>
                </div>
              </div>

              <div class="mps-flowmap-arrows" aria-hidden="true">
                <span>↓</span><span>↓</span><span>↓</span>
              </div>

              <div class="mps-flowmap-stage">
                <div class="mps-flowmap-stage-title">六、产销汇总（管理）</div>
                <div class="mps-flowmap-join mps-flowmap-join--wide">
                  <div class="mps-flowmap-parallel">
                    <div class="mps-flowmap-join-col">
                      <div class="mps-flowmap-node mps-flowmap-node--system">
                        <div>
                          <strong>汇总（带公式）</strong>
                          <em>保留并重写行偏移</em>
                        </div>
                      </div>
                    </div>
                    <span class="mps-flowmap-parallel-mark" aria-hidden="true">∥</span>
                    <div class="mps-flowmap-join-col">
                      <div class="mps-flowmap-node mps-flowmap-node--system">
                        <div>
                          <strong>汇总（纯数据）</strong>
                          <em>按序叠数值，无活公式</em>
                        </div>
                      </div>
                    </div>
                  </div>
                </div>
              </div>

              <div class="mps-flowmap-arrows" aria-hidden="true">
                <span>↓</span><span>↓</span><span>↓</span>
              </div>

              <div class="mps-flowmap-node mps-flowmap-node--primary mps-flowmap-node--system">
                <span class="mps-flowmap-idx">终</span>
                <div>
                  <strong>产销汇总表</strong>
                  <em>产销汇总_{月}.xlsx</em>
                </div>
              </div>
            </div>
          </div>
        </section>

        <section id="g-steps" class="guide-sec">
          <h4>分步操作要点</h4>
          <table class="guide-table guide-table--compact mps-zones-table">
            <thead>
              <tr>
                <th class="col-item">步骤</th>
                <th class="col-logic">做什么</th>
                <th class="col-mw">选月</th>
              </tr>
            </thead>
            <tbody>
              <tr>
                <td class="col-item">一、公共数据</td>
                <td class="col-logic">上传 PCS；文件内须有 Sheet「PCS_DP_DETAIL」（名称包含亦可）。同坑位再传覆盖。登录用户可删。</td>
                <td class="col-mw">否</td>
              </tr>
              <tr>
                <td class="col-item">二、项目信息区</td>
                <td class="col-logic">上传项目信息；弹窗选月生成「产销填写」模板（<code>产销填写_{M月}.xlsx</code>）。与公共 PCS「项目号」匹配则补全字段；匹配不上仍生成整套，弹窗提醒（不阻断）。首行业务分类为「销售预测（需填写厂别）」，括号红字，填写时改成「销售预测（厂别）」：括号内须唯一出现 1000 / 2000 / 5000 / 6000 之一（可夹其他字，如 1000-SZ）。良率和投产厂别都按百分比填，格子显示整数（90%、100%），底层小数有几位就留几位，计算用底层值。Optics / Module 周期为橙色字。本人可删自己的项目信息。填写模板不锁格。</td>
                <td class="col-mw">生成模板时选</td>
              </tr>
              <tr>
                <td class="col-item">三、生成产销表</td>
                <td class="col-logic">上传填写表时取<strong>第一个 Sheet</strong>（不验名），强校验表头与数据行后落成 Sheet「产销数据」。点「公式版 / 数据版」→ 弹窗选目标月并勾选个人填写。生成前校验销售预测括号厂别。写出求值后若「瓶颈投产-物料 &gt; 投产计划-DP」则周列标红并提醒（空/0 按 0；只比已选月及之后周；不中断）。页面此处不必先选月。</td>
                <td class="col-mw">弹窗内选</td>
              </tr>
              <tr>
                <td class="col-item">四、存储 / 手改</td>
                <td class="col-logic">先选目标月：左看直接生成区（公式/数据），右可选手改回传（表头须对应当月）。行内可「确认」「下载」「生成下月」（入库到下一月并切月）。手改上传若 BN&gt;DP 会醒目确认框，可取消或仍上传。</td>
                <td class="col-mw"><strong>必须</strong></td>
              </tr>
              <tr>
                <td class="col-item">五、确认</td>
                <td class="col-logic">本月每人仅一份已确认生效。已确认源禁用「确认」与「删除」；换表或删除源须先「取消确认」。他人已确认时不可再占位。只能确认本人直接生成或手改表。</td>
                <td class="col-mw"><strong>必须</strong></td>
              </tr>
              <tr>
                <td class="col-item">六、汇总</td>
                <td class="col-logic"><strong>仅管理用户</strong>可执行：只勾第五步「已确认」表；下方调合并顺序后选带公式/纯数据。顺序 = 终表纵向叠套顺序。普通用户可看终表历史，不能跑汇总。</td>
                <td class="col-mw"><strong>必须</strong>（与确认同月）</td>
              </tr>
            </tbody>
          </table>
          <p class="guide-note">生成、汇总、生成下月可能较久；请勿对同一操作重复连点。刷新页面不会打断后台「生成下月」任务，稍后刷新列表即可。</p>
        </section>

        <section id="g-sheets" class="guide-sec">
          <h4>产出 Sheet 名</h4>
          <p class="guide-lead">个人产销表 / 汇总终表里的业务 Sheet 以当前名为准；读旧文件时仍兼容历史名。</p>
          <table class="guide-table guide-table--compact">
            <thead>
              <tr>
                <th class="col-item">当前名</th>
                <th class="col-logic">含义</th>
                <th class="col-mw">兼容旧名</th>
              </tr>
            </thead>
            <tbody>
              <tr>
                <td class="col-item">项目</td>
                <td class="col-logic">填写侧项目级数据（销售、瓶颈、良率、周期、投产厂别% 等）。动态表头全是周：左侧历史周（往前一年，默认折叠）+ 近窗周，没有月列。生成后的「项目」只把瓶颈物料当月及之后的周格置灰锁定，其它格子可以填。</td>
                <td class="col-mw">项目汇总</td>
              </tr>
              <tr>
                <td class="col-item">汇总</td>
                <td class="col-logic">项目级加总；销售直链「项目」，其余类 SUM 各厂别表。</td>
                <td class="col-mw">产销汇总</td>
              </tr>
              <tr>
                <td class="col-item">集团汇总</td>
                <td class="col-logic">在汇总每一套上多插「投产-光学差异 / 投产-模块差异」两行。</td>
                <td class="col-mw">—</td>
              </tr>
              <tr>
                <td class="col-item">1000 / 2000 / 5000 / 6000</td>
                <td class="col-logic">四张厂别表每次都生成；没套数据的厂只留表头和顶部 Total。某个项目出现在哪一厂：该厂 Optics 或 Module 投产厂别有数，或销售预测括号厂别命中该厂（比例为空也出这一套）。</td>
                <td class="col-mw">产销1000 等</td>
              </tr>
              <tr>
                <td class="col-item">产销数据</td>
                <td class="col-logic">第三步上传校验后的个人填写落库 Sheet（月集成源）。</td>
                <td class="col-mw">—</td>
              </tr>
            </tbody>
          </table>
        </section>

        <section id="g-roll" class="guide-sec">
          <h4>生成下月 · 历史周</h4>
          <ul class="guide-list">
            <li>第四步直接生成区 / 手改区行内「生成下月」：按表头标签滚动到下一自然月，<strong>入库</strong>到目标月对应分区（不是只下载），成功后切到目标月。</li>
            <li>滚出近窗的月份保留在表头左侧「往前一年」历史周列（按新月版本默认折叠）；近窗平移；新进近窗月列数量 ÷4 拆四周；良率 / 周期 / 厂别比例原样。</li>
            <li>公式按旧列 → 新列重写列引用（含跨表），行号不变。BN-DP 按<strong>目标月</strong>再比对（仅该月及之后周）。</li>
            <li>任务异步：刷新不断；前端一次长请求等待完成，勿轮询。若中断等待，后台仍继续，稍后刷新列表。</li>
          </ul>
        </section>

        <section id="g-rollup" class="guide-sec">
          <h4>两种汇总</h4>
          <table class="guide-table guide-table--compact">
            <thead>
              <tr>
                <th class="col-item">模式</th>
                <th class="col-logic">行为</th>
                <th class="col-mw">适用</th>
              </tr>
            </thead>
            <tbody>
              <tr>
                <td class="col-item">汇总（带公式）</td>
                <td class="col-logic">按勾选顺序纵向叠「项目 / 汇总 / 1000…」。个人表若带公式则保留，并按叠表后的行偏移重写引用（含对「项目」Sheet 的跨表引用；旧名「项目汇总」也会被改写）。</td>
                <td class="col-mw">要在终表里继续改公式、联动计算</td>
              </tr>
              <tr>
                <td class="col-item">汇总（纯数据）</td>
                <td class="col-logic">同样按序叠表，但所有公式格落成数值/文本，不写活公式。</td>
                <td class="col-mw">只要定稿数值、避免公式错位</td>
              </tr>
            </tbody>
          </table>
          <ul class="guide-list">
            <li>第六步是多份已确认表按勾选顺序纵向叠套，不跨文件再按 A–R 合并。同一份表在生成时，A–R 相同的套已经合成一块（见「厂别每一类」）。</li>
            <li>产出名：<code>产销汇总_{M月}.xlsx</code>（如 <code>产销汇总_11月.xlsx</code>）。</li>
            <li>旧文件 Sheet 可能仍叫「项目汇总 / 产销汇总 / 产销1000」，系统读取时与当前名等价。</li>
          </ul>
        </section>

        <section id="g-fill" class="guide-sec">
          <h4>填写表 · 每一业务行</h4>
          <p class="guide-lead">
            第二步模板里，一个项目是连续一组业务行。数量写入周列（表头全是周，没有月列）。项目信息列按这一套<strong>真实纵向合并</strong>，业务分类不合并。
            第三步：生成前校验销售预测厂别（不通过则失败）；写出求值后若「瓶颈投产-物料 &gt; 投产计划-DP」则标红并提醒，不中断。
          </p>
          <table class="guide-table guide-table--compact mps-row-table">
            <thead>
              <tr>
                <th class="col-item">业务行</th>
                <th class="col-src">值从哪来</th>
                <th class="col-formula">生成后谁用、怎么用</th>
                <th class="col-check">校验</th>
              </tr>
            </thead>
            <tbody>
              <tr>
                <td class="col-item">销售预测（需填写厂别）</td>
                <td class="col-src">手填销量。业务分类改成「销售预测（厂别）」：括号里只能出现 1000 / 2000 / 5000 / 6000 中的一个，可以夹别的字（如 1000-SZ）。</td>
                <td class="col-formula">括号命中的厂别表整额引用本行；其它厂写 0。「汇总」Sheet 引用本行全量，不拆厂。投产计划-DP 的销量分子也取本行全量。</td>
                <td class="col-check">仍是「需填写厂别」、括号里一个厂别号都没有、或同时出现两个厂别号：整单失败。</td>
              </tr>
              <tr>
                <td class="col-item">瓶颈物料</td>
                <td class="col-src">生成前在填写模板里可手填，模板不锁格。生成后本行改成公式，只把当月及之后的周格置灰锁定，其它格子可以填；更早的周不锁。</td>
                <td class="col-formula">= SUM(1000 / 2000 / 5000 / 6000 上同一项目的「瓶颈投产-物料」)。模块投入的瓶颈因子读本行，用的是加总之后的数，再乘源周光良率和源周模块比例。</td>
                <td class="col-check">无单独上限。相对「投产计划-DP」的对比见生成后厂别表（空/0 按 0）。</td>
              </tr>
              <tr>
                <td class="col-item">Optics良率<br>Module 良率</td>
                <td class="col-src">手填百分比。填 90% 或 0.9 都可以。格子显示整数（90%），底层小数不限制，公式按底层算。空着按 1（100%）。</td>
                <td class="col-formula">
                  具体取哪一周，见下方「厂别表 · 每一类别」：
                  DP 的光良率取 <strong>DP 结果周</strong>，模良率取 <strong>销售周往前 |模周期|</strong>；
                  模块投入取 <strong>源周</strong> 光良率；模块产出取 <strong>源周</strong> 模良率。
                </td>
                <td class="col-check">参与公式计算；BN-DP 对比时两侧空/0 均按 0。</td>
              </tr>
              <tr>
                <td class="col-item">Optics 周期<br>Module 周期</td>
                <td class="col-src">手填周数。填 4 和 -4 一样，计算时取绝对值。字色为橙色。</td>
                <td class="col-formula">
                  DP 的 lead = |光| + |模|（可再 +1，见厂别表 DP 行）。
                  模块投入用 |光周期| 定源周；模块产出用 |模周期| 定源周；
                  DP 的模良率再按 |模周期| 从销售周往前取。
                </td>
                <td class="col-check">无单独校验。</td>
              </tr>
              <tr>
                <td class="col-item">Optics 投产厂别<br>(1000 / 2000 / 5000 / 6000)</td>
                <td class="col-src">手填百分比。空或「-」按 0%。显式 0% 仍为 0。四张厂别表都会生成；本行有数、或 Module 比例有数、或销售括号命中该厂，这个项目才会出现在对应厂别表（销售括号命中时，比例为空也出这一套）。</td>
                <td class="col-formula">投产计划-DP、瓶颈投产-物料乘本厂这一行。比例取销售源周那一列，不取 DP 结果周那一列。不决定销售预测落哪一厂。</td>
                <td class="col-check">无单独校验。该周比例为空或 0 时，该周 DP / 瓶颈为 0。</td>
              </tr>
              <tr>
                <td class="col-item">Module 投产厂别<br>(1000 / 2000 / 5000 / 6000)</td>
                <td class="col-src">手填百分比。空或「-」按 0%（与光学厂别比例一致）。显式 0% 仍为 0。</td>
                <td class="col-formula">模块投入乘本厂这一行，取的是源周那一列（本格周往前 |光周期|），不是厂别表本列。跨厂比较「光学够不够、模块够不够」时也读源周这一行。</td>
                <td class="col-check">无单独校验。源周这一格为空或 0 时，对应目标周的模块投入为 0。</td>
              </tr>
            </tbody>
          </table>
          <ul class="guide-list">
            <li>量产PC 只是 A–R 身份列之一，不再决定销售预测落厂。</li>
            <li>A–R（部门到 PIC版本，不含业务分类和周月数量）完全相同的多套，生成厂别表时合成一块：身份值每一行都重复；销售、瓶颈等数量公式把各套对应格相加。良率、投产厂别走同一条相加，两套都填了百分比会被加在一起，同一项目不要重复填相同比例。</li>
            <li>5001 只原样挂在终表末尾，不生成厂别表，也不套这些公式。</li>
          </ul>
        </section>

        <section id="g-plant" class="guide-sec">
          <h4>厂别表 · 每一类别</h4>
          <p class="guide-lead">
            Sheet「1000 / 2000 / 5000 / 6000」。每个项目一套 8 行类别。数量源来自 Sheet「项目」（旧名可能仍叫「项目汇总」）。
            <strong>先写周，月 = 该月四周之和。</strong>
            「项目」动态表头全是周，公式直接引对应周。四个厂别 Sheet 都会生成；没数据的厂只留表头。
            公式版厂别表保留活公式，数据版厂别表落成数值。「汇总」「集团汇总」两种版本都保留公式。
          </p>

          <p class="guide-note">
            <strong>怎么读下面这张表：</strong>
            「值从哪来」= 引用 Sheet「项目」的哪一行；
            「周怎么算」= 本格公式；
            「取哪一周」= 销售 / 良率 / 比例各自对齐哪一列（看 DP、投入、产出时最重要）。
          </p>

          <table class="guide-table guide-table--compact mps-row-table mps-plant-cat-table">
            <thead>
              <tr>
                <th class="col-item">类别</th>
                <th class="col-src">值从哪来</th>
                <th class="col-formula">周怎么算 / 取哪一周</th>
                <th class="col-check">校验</th>
              </tr>
            </thead>
            <tbody>
              <tr>
                <td class="col-item">销售预测</td>
                <td class="col-src">「项目」销售预测整额。只有括号厂别 = 本厂才写入，其它厂写 0。不乘光学投产厂别比例，不看量产PC。</td>
                <td class="col-formula">
                  <div>周 = 「项目」同一周销量（同 A–R 多套则相加）。月 = SUM(本月四周)。无周期偏移。</div>
                  <div class="mps-week-align">取周：本格周 = 销售周。</div>
                </td>
                <td class="col-check">生成前校验括号厂别唯一命中。本行不做大小比较。</td>
              </tr>
              <tr>
                <td class="col-item">PMC回复出货</td>
                <td class="col-src">暂不取数。</td>
                <td class="col-formula">不写公式，格子空着。</td>
                <td class="col-check">无。</td>
              </tr>
              <tr>
                <td class="col-item">投产计划-DP</td>
                <td class="col-src">
                  销量取「项目」销售预测<strong>全量</strong>（不是本厂销售行；本厂销售为 0 也不影响）。
                  良率、周期、光学投产厂别比例取「项目」。
                </td>
                <td class="col-formula">
                  <div>
                    周 = ROUND( 销售 ÷ (光学良率 × 模块良率) × 本厂光学投产厂别比例 , 0 )。
                  </div>
                  <div>
                    落位：销售在周 S → 写到本格周 <code>S − lead</code>。
                    <code>lead = |光周期| + |模周期|</code>。
                    同产品至少两个厂，且本厂光学比例有值，并且（模块比例空，或光% &lt; 模%）时 lead 再 +1。
                  </div>
                  <div>
                    多销售周因不同 lead 落入同一格则相加；销量为 0 的源周不占格。算不出显示「-」。月 = SUM(四周)。
                  </div>
                  <div class="mps-week-align">
                    <strong>取周对照（勿一律用销售周）：</strong>
                    <ul>
                      <li>销售 → 销售源周 S</li>
                      <li>光学良率 → <strong>DP 结果周</strong>（本格周），不是销售周</li>
                      <li>模块良率 → <strong>销售周 S 往前 |模周期|</strong></li>
                      <li>光学投产厂别比例 → 销售源周 S</li>
                    </ul>
                  </div>
                </td>
                <td class="col-check">
                  写出求值后：仅周列，且只比对<strong>已选月及之后</strong>；
                  同套若「瓶颈投产-物料 &gt; 投产计划-DP」则两行对应格标红（空/0 按 0），生成结束提醒（不中断）。月列/Total 不比。
                </td>
              </tr>
              <tr>
                <td class="col-item">瓶颈投产-物料</td>
                <td class="col-src">
                  直接填写的数值。生成时按当时「项目」瓶颈 × 本厂 Optics 投产厂别比例落成数，之后可手改。
                  不用周期、不用良率。
                </td>
                <td class="col-formula">
                  <div>周、月都是数值，不是公式。月 = 生成时该月四周之和。</div>
                  <div class="mps-week-align">取周：与销售同一周，不前移。</div>
                </td>
                <td class="col-check">写出求值后与「投产计划-DP」同列比较：若更大则两行对应格标红，生成结束提醒。</td>
              </tr>
              <tr>
                <td class="col-item">瓶颈投产-光学产能</td>
                <td class="col-src">不取数。</td>
                <td class="col-formula">周、月都写「-」。</td>
                <td class="col-check">无。集团汇总用本行做减法，空值按 0。</td>
              </tr>
              <tr>
                <td class="col-item">模块投入</td>
                <td class="col-src">
                  「项目」瓶颈物料、Optics良率、本厂 Module 投产厂别比例。
                  不读本表「瓶颈投产-物料」行。
                </td>
                <td class="col-formula">
                  <div>
                    周 = <strong>源周</strong>瓶颈 × <strong>源周</strong>光学良率 × <strong>源周</strong>模块厂别比例。
                  </div>
                  <div>
                    源周 = 本格周往前 |Optics 周期|。
                    模块比例空 /「-」按 0%。
                    同一项目有两个及以上厂别时：若有的厂光学够、有的厂模块不够，不够的厂可从当周挪到下一周（只判一次；最后一周无法后移则不挪）。
                    月 = SUM(四周)。
                  </div>
                  <div class="mps-week-align">
                    <strong>取周：瓶颈、光良率、模块厂别比例三者都用同一个源周。</strong>
                  </div>
                </td>
                <td class="col-check">无单独门槛。</td>
              </tr>
              <tr>
                <td class="col-item">模块-产能</td>
                <td class="col-src">不取数。</td>
                <td class="col-formula">周、月都写「-」。</td>
                <td class="col-check">无。集团汇总用本行做减法，空值按 0。</td>
              </tr>
              <tr>
                <td class="col-item">模块产出</td>
                <td class="col-src">本表「模块投入」× 「项目」Module 良率。</td>
                <td class="col-formula">
                  <div>
                    周 = <strong>源周</strong>模块投入 × <strong>源周</strong>Module良率。
                  </div>
                  <div>
                    源周 = 本格周往前 |Module 周期|。月 = SUM(四周)。
                  </div>
                  <div class="mps-week-align">
                    <strong>取周：模块投入与 Module良率必须同一源周</strong>（不是随便取一行模良率）。
                  </div>
                </td>
                <td class="col-check">无。</td>
              </tr>
            </tbody>
          </table>

          <h5 class="guide-subh">三类取周对照（速查）</h5>
          <table class="guide-table guide-table--compact mps-week-ref-table">
            <thead>
              <tr>
                <th>本格类别</th>
                <th>销售 / 物料</th>
                <th>光学良率</th>
                <th>模块良率</th>
                <th>厂别比例</th>
              </tr>
            </thead>
            <tbody>
              <tr>
                <td>投产计划-DP</td>
                <td>销售源周 S</td>
                <td><strong>DP 结果周</strong></td>
                <td><strong>S 往前 |模周期|</strong></td>
                <td>销售源周 S（光学%）</td>
              </tr>
              <tr>
                <td>模块投入</td>
                <td>源周瓶颈</td>
                <td>源周</td>
                <td>—</td>
                <td>源周（模块%）</td>
              </tr>
              <tr>
                <td>模块产出</td>
                <td>源周模块投入</td>
                <td>—</td>
                <td>源周</td>
                <td>—</td>
              </tr>
            </tbody>
          </table>
          <p class="guide-note">
            表头下的 Total 区：部门列纵向合并；部门右侧到类别前整块合并，显示 Total-厂别。
            类别右侧每个周/月 = SUMIF(本表类别列, 当前类别, 该列数据区)，把所有项目套的同一类别加总。
          </p>
        </section>

        <section id="g-sumrows" class="guide-sec">
          <h4>汇总 / 集团汇总 · 每一类别</h4>
          <p class="guide-lead">「汇总」是项目级。「集团汇总」在汇总每一套上多插两行差异。公式版和数据版都保留这些公式。手改厂别表后，汇总里的 SUM、集团差异行会跟着变。</p>
          <table class="guide-table guide-table--compact mps-row-table">
            <thead>
              <tr>
                <th class="col-item">类别</th>
                <th class="col-src">值从哪来</th>
                <th class="col-formula">公式</th>
                <th class="col-check">校验</th>
              </tr>
            </thead>
            <tbody>
              <tr>
                <td class="col-item">汇总 · 销售预测</td>
                <td class="col-src">「项目」销售预测全量，不按厂别拆开，也不把各厂销售加总（其它厂常为 0）。</td>
                <td class="col-formula">周直链「项目」对应周。月 = SUM(四周)。</td>
                <td class="col-check">同填写行的厂别括号校验；本行不做大小比较。</td>
              </tr>
              <tr>
                <td class="col-item">汇总 · 其余七类</td>
                <td class="col-src">各厂别表同一项目、同一类别、同一格。</td>
                <td class="col-formula">周/月 = SUM(1000、2000、5000、6000 中实际生成的厂别表)。厂别格是空或「-」时按 0 再加，避免 #VALUE!；全 0 显示「-」。PMC、光学产能、模块产能在厂别表是空或「-」，加总公式仍在，结果为「-」。</td>
                <td class="col-check">无额外校验。投产计划-DP、瓶颈在厂别表写出求值后比较。</td>
              </tr>
              <tr>
                <td class="col-item">集团 · 投产-光学差异</td>
                <td class="col-src">插在「瓶颈投产-光学产能」和「模块投入」之间。</td>
                <td class="col-formula">= 瓶颈投产-光学产能 − 瓶颈投产-物料。空或「-」先按 0：IFERROR(产能格×1, 0) − IFERROR(物料格×1, 0)。正数=产能富余，负数=产能不足。</td>
                <td class="col-check">无。</td>
              </tr>
              <tr>
                <td class="col-item">集团 · 投产-模块差异</td>
                <td class="col-src">插在「模块-产能」和「模块产出」之间。</td>
                <td class="col-formula">= 模块-产能 − 模块投入。空或「-」同样按 0 相减。正数=产能富余，负数=产能不足。</td>
                <td class="col-check">无。</td>
              </tr>
            </tbody>
          </table>
          <p class="guide-note">集团汇总顶部 Total 同样插入这两行差异，算法与数据区相同。项目信息列按套纵向合并。</p>
        </section>

        <section id="g-names" class="guide-sec">
          <h4>下载文件名</h4>
          <p class="guide-lead">
            <code>{M月}</code> = 该表所属自然月（如 <code>11月</code>），不含年份。上传源再下载一般保留原名。
          </p>
          <table class="guide-table guide-table--compact">
            <thead>
              <tr>
                <th class="col-item">区域</th>
                <th class="col-logic">规则</th>
              </tr>
            </thead>
            <tbody>
              <tr>
                <td class="col-item">公共 · 空模板</td>
                <td class="col-logic"><code>PCS_DP_DETAIL填写模板.xlsx</code>（或对应坑位名 +「填写模板.xlsx」）</td>
              </tr>
              <tr>
                <td class="col-item">项目信息 · 空模板</td>
                <td class="col-logic"><code>空模板.xlsx</code></td>
              </tr>
              <tr>
                <td class="col-item">项目信息 → 产销填写</td>
                <td class="col-logic"><code>产销填写_{M月}.xlsx</code></td>
              </tr>
              <tr>
                <td class="col-item">直接生成区 · 公式版</td>
                <td class="col-logic"><code>产销_公式_{M月}.xlsx</code></td>
              </tr>
              <tr>
                <td class="col-item">直接生成区 · 数据版</td>
                <td class="col-logic"><code>产销_数据_{M月}.xlsx</code></td>
              </tr>
              <tr>
                <td class="col-item">第五步确认</td>
                <td class="col-logic">与第四步同名（沿用已落库的公式/数据文件名）</td>
              </tr>
              <tr>
                <td class="col-item">第六步 · 系统汇总</td>
                <td class="col-logic"><code>产销汇总_{M月}.xlsx</code></td>
              </tr>
              <tr>
                <td class="col-item">生成下月</td>
                <td class="col-logic">入库到下一月后，按目标月重命名为对应的公式/数据（或手改保留上传名）</td>
              </tr>
            </tbody>
          </table>
        </section>
      </div>
    </div>
    <div
      v-show="!isMaximized"
      class="guide-resize-handle"
      title="拖拽调整大小"
      @mousedown.prevent="startResize"
    />
    <template #footer>
      <el-button type="primary" @click="emit('update:modelValue', false)">知道了</el-button>
    </template>
  </el-dialog>
</template>

<script setup>
import { computed, nextTick, onBeforeUnmount, onMounted, ref, watch } from 'vue'

const props = defineProps({
  modelValue: { type: Boolean, default: false },
  section: { type: String, default: '' },
  /** 独立路由页：默认打开并尽量铺满视口 */
  standalone: { type: Boolean, default: false }
})
const emit = defineEmits(['update:modelValue'])

const MIN_W = 720
const MIN_H = 420

function defaultSize() {
  const vw = typeof window !== 'undefined' ? window.innerWidth : 1366
  const vh = typeof window !== 'undefined' ? window.innerHeight : 768
  return {
    w: Math.round(Math.min(Math.max(vw * 0.92, 980), vw * 0.96)),
    h: Math.round(Math.min(Math.max(vh * 0.88, 640), vh * 0.94))
  }
}

const size = ref(defaultSize())
const isMaximized = ref(false)
const savedBeforeMax = ref(null)
const dialogWidthPx = computed(() => `${size.value.w}px`)
const dialogCssVars = computed(() => ({
  '--mps-guide-w': `${size.value.w}px`,
  '--mps-guide-h': `${size.value.h}px`
}))

let resizeState = null

function clampSize(w, h) {
  const vw = window.innerWidth
  const vh = window.innerHeight
  return {
    w: Math.round(Math.min(Math.max(w, MIN_W), vw * 0.98)),
    h: Math.round(Math.min(Math.max(h, MIN_H), vh * 0.98))
  }
}

function toggleMaximize() {
  if (isMaximized.value) {
    size.value = savedBeforeMax.value || defaultSize()
    savedBeforeMax.value = null
    isMaximized.value = false
    return
  }
  savedBeforeMax.value = { ...size.value }
  size.value = clampSize(window.innerWidth * 0.98, window.innerHeight * 0.96)
  isMaximized.value = true
}

function startResize(e) {
  if (isMaximized.value) return
  resizeState = {
    startX: e.clientX,
    startY: e.clientY,
    startW: size.value.w,
    startH: size.value.h
  }
  window.addEventListener('mousemove', onResizeMove)
  window.addEventListener('mouseup', stopResize)
  document.body.style.cursor = 'nwse-resize'
  document.body.style.userSelect = 'none'
}

function onResizeMove(e) {
  if (!resizeState) return
  size.value = clampSize(
    resizeState.startW + (e.clientX - resizeState.startX),
    resizeState.startH + (e.clientY - resizeState.startY)
  )
}

function stopResize() {
  resizeState = null
  window.removeEventListener('mousemove', onResizeMove)
  window.removeEventListener('mouseup', stopResize)
  document.body.style.cursor = ''
  document.body.style.userSelect = ''
}

const tocItems = [
  { id: 'g-swim', label: '泳道图' },
  { id: 'g-flow', label: '六步总览' },
  { id: 'g-steps', label: '分步要点' },
  { id: 'g-sheets', label: '产出 Sheet' },
  { id: 'g-roll', label: '生成下月' },
  { id: 'g-rollup', label: '两种汇总' },
  { id: 'g-fill', label: '填写每一行' },
  { id: 'g-plant', label: '厂别每一类' },
  { id: 'g-sumrows', label: '汇总每一类' },
  { id: 'g-names', label: '下载文件名' }
]

function openSwim(kind) {
  // public/docs 构建后在 dist 根下 /docs/，勿拼 BASE_URL（生产常为 /budget/，会变成 /budget/docs/ 404）
  const file = kind === 'rules'
    ? '/docs/model-prod-sales-rules-swim-mindmap.html'
    : '/docs/model-prod-sales-ops-swim-mindmap.html'
  window.open(file, '_blank', 'noopener,noreferrer')
}

const contentRef = ref(null)
const activeSection = ref('g-swim')

function scrollTo(id) {
  const root = contentRef.value
  const targetId = resolveGuideSectionId(id)
  if (!root || !targetId) return
  const el = root.querySelector(`#${CSS.escape(targetId)}`)
  if (!el) return
  activeSection.value = targetId
  // 只滚正文区，避免 scrollIntoView 把整页/弹窗顶飞
  root.scrollTop = Math.max(0, el.offsetTop - 4)
}

/** 兼容旧锚点：g-map / g-zones / g-plant-logic / g-download */
function resolveGuideSectionId(id) {
  if (!id) return 'g-swim'
  if (id === 'g-map') return 'g-flow'
  if (id === 'g-zones') return 'g-steps'
  if (id === 'g-plant-logic') return 'g-plant'
  if (id === 'g-download') return 'g-names'
  if (id === 'g-bn-dp') return 'g-plant'
  return id
}

function syncActiveSection() {
  const root = contentRef.value
  if (!root) return
  const sections = tocItems
    .filter(item => item.id)
    .map(item => ({ id: item.id, el: root.querySelector(`#${CSS.escape(item.id)}`) }))
    .filter(x => x.el)
  const top = root.scrollTop + 12
  let current = sections[0]?.id || 'g-flow'
  for (const sec of sections) {
    if (sec.el.offsetTop <= top) current = sec.id
  }
  activeSection.value = current
}

function onContentScroll() {
  syncActiveSection()
}

async function onOpened() {
  if (props.standalone) {
    isMaximized.value = true
    size.value = clampSize(window.innerWidth * 0.98, window.innerHeight * 0.96)
  } else if (!isMaximized.value) {
    size.value = defaultSize()
  }
  await nextTick()
  if (props.section) {
    scrollTo(props.section)
  } else {
    syncActiveSection()
  }
}

onMounted(() => {
  if (props.standalone && !props.modelValue) {
    emit('update:modelValue', true)
  }
})

function onClosed() {
  stopResize()
  isMaximized.value = false
  savedBeforeMax.value = null
}

watch(
  () => props.section,
  (id) => {
    if (props.modelValue && id) {
      nextTick(() => scrollTo(id))
    }
  }
)

onBeforeUnmount(() => {
  stopResize()
})
</script>

<style scoped>
.guide-dialog-header {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 12px;
  width: 100%;
  padding-right: 4px;
}

.guide-dialog-header-actions {
  display: flex;
  align-items: center;
  gap: 4px;
  flex-shrink: 0;
}

.guide-size-btn {
  border: 0;
  background: transparent;
  color: #6b4f2e;
  font-size: 13px;
  padding: 4px 8px;
  border-radius: 6px;
  cursor: pointer;
  line-height: 1.2;
}

.guide-size-btn:hover {
  background: rgba(184, 149, 106, 0.16);
}

.guide-close-btn {
  font-size: 18px;
  width: 28px;
  padding: 2px 0;
  color: #8a8276;
}

.guide-resize-handle {
  position: absolute;
  right: 2px;
  bottom: 2px;
  width: 16px;
  height: 16px;
  cursor: nwse-resize;
  z-index: 2;
  background:
    linear-gradient(135deg, transparent 0 45%, #c4b5a0 45% 55%, transparent 55%) 0 0 / 100% 100%,
    linear-gradient(135deg, transparent 0 62%, #c4b5a0 62% 72%, transparent 72%) 0 0 / 100% 100%,
    linear-gradient(135deg, transparent 0 78%, #c4b5a0 78% 88%, transparent 88%) 0 0 / 100% 100%;
}

.guide-shell {
  display: grid;
  grid-template-columns: 148px 1fr;
  gap: 20px;
  flex: 1 1 auto;
  min-height: 0;
  height: 100%;
  overflow: hidden;
}

.guide-sidebar {
  min-height: 0;
  overflow: auto;
  border-right: 1px solid var(--el-border-color-lighter, #ebeef5);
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

.guide-toc-group {
  margin: 10px 0 2px;
  padding: 0 8px;
  font-size: 11px;
  font-weight: 600;
  color: #9a9286;
  letter-spacing: 0.04em;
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
  margin-bottom: 22px;
}

.guide-sec h4 {
  margin: 0 0 10px;
  font-size: 15px;
  color: #2c2820;
}

.guide-swim-actions {
  display: flex;
  flex-wrap: wrap;
  gap: 10px;
  margin: 0 0 12px;
}

.guide-swim-btn {
  border: 1px solid #c4b5a0;
  background: #fffaf3;
  color: #6b4f2e;
  font-size: 13px;
  padding: 8px 14px;
  border-radius: 8px;
  cursor: pointer;
  line-height: 1.3;
}

.guide-swim-btn:hover {
  background: rgba(184, 149, 106, 0.18);
}

.guide-swim-btn--alt {
  background: #f4f7fb;
  border-color: #b8cce4;
  color: #2c4a6e;
}

.guide-swim-btn--alt:hover {
  background: #e8f1fc;
}

.mps-zones-flow,
.mps-flowmap {
  --flow-surface: #f4f7fb;
  --flow-surface-border: #d8e1ec;
  --flow-zone-bg: #ffffff;
  --flow-zone-border: #d0dae6;
  --flow-zone-personal-bg: #f8fbff;
  --flow-zone-personal-border: #b8cce4;
  --flow-node-bg: #ffffff;
  --flow-node-border: #d0dae6;
  --flow-accent-bg: #eef4fc;
  --flow-accent-border: #8eb3e8;
  --flow-accent-text: #2c4a6e;
  --flow-head-text: #334155;
  --flow-text: #1e293b;
  --flow-muted: #64748b;
  --flow-arrow: #5b7c99;
}

.mps-zones-flow {
  display: flex;
  flex-direction: column;
  align-items: center;
  gap: 6px;
  margin: 0 0 14px;
  padding: 14px 12px;
  border-radius: 10px;
  border: 1px solid var(--flow-surface-border);
  background: var(--flow-surface);
}

.mps-zones-zone {
  width: 100%;
  max-width: 440px;
  padding: 10px 12px 12px;
  border-radius: 8px;
  border: 1px dashed var(--flow-zone-border);
  background: var(--flow-zone-bg);
  box-sizing: border-box;
}

.mps-zones-zone--personal {
  max-width: 480px;
  border-color: var(--flow-zone-personal-border);
  border-style: solid;
  background: var(--flow-zone-personal-bg);
}

.mps-zones-zone-head {
  margin-bottom: 8px;
  font-size: 12px;
  font-weight: 700;
  letter-spacing: 0.03em;
  color: var(--flow-head-text);
}

.mps-zones-chain {
  display: flex;
  flex-direction: column;
  align-items: center;
  gap: 6px;
}

.mps-zones-node {
  width: 100%;
  padding: 8px 12px;
  border-radius: 8px;
  border: 1px solid var(--flow-node-border);
  background: var(--flow-node-bg);
  font-size: 12px;
  line-height: 1.45;
  color: var(--flow-text);
  text-align: center;
  box-sizing: border-box;
}

.mps-zones-node--accent {
  border-color: var(--flow-accent-border);
  background: var(--flow-accent-bg);
  font-weight: 650;
  color: var(--flow-accent-text);
}

.mps-zones-node--sub {
  flex: 1 1 140px;
  min-width: 120px;
  font-size: 11px;
  padding: 7px 10px;
}

.mps-zones-node--optional {
  border-style: dashed;
  color: var(--flow-muted);
}

.mps-zones-split {
  display: flex;
  flex-wrap: wrap;
  align-items: stretch;
  justify-content: center;
  gap: 8px;
  width: 100%;
}

.mps-zones-split-mark {
  align-self: center;
  color: var(--flow-arrow);
  font-size: 14px;
  font-weight: 650;
}

.mps-zones-arrow,
.mps-zones-arrow-inline {
  color: var(--flow-arrow);
  font-size: 14px;
  line-height: 1;
  font-weight: 650;
}

.mps-zones-arrow-inline {
  padding: 2px 0;
}

.mps-zones-table {
  margin-bottom: 14px;
}

.mps-zones-table .col-mw {
  width: 28%;
  min-width: 108px;
}

.mps-flowmap {
  margin: 0 0 14px;
  padding: 14px 12px 12px;
  border-radius: 10px;
  border: 1px solid var(--flow-surface-border);
  background: var(--flow-surface);
}

.mps-flowmap-vtrack {
  display: flex;
  flex-direction: column;
  align-items: center;
  gap: 0;
}

.mps-flowmap-stage {
  display: flex;
  flex-direction: column;
  align-items: center;
  gap: 8px;
  width: 100%;
  max-width: 420px;
  padding: 10px 12px;
  border-radius: 8px;
  border: 1px dashed var(--flow-zone-border);
  background: var(--flow-zone-bg);
  box-sizing: border-box;
}

.mps-flowmap-stage-title {
  font-size: 11px;
  letter-spacing: 0.04em;
  color: var(--flow-muted);
}

.mps-flowmap-stage--highlight {
  max-width: 480px;
  padding: 12px 14px 10px;
  border: 2px solid var(--flow-accent-border);
  border-style: solid;
  background: linear-gradient(180deg, #f5f9ff 0%, #eaf1fb 100%);
  box-shadow: 0 2px 8px rgba(59, 99, 149, 0.08);
}

.mps-flowmap-stage--highlight .mps-flowmap-stage-title {
  font-size: 12px;
  font-weight: 700;
  color: var(--flow-accent-text);
}

.mps-flowmap-join--wide {
  max-width: 100%;
  width: 100%;
}

.mps-flowmap-hint {
  margin: 6px 0 0;
  font-size: 11px;
  line-height: 1.45;
  color: var(--flow-muted);
  text-align: center;
}

.mps-flowmap-parallel {
  display: flex;
  flex-wrap: wrap;
  align-items: stretch;
  justify-content: center;
  gap: 8px;
  width: 100%;
}

.mps-flowmap-parallel-mark {
  align-self: center;
  color: var(--flow-arrow);
  font-size: 14px;
  font-weight: 650;
  line-height: 1;
}

.mps-flowmap-series-branch {
  display: flex;
  flex-wrap: wrap;
  align-items: flex-start;
  justify-content: center;
  gap: 8px;
}

.mps-flowmap-join {
  display: flex;
  flex-direction: column;
  align-items: center;
  gap: 0;
  width: 100%;
  max-width: 420px;
}

.mps-flowmap-join-col {
  display: flex;
  flex-direction: column;
  align-items: center;
  min-width: 140px;
}

.mps-flowmap-branch {
  display: flex;
  align-items: center;
  gap: 6px;
}

.mps-flowmap-branch--stack {
  align-items: flex-start;
}

.mps-flowmap-branch-mark {
  color: var(--flow-arrow);
  font-size: 14px;
  line-height: 1;
  margin-top: 12px;
}

.mps-flowmap-optional-stack {
  display: flex;
  flex-direction: column;
  align-items: center;
  gap: 0;
}

.mps-flowmap-arrows--short {
  margin: 2px 0;
}

.mps-flowmap-arrows--short span {
  height: 12px;
}

.mps-flowmap-node--action {
  justify-content: center;
  align-items: center;
  min-width: 88px;
  max-width: none;
  padding: 8px 16px;
  border-color: #8eb3e8;
  background: #e8f1fc;
}

.mps-flowmap-node--action strong {
  font-size: 13px;
  color: var(--flow-accent-text);
}

.mps-flowmap-node {
  display: flex;
  gap: 8px;
  align-items: flex-start;
  min-width: 140px;
  max-width: 200px;
  padding: 8px 10px;
  border-radius: 8px;
  border: 1px solid var(--flow-node-border);
  background: var(--flow-node-bg);
  box-sizing: border-box;
}

.mps-flowmap-node strong {
  display: block;
  font-size: 13px;
  font-weight: 650;
  color: var(--flow-text);
  line-height: 1.3;
}

.mps-flowmap-node em {
  display: block;
  margin-top: 2px;
  font-style: normal;
  font-size: 11px;
  color: var(--flow-muted);
  line-height: 1.35;
}

.mps-flowmap-idx {
  flex: 0 0 auto;
  min-width: 28px;
  height: 20px;
  padding: 0 6px;
  border-radius: 999px;
  display: inline-flex;
  align-items: center;
  justify-content: center;
  font-size: 11px;
  font-weight: 650;
  color: #475569;
  background: #e8eef5;
}

.mps-flowmap-node--root {
  justify-content: center;
  align-items: center;
  min-width: 120px;
  max-width: none;
  padding: 8px 18px;
  border-radius: 999px;
  border-color: #94a3b8;
  background: linear-gradient(180deg, #f8fafc 0%, #e8eef5 100%);
}

.mps-flowmap-node--root strong {
  color: var(--flow-head-text);
  font-size: 13px;
}

.mps-flowmap-node--output {
  border-color: var(--flow-accent-border);
  background: var(--flow-accent-bg);
  min-width: 150px;
  max-width: 220px;
  box-shadow: 0 1px 4px rgba(59, 99, 149, 0.06);
}

.mps-flowmap-node--output strong {
  color: var(--flow-accent-text);
}

.mps-flowmap-arrow-tag--accent {
  border-color: #8eb3e8;
  border-style: solid;
  background: #e8f1fc;
  color: var(--flow-accent-text);
  font-size: 12px;
  padding: 3px 10px;
}

.mps-flowmap-node--personal {
  border-color: #b8cce4;
  background: linear-gradient(180deg, #ffffff 0%, #f5f9ff 100%);
}

.mps-flowmap-node--personal .mps-flowmap-idx {
  color: #3d5a80;
  background: #dce8f8;
}

.mps-flowmap-node--manual {
  border-color: #b8cce4;
  background: linear-gradient(180deg, #ffffff 0%, #f5f9ff 100%);
}

.mps-flowmap-node--manual .mps-flowmap-idx {
  color: #3d5a80;
  background: #dce8f8;
}

.mps-flowmap-node--system {
  border-color: #d5dde8;
  background: linear-gradient(180deg, #fbfcfe 0%, #f0f4f9 100%);
}

.mps-flowmap-node--system .mps-flowmap-idx {
  color: #4a5568;
  background: rgba(100, 116, 139, 0.15);
}

.mps-flowmap-node--accent {
  border-color: #8eb3e8;
  background: #eef4fc;
}

.mps-flowmap-node--primary {
  border-color: #6b9fd4;
  background: linear-gradient(180deg, #e8f1fc 0%, #dce8f8 100%);
}

.mps-flowmap-node--primary .mps-flowmap-idx {
  color: #f8fafc;
  background: #4a6fa5;
}

.mps-flowmap-node--optional {
  border-style: dashed;
  border-color: #94a3b8;
  background: #f8fafc;
}

.mps-flowmap-arrows {
  display: flex;
  flex-direction: column;
  align-items: center;
  justify-content: center;
  gap: 0;
  margin: 6px 0;
  color: var(--flow-arrow);
  font-size: 15px;
  line-height: 1.05;
  letter-spacing: 0;
}

.mps-flowmap-arrows span {
  display: block;
  height: 14px;
}

.mps-flowmap-arrow-row {
  display: flex;
  align-items: center;
  justify-content: center;
  gap: 8px;
  margin: 6px 0;
}

.mps-flowmap-arrow-row .mps-flowmap-arrows {
  margin: 0;
}

.mps-flowmap-arrow-tag {
  padding: 2px 8px;
  border-radius: 999px;
  border: 1px dashed #94a3b8;
  background: #f1f5f9;
  font-size: 11px;
  font-weight: 650;
  color: #475569;
  line-height: 1.4;
  white-space: nowrap;
}

@media (max-width: 560px) {
  .mps-flowmap-parallel-mark {
    display: none;
  }

  .mps-flowmap-series-branch,
  .mps-flowmap-join .mps-flowmap-parallel {
    flex-direction: column;
    align-items: stretch;
  }

  .mps-flowmap-join-col {
    width: 100%;
  }

  .mps-flowmap-branch {
    flex-direction: column;
  }

  .mps-flowmap-node {
    max-width: none;
    width: 100%;
  }

  .mps-flowmap-join {
    max-width: none;
  }
}

.guide-subh {
  margin: 14px 0 8px;
  font-size: 13px;
  font-weight: 600;
  color: #3d3830;
}

.guide-lead {
  margin: 0 0 10px;
  font-size: 13px;
  line-height: 1.6;
  color: #5c564c;
}

.guide-note {
  margin: 10px 0 0;
  font-size: 12px;
  line-height: 1.55;
  color: #8a8276;
}

.guide-list {
  margin: 10px 0 0;
  padding-left: 18px;
  font-size: 13px;
  line-height: 1.7;
  color: #5c564c;
}

.guide-ul {
  margin: 0;
  padding-left: 18px;
  font-size: 13px;
  line-height: 1.7;
  color: #5c564c;
}

.guide-ul.tight {
  margin-top: 8px;
  margin-bottom: 0;
  padding-left: 18px;
  font-size: 13px;
  line-height: 1.65;
  color: #6b6458;
}

.guide-table {
  width: 100%;
  border-collapse: separate;
  border-spacing: 0;
  font-size: 13px;
  color: #5c564c;
  table-layout: fixed;
}

.guide-table th,
.guide-table td {
  border: 1px solid rgba(184, 149, 106, 0.32);
  padding: 14px 16px;
  vertical-align: top;
  text-align: left;
}

.guide-table thead th {
  background: rgba(184, 149, 106, 0.14);
  color: #6b4f2e;
  font-weight: 600;
  font-size: 13px;
  padding: 12px 16px;
}

.guide-table tbody tr + tr td {
  border-top: none;
}

.guide-table tbody tr:nth-child(even) td {
  background: rgba(248, 244, 236, 0.45);
}

.guide-table .col-item {
  width: 8.2em;
  white-space: normal;
  font-weight: 600;
  color: #2c2820;
  background: rgba(248, 244, 236, 0.85);
  line-height: 1.45;
}

.guide-table .col-logic {
  width: 40%;
}

.guide-table .col-mw {
  width: auto;
  color: #5c564c;
  font-size: 12px;
  line-height: 1.5;
  vertical-align: top;
}

.guide-formula {
  font-size: 14px;
  line-height: 1.55;
  color: #2c2820;
  font-weight: 600;
  letter-spacing: 0.01em;
}

.guide-table--compact .col-item {
  width: 7em;
}

.guide-table.mps-row-table .col-item {
  width: 8.6em;
}

.guide-table.mps-row-table .col-src {
  width: 24%;
}

.guide-table.mps-row-table .col-formula {
  width: 38%;
  color: #2c2820;
  line-height: 1.55;
}

.guide-table.mps-row-table .col-check {
  width: auto;
  font-size: 12px;
  line-height: 1.55;
  color: #5c564c;
}

.mps-plant-cat-table .col-formula > div + div {
  margin-top: 6px;
}

.mps-week-align {
  margin-top: 6px;
  padding: 6px 8px;
  border-radius: 6px;
  background: #fff8e8;
  border: 1px solid #f0c36d;
  color: #6b4e16;
  font-size: 12px;
  line-height: 1.55;
}

.mps-week-align ul {
  margin: 4px 0 0;
  padding-left: 18px;
}

.mps-week-align li {
  margin: 2px 0;
}

.mps-week-ref-table th,
.mps-week-ref-table td {
  text-align: center;
  vertical-align: middle;
}

.mps-week-ref-table td:first-child,
.mps-week-ref-table th:first-child {
  text-align: left;
  font-weight: 600;
}

.guide-content code {
  font-family: ui-monospace, SFMono-Regular, Menlo, Consolas, monospace;
  font-size: 12px;
  color: #6b4f2e;
  background: rgba(184, 149, 106, 0.12);
  padding: 1px 5px;
  border-radius: 4px;
}

.flow-row {
  display: flex;
  flex-wrap: wrap;
  gap: 6px;
  align-items: center;
}

.flow-node {
  padding: 6px 10px;
  border-radius: 8px;
  background: rgba(184, 149, 106, 0.12);
  font-size: 12px;
  color: #5c564c;
}

.flow-arrow {
  color: #b8956a;
  font-size: 12px;
}

.flow-col.compact {
  display: flex;
  flex-direction: column;
  gap: 8px;
}

.flow-step {
  display: flex;
  gap: 8px;
  align-items: flex-start;
  font-size: 13px;
  line-height: 1.55;
  color: #5c564c;
}

.flow-step span {
  flex: 0 0 18px;
  width: 18px;
  height: 18px;
  border-radius: 50%;
  background: #b8956a;
  color: #fff;
  font-size: 11px;
  line-height: 18px;
  text-align: center;
}
</style>

<!-- teleport 到 body，必须非 scoped -->
<style>
.mps-guide-dialog-modal .el-overlay-dialog {
  display: flex;
  align-items: center;
  justify-content: center;
  overflow: hidden;
}

/* 默认可更大；宽高由 --mps-guide-* 控制，支持拖拽/放大 */
.mps-guide-dialog.el-dialog {
  display: flex;
  flex-direction: column;
  position: relative;
  width: var(--mps-guide-w, min(1200px, 94vw)) !important;
  height: var(--mps-guide-h, min(90vh, 860px)) !important;
  max-width: 98vw;
  max-height: 98vh;
  margin: 0 !important;
  overflow: hidden;
}

.mps-guide-dialog .el-dialog__header {
  flex-shrink: 0;
  margin-right: 0;
  padding-right: 12px;
}

.mps-guide-dialog .el-dialog__headerbtn {
  display: none;
}

.mps-guide-dialog .el-dialog__body {
  flex: 1 1 auto;
  min-height: 0;
  overflow: hidden;
  display: flex;
  flex-direction: column;
  padding-top: 10px;
  padding-bottom: 8px;
}

.mps-guide-dialog .el-dialog__footer {
  flex-shrink: 0;
  padding-top: 8px;
  padding-right: 20px;
}
</style>
