<template>
  <el-dialog
    :model-value="modelValue"
    :width="dialogWidthPx"
    align-center
    append-to-body
    destroy-on-close
    class="out-th-guide-dialog"
    :class="{ 'is-maximized': isMaximized }"
    modal-class="out-th-guide-dialog-modal"
    :z-index="3400"
    :style="dialogCssVars"
    @update:model-value="emit('update:modelValue', $event)"
    @opened="onOpened"
    @closed="onClosed"
  >
    <template #header="{ titleId, titleClass, close }">
      <div class="guide-dialog-header">
        <span :id="titleId" :class="titleClass">外发泰国台账 · 操作说明</span>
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
        <section id="g-map" class="guide-sec">
          <h4>详细思维导图</h4>
          <div class="outth-flowmap" aria-label="外发泰国台账流程">
            <div class="outth-flowmap-vtrack">
              <div class="outth-flowmap-node outth-flowmap-node--root">
                <strong>外发泰国台账</strong>
              </div>

              <div class="outth-flowmap-arrows" aria-hidden="true">
                <span>↓</span><span>↓</span><span>↓</span>
              </div>

              <div class="outth-flowmap-stage">
                <div class="outth-flowmap-stage-title">一、建料建单</div>
                <div class="outth-flowmap-node">
                  <span class="outth-flowmap-idx">1</span>
                  <div>
                    <strong>新增物料</strong>
                    <em>PMC · 粘贴 / Excel 导入</em>
                  </div>
                </div>
              </div>

              <div class="outth-flowmap-arrows" aria-hidden="true">
                <span>↓</span><span>↓</span><span>↓</span>
              </div>

              <div class="outth-flowmap-stage">
                <div class="outth-flowmap-stage-title">二、挂单号</div>
                <div class="outth-flowmap-parallel">
                  <div class="outth-flowmap-node outth-flowmap-node--pending">
                    <span class="outth-flowmap-idx">2</span>
                    <div>
                      <strong>从物料建单</strong>
                      <em>状态 = 待办</em>
                    </div>
                  </div>
                  <span class="outth-flowmap-parallel-mark" aria-hidden="true">∥</span>
                  <div class="outth-flowmap-node outth-flowmap-node--optional">
                    <span class="outth-flowmap-idx">可选</span>
                    <div>
                      <strong>重点待办</strong>
                      <em>关注标签，非流程状态</em>
                    </div>
                  </div>
                </div>
              </div>

              <div class="outth-flowmap-arrow-row">
                <div class="outth-flowmap-arrows" aria-hidden="true">
                  <span>↓</span><span>↓</span><span>↓</span>
                </div>
                <span class="outth-flowmap-arrow-tag">补运单等</span>
              </div>

              <div class="outth-flowmap-stage">
                <div class="outth-flowmap-stage-title">三、扩展录入</div>
                <div class="outth-flowmap-parallel">
                  <div class="outth-flowmap-node">
                    <span class="outth-flowmap-idx">3</span>
                    <div>
                      <strong>扩展录入</strong>
                      <em>运单号、版本、PO&样品必填</em>
                    </div>
                  </div>
                  <span class="outth-flowmap-parallel-mark" aria-hidden="true">∥</span>
                  <div class="outth-flowmap-node outth-flowmap-node--optional">
                    <span class="outth-flowmap-idx">可选</span>
                    <div>
                      <strong>合单 / 拆单</strong>
                      <em>结案前可穿插</em>
                    </div>
                  </div>
                </div>
              </div>

              <div class="outth-flowmap-arrows" aria-hidden="true">
                <span>↓</span><span>↓</span><span>↓</span>
              </div>

              <div class="outth-flowmap-stage outth-flowmap-stage--highlight">
                <div class="outth-flowmap-stage-title">四、改状态</div>
                <div class="outth-flowmap-node outth-flowmap-node--doing">
                  <span class="outth-flowmap-idx">4</span>
                  <div>
                    <strong>已外发</strong>
                    <em>报关齐全 + 运单齐全</em>
                  </div>
                </div>
              </div>

              <div class="outth-flowmap-arrows" aria-hidden="true">
                <span>↓</span><span>↓</span><span>↓</span>
              </div>

              <div class="outth-flowmap-node outth-flowmap-node--done">
                <span class="outth-flowmap-idx">终</span>
                <div>
                  <strong>结案</strong>
                  <em>到厂日期必填（日期选择器）</em>
                </div>
              </div>
            </div>
          </div>
        </section>

        <section id="g-zones" class="guide-sec">
          <h4>页面区块</h4>
          <p class="guide-lead">侧栏切换视图；顶栏按「出苏州月份」筛表单/物料相关列表。</p>
          <table class="guide-table guide-table--compact">
            <thead>
              <tr>
                <th class="col-item">区块</th>
                <th class="col-logic">做什么</th>
                <th class="col-mw">谁常用</th>
              </tr>
            </thead>
            <tbody>
              <tr>
                <td class="col-item">表单 / 已完结表单</td>
                <td class="col-logic">看单头、改状态、合拆单、重点待办、删单</td>
                <td class="col-mw">双方</td>
              </tr>
              <tr>
                <td class="col-item">物料列表 / 已完结物料</td>
                <td class="col-logic">看行级字段；勾选建单 / 扩展录入；筛单号、料号</td>
                <td class="col-mw">双方</td>
              </tr>
              <tr>
                <td class="col-item">重点待办</td>
                <td class="col-logic">关注中的表单（标签，不是流程状态）</td>
                <td class="col-mw">物料管理员</td>
              </tr>
              <tr>
                <td class="col-item">报关资料</td>
                <td class="col-logic">查看料号与品名；PMC 新增为待确认，物料管理员确认后计入台账「有」</td>
                <td class="col-mw">查看：PMC；新增/确认：见角色表</td>
              </tr>
              <tr>
                <td class="col-item">暂时无法出口 / 仓位</td>
                <td class="col-logic">查看或维护料号清单与仓位（查看/编辑分开配）</td>
                <td class="col-mw">默认 PMC / 管理员均可查看与编辑</td>
              </tr>
              <tr>
                <td class="col-item">文件记录</td>
                <td class="col-logic">上传源文件</td>
                <td class="col-mw">物料管理员</td>
              </tr>
              <tr>
                <td class="col-item">导出</td>
                <td class="col-logic">按月导出多工作表 xlsx（默认 PMC/物料管理员；可在权限管控配置）</td>
                <td class="col-mw">可配置</td>
              </tr>
            </tbody>
          </table>
        </section>

        <section id="g-role" class="guide-sec">
          <h4>角色权限</h4>
          <p class="guide-lead">
            下表为<strong>默认</strong>能力对照。实际以超级管理员在「权限管控 → 角色权限」中的配置为准（可勾选调整；超管始终全有）。
            编辑不限「是否本人创建」。文件库 bootstrap 账号 admin 默认全有。
          </p>
          <table class="guide-table guide-table--compact guide-role-table">
            <thead>
              <tr>
                <th class="col-item">能力</th>
                <th class="col-mw">超级管理员</th>
                <th class="col-mw">PMC</th>
                <th class="col-mw">物料管理员</th>
                <th class="col-mw">查看</th>
              </tr>
            </thead>
            <tbody>
              <tr><td class="col-item">新增物料</td><td class="is-yes">✓</td><td class="is-yes">✓</td><td class="is-no">—</td><td class="is-no">—</td></tr>
              <tr><td class="col-item">从物料建单</td><td class="is-yes">✓</td><td class="is-yes">✓</td><td class="is-yes">✓</td><td class="is-no">—</td></tr>
              <tr><td class="col-item">编辑表单 / 明细</td><td class="is-yes">✓</td><td class="is-yes">✓</td><td class="is-yes">✓</td><td class="is-no">—</td></tr>
              <tr><td class="col-item">修改紧急程度</td><td class="is-yes">✓</td><td class="is-yes">✓</td><td class="is-no">—</td><td class="is-no">—</td></tr>
              <tr><td class="col-item">删除单据 / 物料</td><td class="is-yes">✓</td><td class="is-yes">✓</td><td class="is-no">—</td><td class="is-no">—</td></tr>
              <tr><td class="col-item">更改状态</td><td class="is-yes">✓</td><td class="is-no">—</td><td class="is-yes">✓</td><td class="is-no">—</td></tr>
              <tr><td class="col-item">拆单 / 合单</td><td class="is-yes">✓</td><td class="is-no">—</td><td class="is-yes">✓</td><td class="is-no">—</td></tr>
              <tr><td class="col-item">扩展录入</td><td class="is-yes">✓</td><td class="is-no">—</td><td class="is-yes">✓</td><td class="is-no">—</td></tr>
              <tr><td class="col-item">重点待办</td><td class="is-yes">✓</td><td class="is-no">—</td><td class="is-yes">✓</td><td class="is-no">—</td></tr>
              <tr><td class="col-item">暂时无法出口 · 查看</td><td class="is-yes">✓</td><td class="is-yes">✓</td><td class="is-yes">✓</td><td class="is-no">—</td></tr>
              <tr><td class="col-item">暂时无法出口 · 编辑</td><td class="is-yes">✓</td><td class="is-yes">✓</td><td class="is-yes">✓</td><td class="is-no">—</td></tr>
              <tr><td class="col-item">报关资料 · 查看</td><td class="is-yes">✓</td><td class="is-yes">✓</td><td class="is-yes">✓</td><td class="is-no">—</td></tr>
              <tr><td class="col-item">报关资料 · 编辑</td><td class="is-yes">✓</td><td class="is-no">—</td><td class="is-yes">✓</td><td class="is-no">—</td></tr>
              <tr><td class="col-item">仓位 · 查看</td><td class="is-yes">✓</td><td class="is-yes">✓</td><td class="is-yes">✓</td><td class="is-no">—</td></tr>
              <tr><td class="col-item">仓位 · 编辑</td><td class="is-yes">✓</td><td class="is-yes">✓</td><td class="is-yes">✓</td><td class="is-no">—</td></tr>
              <tr><td class="col-item">文件记录</td><td class="is-yes">✓</td><td class="is-no">—</td><td class="is-yes">✓</td><td class="is-no">—</td></tr>
              <tr><td class="col-item">导出</td><td class="is-yes">✓</td><td class="is-yes">✓</td><td class="is-yes">✓</td><td class="is-no">—</td></tr>
              <tr><td class="col-item">权限管控</td><td class="is-yes">✓</td><td class="is-no">—</td><td class="is-no">—</td><td class="is-no">—</td></tr>
            </tbody>
          </table>
        </section>

        <section id="g-objects" class="guide-sec">
          <h4>核心对象</h4>
          <table class="guide-table guide-table--compact">
            <thead>
              <tr>
                <th class="col-item">对象</th>
                <th class="col-logic">说明</th>
              </tr>
            </thead>
            <tbody>
              <tr>
                <td class="col-item">物料行</td>
                <td class="col-logic">新增物料写入「物料列表」；可无单号，或已挂某张表单</td>
              </tr>
              <tr>
                <td class="col-item">表单 / 单号</td>
                <td class="col-logic">勾选无表单物料建单生成；格式 <code>YYMMDD</code>+三位；拆单后缀 <code>_1</code>…；状态在表单级</td>
              </tr>
              <tr>
                <td class="col-item">明细行</td>
                <td class="col-logic">表单内每条料号；扩展录入 / 改状态按「单号+料号」（同行多条按行 id）</td>
              </tr>
              <tr>
                <td class="col-item">重点待办</td>
                <td class="col-logic">关注标签 ≠ 流程「待办」；改到「已外发」后自动退出</td>
              </tr>
            </tbody>
          </table>
        </section>

        <section id="g-fields" class="guide-sec">
          <h4>字段分工</h4>
          <table class="guide-table guide-table--compact">
            <thead>
              <tr>
                <th class="col-item">阶段</th>
                <th class="col-logic">主要字段</th>
                <th class="col-mw">必填</th>
              </tr>
            </thead>
            <tbody>
              <tr>
                <td class="col-item">新增物料</td>
                <td class="col-logic">出苏州、项目、项目号、PO&样品、料号、版本、描述、数量、PMC、备注等</td>
                <td class="col-mw">出苏州、项目、项目号、PO&样品、料号、版本</td>
              </tr>
              <tr>
                <td class="col-item">扩展录入</td>
                <td class="col-logic">运单、产品组、箱数、接收人、外发、类型、季度、OA、结案同步 MC、到厂等</td>
                <td class="col-mw">单号、料号、版本、运单号、PO&样品</td>
              </tr>
              <tr>
                  <td class="col-item">PO&样品规则</td>
                <td class="col-logic">只能填「样品」，或纯数字/字母（如 <code>PO123</code>）</td>
                <td class="col-mw">新增 / 扩展均校验</td>
              </tr>
              <tr>
                <td class="col-item">自动带出</td>
                <td class="col-logic">报关资料（有/无）</td>
                <td class="col-mw">命中清单，不可手改</td>
              </tr>
              <tr>
                <td class="col-item">空字段</td>
                <td class="col-logic">扩展录入保存时：空列不覆盖库内已有值（必填列除外）</td>
                <td class="col-mw">—</td>
              </tr>
            </tbody>
          </table>
        </section>

        <section id="g-status" class="guide-sec">
          <h4>状态规则</h4>
          <div class="flow-row">
            <div class="flow-node tone-pending">待办</div>
            <span class="flow-arrow">→</span>
            <div class="flow-node tone-doing">已外发</div>
            <span class="flow-arrow">→</span>
            <div class="flow-node tone-done">结案</div>
          </div>
          <table class="guide-table guide-table--compact">
            <thead>
              <tr>
                <th class="col-item">动作</th>
                <th class="col-logic">系统校验</th>
              </tr>
            </thead>
            <tbody>
              <tr>
                <td class="col-item">→ 已外发</td>
                <td class="col-logic">整单报关须「有」；每条明细已填运单号</td>
              </tr>
              <tr>
                <td class="col-item">→ 结案</td>
                <td class="col-logic">报关齐全；到厂日期必填（日期选择器）</td>
              </tr>
              <tr>
                <td class="col-item">退回</td>
                <td class="col-logic">仅相邻一步，不可跳步</td>
              </tr>
              <tr>
                <td class="col-item">批量改状态</td>
                <td class="col-logic">勾选单据须<strong>同一状态</strong>；仅表单页可改，物料列表不能改</td>
              </tr>
              <tr>
                <td class="col-item">合单</td>
                <td class="col-logic">≥2 张、状态相同且非结案 → 新单，原单作废</td>
              </tr>
              <tr>
                <td class="col-item">拆单</td>
                <td class="col-logic">非结案、明细 &gt; 1 → 可拆一单或每行一单；新号带后缀</td>
              </tr>
              <tr>
                <td class="col-item">删除</td>
                <td class="col-logic">仅「待办」表单可删；有单号物料不可在列表直接删（可删单并可选连带删料）</td>
              </tr>
              <tr>
                <td class="col-item">结案后</td>
                <td class="col-logic">不可编辑、不可拆合、不可再改状态</td>
              </tr>
            </tbody>
          </table>
        </section>

        <section id="g-howto" class="guide-sec">
          <h4>怎么做</h4>
          <table class="guide-table guide-table--compact">
            <thead>
              <tr>
                <th class="col-item">场景</th>
                <th class="col-logic">步骤</th>
                <th class="col-mw">定位</th>
              </tr>
            </thead>
            <tbody>
              <tr>
                <td class="col-item">改状态</td>
                <td class="col-logic">「表单」勾选或点状态 → 每次一步；缺报关/运单弹窗可「去维护」</td>
                <td class="col-mw"><a href="#" class="guide-jump" @click.prevent="jump('status')">去页面 →</a></td>
              </tr>
              <tr>
                <td class="col-item">新增 + 建单</td>
                <td class="col-logic">侧栏新增物料保存 → 勾选无表单 → 确认建单</td>
                <td class="col-mw"><a href="#" class="guide-jump" @click.prevent="jump('create')">去页面 →</a></td>
              </tr>
              <tr>
                <td class="col-item">扩展录入</td>
                <td class="col-logic">有单号后勾选 → 扩展录入（或空白/Excel）→ 补运单与 PO&样品等</td>
                <td class="col-mw"><a href="#" class="guide-jump" @click.prevent="jump('extended')">去页面 →</a></td>
              </tr>
              <tr>
                <td class="col-item">合单</td>
                <td class="col-logic">表单页勾 ≥2 张、同状态非结案 → 合单</td>
                <td class="col-mw"><a href="#" class="guide-jump" @click.prevent="jump('merge')">去页面 →</a></td>
              </tr>
              <tr>
                <td class="col-item">拆单</td>
                <td class="col-logic">只勾 1 张、多明细、非结案 → 拆单</td>
                <td class="col-mw"><a href="#" class="guide-jump" @click.prevent="jump('split')">去页面 →</a></td>
              </tr>
              <tr>
                <td class="col-item">报关资料</td>
                <td class="col-logic">侧栏维护料号（可加品名）→ 台账命中显示「有」</td>
                <td class="col-mw"><a href="#" class="guide-jump" @click.prevent="jump('customs')">去页面 →</a></td>
              </tr>
              <tr>
                <td class="col-item">重点待办</td>
                <td class="col-logic">表单页勾选加入；重点待办页可取消</td>
                <td class="col-mw"><a href="#" class="guide-jump" @click.prevent="jump('todo')">去页面 →</a></td>
              </tr>
              <tr>
                <td class="col-item">删有单号物料</td>
                <td class="col-logic">到表单删「待办」单据；可选连带删物料</td>
                <td class="col-mw"><a href="#" class="guide-jump" @click.prevent="jump('delete-form')">去页面 →</a></td>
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
import { computed, nextTick, onBeforeUnmount, ref, watch } from 'vue'

