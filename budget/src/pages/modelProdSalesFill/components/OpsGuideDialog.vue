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
        <span :id="titleId" :class="titleClass">机种产销数据表（填写副本） · 逻辑说明</span>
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
        <section id="g-fill" class="guide-sec">
          <h4>项目 · 填写指导</h4>
          <table class="guide-table guide-table--compact mps-kv-table">
            <thead>
              <tr>
                <th>项</th>
                <th>取值 / 规则</th>
              </tr>
            </thead>
            <tbody>
              <tr><td>粒度</td><td>一个项目 = 一组业务行；数量只填<strong>周列</strong></td></tr>
              <tr><td>销售括号厂别</td><td>必须唯一命中 1000 / 2000 / 5000 / 6000 / 7000 / 8000，否则整单失败</td></tr>
              <tr><td>多套合并</td><td>A–R 相同多套会合成相加；勿重复填同比例</td></tr>
              <tr><td>量产 PC</td><td>不决定落厂</td></tr>
              <tr><td>5001</td><td>不进分厂表</td></tr>
            </tbody>
          </table>

          <h5 class="guide-subh">业务行</h5>
          <table class="guide-table guide-table--compact mps-row-table">
            <thead>
              <tr>
                <th class="col-item">业务行</th>
                <th class="col-src">怎么填</th>
                <th class="col-formula">要点</th>
              </tr>
            </thead>
            <tbody>
              <tr>
                <td class="col-item">销售预测（需填写厂别）</td>
                <td class="col-src">手填销量；改成「销售预测（厂别）」，括号内仅一个厂别号（可夹字，如 1000-SZ）</td>
                <td class="col-formula">命中厂整额落表；其它厂 0。未改 / 无厂 / 多厂 → 失败</td>
              </tr>
              <tr>
                <td class="col-item">瓶颈物料</td>
                <td class="col-src">生成前可手填；生成后变公式，当月及之后周置灰锁定</td>
                <td class="col-formula">= SUM(各厂「瓶颈投产-物料」)。BN&gt;DP 见分厂表标红</td>
              </tr>
              <tr>
                <td class="col-item">Optics / Module 良率</td>
                <td class="col-src">百分比（90% 或 0.9）</td>
                <td class="col-formula">空 = 100%。参与 DP / 模块投入 / 产出；取周见分厂表</td>
              </tr>
              <tr>
                <td class="col-item">Optics / Module 周期</td>
                <td class="col-src">手填周数（正负同义，取绝对值）；橙色字</td>
                <td class="col-formula">定 DP lead 与模块源周偏移</td>
              </tr>
              <tr>
                <td class="col-item">Optics 投产厂别<br>(1000…8000)</td>
                <td class="col-src">百分比</td>
                <td class="col-formula">空 /「-」= 0%。乘到本厂 DP、瓶颈；有数或销售括号命中才出该厂套</td>
              </tr>
              <tr>
                <td class="col-item">Module 投产厂别<br>(1000…8000)</td>
                <td class="col-src">百分比</td>
                <td class="col-formula">空 /「-」= 0%。模块投入按落点周拆：不跨 min(光%,模%)，多出来的模 max(0,模%−光%) 落下一周</td>
              </tr>
            </tbody>
          </table>
        </section>

        <section id="g-plant" class="guide-sec">
          <h4>分厂表（1000 / 2000 / 5000 / 6000 / 7000 / 8000）</h4>
          <table class="guide-table guide-table--compact mps-kv-table">
            <thead>
              <tr>
                <th>项</th>
                <th>取值 / 规则</th>
              </tr>
            </thead>
            <tbody>
              <tr><td>行数</td><td>每套 8 行</td></tr>
              <tr><td>周 → 月 → Total</td><td>先写周 → 月 = SUM(四周) → Total = SUM(本行各月)</td></tr>
              <tr><td>备注</td><td>空</td></tr>
              <tr><td>lead</td><td>|Optics周期| + |Module周期|；多厂且满足条件时再 +1</td></tr>
              <tr><td>BN&gt;DP</td><td>同周标红提醒，不中断（空 / 0 都按 0 比；仅当月及之后周）</td></tr>
            </tbody>
          </table>

          <h5 class="guide-subh">每一行</h5>
          <table class="guide-table guide-table--compact mps-row-table">
            <thead>
              <tr>
                <th class="col-item">行</th>
                <th class="col-src">周</th>
                <th class="col-formula">月</th>
                <th class="col-check">Total</th>
              </tr>
            </thead>
            <tbody>
              <tr>
                <td class="col-item">销售预测</td>
                <td class="col-src">直链「项目」同厂销售周（近窗直引；远窗月÷4）</td>
                <td class="col-formula">SUM(四周)</td>
                <td class="col-check">SUM(本行各月)</td>
              </tr>
              <tr>
                <td class="col-item">PMC回复出货</td>
                <td class="col-src">先写 0（可手填）</td>
                <td class="col-formula">SUM(四周)</td>
                <td class="col-check">SUM(本行各月)</td>
              </tr>
              <tr>
                <td class="col-item">投产计划-DP</td>
                <td class="col-src">ROUND(销售÷(光良率×模良率)×本厂光学比例, 0)，落在 销售周−lead</td>
                <td class="col-formula">SUM(四周)</td>
                <td class="col-check">SUM(本行各月)</td>
              </tr>
              <tr>
                <td class="col-item">瓶颈投产-物料</td>
                <td class="col-src">项目瓶颈 × 本厂 Optics 比例（常落数值）</td>
                <td class="col-formula">SUM(四周)</td>
                <td class="col-check">SUM(本行各月)</td>
              </tr>
              <tr>
                <td class="col-item">瓶颈投产-产能</td>
                <td class="col-src">周先 0（显示「-」，可手填）</td>
                <td class="col-formula">SUM(四周)</td>
                <td class="col-check">SUM(本行各月)</td>
              </tr>
              <tr>
                <td class="col-item">模块投入</td>
                <td class="col-src">ROUND(源周瓶颈 × 源周光良率, 0) × 落点周拆分比例。不跨 min(光%,模%) 落 |Optics周期| 周；多出来的模落下一周。模整行没有则按 0% 写在光制程周期</td>
                <td class="col-formula">SUM(四周)</td>
                <td class="col-check">SUM(本行各月)</td>
              </tr>
              <tr>
                <td class="col-item">模块-产能</td>
                <td class="col-src">周先 0</td>
                <td class="col-formula">SUM(四周)</td>
                <td class="col-check">SUM(本行各月)</td>
              </tr>
              <tr>
                <td class="col-item">模块产出</td>
                <td class="col-src">源周本表「模块投入」× 源周 Module 良率（|Module周期| 往前）</td>
                <td class="col-formula">SUM(四周)</td>
                <td class="col-check">SUM(本行各月)</td>
              </tr>
            </tbody>
          </table>

          <h5 class="guide-subh">DP 取周</h5>
          <table class="guide-table guide-table--compact mps-week-ref-table">
            <thead>
              <tr>
                <th>因子</th>
                <th>取哪一周</th>
              </tr>
            </thead>
            <tbody>
              <tr><td>销售</td><td>销售源周 S</td></tr>
              <tr><td>光学良率</td><td>DP 结果周（本格周）</td></tr>
              <tr><td>模块良率</td><td>销售周往前 |Module 周期|</td></tr>
              <tr><td>光学厂别比例</td><td>销售源周 S</td></tr>
            </tbody>
          </table>
        </section>

        <section id="g-sumrows" class="guide-sec">
          <h4>集团汇总</h4>
          <table class="guide-table guide-table--compact mps-kv-table">
            <thead>
              <tr>
                <th>项</th>
                <th>取值 / 规则</th>
              </tr>
            </thead>
            <tbody>
              <tr><td>生成方式</td><td>独立生成（不克隆「汇总」）</td></tr>
              <tr><td>周列</td><td>无周（清掉）</td></tr>
              <tr><td>月</td><td>SUM(厂别同套同项月)</td></tr>
              <tr><td>Total</td><td>SUM(本行各月)</td></tr>
              <tr><td>行数</td><td>每套 10 行（含光学差异、模块差异）</td></tr>
              <tr><td>顶部合计 · 月</td><td>SUMIF(数据区同类别)</td></tr>
              <tr><td>顶部合计 · Total</td><td>SUM(本行各月)</td></tr>
              <tr><td>备注</td><td>空</td></tr>
            </tbody>
          </table>

          <h5 class="guide-subh">每一行</h5>
          <table class="guide-table guide-table--compact mps-row-table">
            <thead>
              <tr>
                <th class="col-item">行</th>
                <th class="col-formula">月格</th>
                <th class="col-check">Total</th>
              </tr>
            </thead>
            <tbody>
              <tr>
                <td class="col-item">销售预测</td>
                <td class="col-formula">SUM(厂别同套月)</td>
                <td class="col-check">SUM(本行各月)</td>
              </tr>
              <tr>
                <td class="col-item">PMC回复出货</td>
                <td class="col-formula">SUM(厂别同套月)</td>
                <td class="col-check">SUM(本行各月)</td>
              </tr>
              <tr>
                <td class="col-item">投产计划-DP</td>
                <td class="col-formula">SUM(厂别同套月)</td>
                <td class="col-check">SUM(本行各月)</td>
              </tr>
              <tr>
                <td class="col-item">瓶颈投产-物料</td>
                <td class="col-formula">SUM(厂别同套月)</td>
                <td class="col-check">SUM(本行各月)</td>
              </tr>
              <tr>
                <td class="col-item">瓶颈投产-产能</td>
                <td class="col-formula">SUM(厂别同套月)（厂别留空可手填）</td>
                <td class="col-check">SUM(本行各月)</td>
              </tr>
              <tr>
                <td class="col-item">投产-光学差异</td>
                <td class="col-formula">本表：光学产能 − 物料</td>
                <td class="col-check">SUM(本行各月)</td>
              </tr>
              <tr>
                <td class="col-item">模块投入</td>
                <td class="col-formula">SUM(厂别同套月)</td>
                <td class="col-check">SUM(本行各月)</td>
              </tr>
              <tr>
                <td class="col-item">模块-产能</td>
                <td class="col-formula">SUM(厂别同套月)</td>
                <td class="col-check">SUM(本行各月)</td>
              </tr>
              <tr>
                <td class="col-item">投产-模块差异</td>
                <td class="col-formula">本表：模块-产能 − 模块投入</td>
                <td class="col-check">SUM(本行各月)</td>
              </tr>
              <tr>
                <td class="col-item">模块产出</td>
                <td class="col-formula">SUM(厂别同套月)</td>
                <td class="col-check">SUM(本行各月)</td>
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
  { id: 'g-fill', label: '项目填写' },
  { id: 'g-plant', label: '分厂表' },
  { id: 'g-sumrows', label: '集团汇总' }
]

const contentRef = ref(null)
const activeSection = ref('g-fill')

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

/** 兼容旧锚点；已删节落到最近相关节 */
function resolveGuideSectionId(id) {
  if (!id) return 'g-fill'
  if (id === 'g-swim' || id === 'g-map' || id === 'g-flow' || id === 'g-steps' || id === 'g-zones'
    || id === 'g-sheets' || id === 'g-roll' || id === 'g-rollup' || id === 'g-names' || id === 'g-download') {
    return 'g-fill'
  }
  if (id === 'g-plant-logic' || id === 'g-bn-dp') return 'g-plant'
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
  let current = sections[0]?.id || 'g-fill'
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

.guide-table.mps-kv-table {
  margin-bottom: 4px;
}

.guide-table.mps-kv-table th:first-child,
.guide-table.mps-kv-table td:first-child {
  width: 9.5em;
  font-weight: 600;
  color: #2c2820;
  background: rgba(248, 244, 236, 0.85);
  white-space: nowrap;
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