const props = defineProps({
  modelValue: { type: Boolean, default: false },
  section: { type: String, default: '' }
})
const emit = defineEmits(['update:modelValue', 'focus-action'])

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
  '--outth-guide-w': `${size.value.w}px`,
  '--outth-guide-h': `${size.value.h}px`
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
  { id: 'g-map', label: '详细思维导图' },
  { id: 'g-zones', label: '页面区块' },
  { type: 'group', label: '规则' },
  { id: 'g-role', label: '角色权限' },
  { id: 'g-objects', label: '核心对象' },
  { id: 'g-fields', label: '字段分工' },
  { id: 'g-status', label: '状态规则' },
  { type: 'group', label: '操作' },
  { id: 'g-howto', label: '怎么做' }
]

const contentRef = ref(null)
const activeSection = ref('g-map')

function jump(action) {
  emit('focus-action', action)
}

function scrollTo(id) {
  const root = contentRef.value
  if (!root || !id) return
  const el = root.querySelector(`#${CSS.escape(id)}`)
  if (!el) return
  activeSection.value = id
  root.scrollTop = Math.max(0, el.offsetTop - 4)
}

function syncActiveSection() {
  const root = contentRef.value
  if (!root) return
  const sections = tocItems
    .filter(item => item.id)
    .map(item => ({ id: item.id, el: root.querySelector(`#${CSS.escape(item.id)}`) }))
    .filter(x => x.el)
  const top = root.scrollTop + 12
  let current = sections[0]?.id || 'g-map'
  for (const sec of sections) {
    if (sec.el.offsetTop <= top) current = sec.id
  }
  activeSection.value = current
}

function onContentScroll() {
  syncActiveSection()
}

async function onOpened() {
  if (!isMaximized.value) {
    size.value = defaultSize()
  }
  await nextTick()
  if (props.section) {
    scrollTo(props.section)
  } else {
    syncActiveSection()
  }
}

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
  grid-template-columns: 132px 1fr;
  gap: 20px;
  flex: 1 1 auto;
  min-height: 0;
  height: 100%;
  overflow: hidden;
}

.guide-sidebar {
  min-height: 0;
  overflow: auto;
  border-right: 1px solid #eadfce;
  padding-right: 8px;
}

.guide-sidebar-title {
  font-size: 12px;
  font-weight: 650;
  color: #8b6914;
  margin-bottom: 8px;
  letter-spacing: 0.04em;
}

.guide-toc {
  display: flex;
  flex-direction: column;
  gap: 2px;
}

.guide-toc-group {
  margin: 10px 0 4px;
  padding-top: 8px;
  border-top: 1px solid #efe6d8;
  font-size: 11px;
  font-weight: 650;
  letter-spacing: 0.04em;
  color: #8b6914;
}

.guide-toc-link {
  display: block;
  padding: 6px 8px;
  font-size: 13px;
  color: #6b6458;
  text-decoration: none;
  border-radius: 6px;
  line-height: 1.35;
}

.guide-toc-link:hover,
.guide-toc-link.is-active {
  color: #8b6914;
  font-weight: 650;
  background: #fff3e0;
}

.guide-content {
  min-height: 0;
  min-width: 0;
  overflow: auto;
  padding-right: 4px;
  overscroll-behavior: contain;
  -webkit-overflow-scrolling: touch;
  color: #2c2820;
  font-size: 14px;
  line-height: 1.55;
}

.guide-sec {
  margin-bottom: 22px;
}

.guide-sec h4 {
  margin: 0 0 10px;
  font-size: 15px;
  color: #2c2820;
}

.guide-lead {
  margin: 0 0 10px;
  font-size: 13px;
  color: #6b6458;
  line-height: 1.5;
}

.guide-lead code,
.guide-table code {
  padding: 1px 5px;
  border-radius: 4px;
  background: rgba(184, 149, 106, 0.12);
  font-size: 12px;
  color: #6b4f2e;
}

.guide-table {
  width: 100%;
  border-collapse: separate;
  border-spacing: 0;
  font-size: 13px;
  color: #5c564c;
}

.guide-table th,
.guide-table td {
  border: 1px solid rgba(184, 149, 106, 0.32);
  padding: 8px 10px;
  vertical-align: top;
  text-align: left;
}

.guide-table thead th {
  background: rgba(184, 149, 106, 0.14);
  color: #6b4f2e;
  font-weight: 650;
}

.guide-table tbody tr + tr td {
  border-top: none;
}

.guide-table tbody tr:nth-child(even) td {
  background: rgba(248, 244, 236, 0.45);
}

.guide-table--compact .col-item {
  width: 22%;
  min-width: 110px;
  font-weight: 650;
  color: #2c2820;
  background: rgba(248, 244, 236, 0.85);
}

.guide-table--compact thead .col-item {
  background: rgba(184, 149, 106, 0.14);
  color: #6b4f2e;
}

.guide-table--compact .col-logic {
  width: auto;
}

.guide-table--compact .col-mw {
  width: 22%;
  min-width: 96px;
}

.guide-role-table .col-mw {
  width: 18%;
  text-align: center;
  vertical-align: middle;
}

.guide-role-table .is-yes {
  color: #3d7a4a;
  font-weight: 700;
  text-align: center;
}

.guide-role-table .is-no {
  color: #9a948a;
  text-align: center;
}

.guide-role-table .is-ro {
  color: #a67c52;
  font-weight: 650;
  font-size: 12px;
  text-align: center;
}

.guide-jump {
  font-size: 12px;
  font-weight: 650;
  color: #a67c52;
  text-decoration: none;
  border-bottom: 1px dashed rgba(166, 124, 82, 0.45);
  white-space: nowrap;
}

.guide-jump:hover {
  color: #8b6914;
  border-bottom-color: #8b6914;
}

.flow-row {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  gap: 8px;
  margin: 0 0 12px;
}

.flow-arrow {
  color: #b8956a;
  font-weight: 700;
}

.flow-node {
  padding: 8px 12px;
  border-radius: 8px;
  border: 1px solid #d4c4a8;
  background: #fff;
  font-size: 13px;
  font-weight: 650;
}

.flow-node.tone-pending { border-color: #e8b48a; background: #fff7f0; }
.flow-node.tone-doing { border-color: #c9a87c; background: #faf4eb; }
.flow-node.tone-done { border-color: #8fad8a; background: #f3faf5; }

/* 思维导图：对齐机种产销结构，暖色纸金 */
.outth-flowmap {
  --flow-surface: #faf6ef;
  --flow-surface-border: #e6ddd0;
  --flow-zone-bg: #fffdf8;
  --flow-zone-border: #eadfce;
  --flow-node-bg: #ffffff;
  --flow-node-border: #d4c4a8;
  --flow-arrow: #b8956a;
  --flow-text: #2c2820;
  --flow-muted: #6b6458;
  margin: 0 0 4px;
  padding: 14px 12px;
  border-radius: 10px;
  border: 1px solid var(--flow-surface-border);
  background: var(--flow-surface);
}

.outth-flowmap-vtrack {
  display: flex;
  flex-direction: column;
  align-items: center;
  gap: 6px;
  max-width: 560px;
  margin: 0 auto;
}

.outth-flowmap-arrows {
  display: flex;
  gap: 18px;
  color: var(--flow-arrow);
  font-size: 12px;
  line-height: 1;
  opacity: 0.85;
}

.outth-flowmap-arrow-row {
  display: flex;
  flex-direction: column;
  align-items: center;
  gap: 4px;
}

.outth-flowmap-arrow-tag {
  font-size: 11px;
  font-weight: 650;
  color: #8b6914;
  padding: 2px 8px;
  border-radius: 999px;
  background: rgba(184, 149, 106, 0.16);
}

.outth-flowmap-stage {
  width: 100%;
  padding: 10px 12px 12px;
  border-radius: 8px;
  border: 1px dashed var(--flow-zone-border);
  background: var(--flow-zone-bg);
  box-sizing: border-box;
}

.outth-flowmap-stage--highlight {
  border-style: solid;
  border-color: #c9a87c;
  background: #fff8ee;
}

.outth-flowmap-stage-title {
  margin-bottom: 8px;
  font-size: 12px;
  font-weight: 700;
  letter-spacing: 0.03em;
  color: #6b4f2e;
}

.outth-flowmap-node {
  display: flex;
  align-items: flex-start;
  gap: 8px;
  width: 100%;
  padding: 8px 12px;
  border-radius: 8px;
  border: 1px solid var(--flow-node-border);
  background: var(--flow-node-bg);
  box-sizing: border-box;
  color: var(--flow-text);
}

.outth-flowmap-node--root {
  justify-content: center;
  border-color: #c9a87c;
  background: linear-gradient(180deg, #f6e8d2 0%, #efd8b4 100%);
}

.outth-flowmap-node--root strong {
  font-size: 14px;
  color: #6b4e24;
}

.outth-flowmap-node strong {
  display: block;
  font-size: 13px;
  font-weight: 650;
}

.outth-flowmap-node em {
  display: block;
  margin-top: 2px;
  font-style: normal;
  font-size: 11px;
  color: var(--flow-muted);
}

.outth-flowmap-idx {
  flex: 0 0 auto;
  min-width: 20px;
  height: 20px;
  padding: 0 4px;
  border-radius: 999px;
  background: #b8956a;
  color: #fff;
  font-size: 11px;
  font-weight: 700;
  line-height: 20px;
  text-align: center;
}

.outth-flowmap-node--pending { border-color: #e8b48a; background: #fff7f0; }
.outth-flowmap-node--doing { border-color: #c9a87c; background: #faf4eb; }
.outth-flowmap-node--done { border-color: #8fad8a; background: #f3faf5; }
.outth-flowmap-node--optional {
  border-style: dashed;
  color: var(--flow-muted);
  background: #faf6ef;
}

.outth-flowmap-parallel {
  display: flex;
  align-items: stretch;
  gap: 8px;
}

.outth-flowmap-parallel .outth-flowmap-node {
  flex: 1;
  min-width: 0;
}

.outth-flowmap-parallel-mark {
  flex: 0 0 auto;
  align-self: center;
  color: #b8956a;
  font-weight: 700;
  font-size: 14px;
}

@media (max-width: 900px) {
  .guide-shell {
    grid-template-columns: 1fr;
    grid-template-rows: auto 1fr;
  }
  .guide-sidebar {
    border-right: none;
    border-bottom: 1px solid #eadfce;
    max-height: 120px;
    padding-bottom: 8px;
  }
  .outth-flowmap-parallel {
    flex-direction: column;
  }
  .outth-flowmap-parallel-mark {
    display: none;
  }
}
</style>

<style>
.out-th-guide-dialog-modal .el-overlay-dialog {
  display: flex;
  align-items: center;
  justify-content: center;
  overflow: hidden;
}

.out-th-guide-dialog.el-dialog {
  display: flex;
  flex-direction: column;
  position: relative;
  width: var(--outth-guide-w, min(1200px, 94vw)) !important;
  height: var(--outth-guide-h, min(90vh, 860px)) !important;
  max-width: 98vw;
  max-height: 98vh;
  margin: 0 !important;
  overflow: hidden;
}

.out-th-guide-dialog .el-dialog__header {
  flex-shrink: 0;
  margin-right: 0;
  padding-right: 12px;
}

.out-th-guide-dialog .el-dialog__headerbtn {
  display: none;
}

.out-th-guide-dialog .el-dialog__body {
  flex: 1 1 auto;
  min-height: 0;
  overflow: hidden;
  display: flex;
  flex-direction: column;
  padding-top: 10px;
  padding-bottom: 8px;
}

.out-th-guide-dialog .el-dialog__footer {
  flex-shrink: 0;
  padding-top: 8px;
  padding-right: 20px;
}
</style>
