<template>
  <div class="tp-root">
    <!-- 左侧：上传 + 已上传清单 -->
    <aside class="tp-side">
      <div class="tp-side-head">
        <span class="tp-side-title">人才盘点 PPT</span>
        <span class="tp-side-count">{{ items.length }} 份</span>
      </div>

      <input
        ref="fileInputRef"
        type="file"
        accept=".pptx,application/vnd.openxmlformats-officedocument.presentationml.presentation"
        class="tp-file-input"
        @change="onFileChange"
      />
      <FeishuUploadGate label="上传 PPT" :disabled="!writable">
        <el-button
          type="primary"
          class="tp-upload-btn"
          :loading="uploading"
          :disabled="!writable"
          @click="pickFile"
        >
          {{ uploading ? '上传中…' : '上传 PPT' }}
        </el-button>
      </FeishuUploadGate>
      <div class="tp-side-tip">
        <template v-if="writable">
          仅支持 .pptx（≤ {{ maxMb }}MB），上传后自动在线预览，最多保留 30 份。
        </template>
        <template v-else>当前无维护权限，仅可查看与下载。</template>
      </div>

      <div v-loading="loading" class="tp-list">
        <div
          v-for="item in items"
          :key="item.id"
          class="tp-item"
          :class="{ 'is-active': item.id === activeId }"
          @click="openPreview(item)"
        >
          <span class="tp-item-icon">PPT</span>
          <span class="tp-item-main">
            <span class="tp-item-name" :title="item.fileName">{{ item.fileName }}</span>
            <span class="tp-item-meta">
              {{ item.uploadedAt || '—' }}<template v-if="item.uploadedBy"> · {{ item.uploadedBy }}</template>
              · {{ item.sizeText }}
            </span>
          </span>
        </div>
        <div v-if="!loading && !items.length" class="tp-empty">
          <template v-if="loadError">
            <div class="tp-empty-err">{{ loadError }}</div>
            <el-button size="small" @click="load">重试</el-button>
          </template>
          <template v-else>还没有上传过 PPT，点上方「上传 PPT」试试</template>
        </div>
      </div>
    </aside>

    <!-- 右侧：在线预览 -->
    <section class="tp-main">
      <div v-if="!activeId" class="tp-placeholder">
        <div class="tp-placeholder-title">在线预览</div>
        <div class="tp-placeholder-desc">左侧选一份 PPT 即可在此逐页查看，无需下载 Office。</div>
      </div>

      <template v-else>
        <div class="tp-main-bar">
          <span class="tp-main-name" :title="activeItem?.fileName">{{ activeItem?.fileName }}</span>
          <span class="tp-main-actions">
            <el-button size="small" :loading="rendering" @click="reloadPreview">重新渲染</el-button>
            <el-button size="small" :loading="downloading" @click="downloadActive">下载</el-button>
            <el-button
              v-if="writable"
              size="small"
              type="danger"
              plain
              :loading="deleting"
              @click="removeActive"
            >删除</el-button>
          </span>
        </div>

        <!-- 不要用 v-loading 包住舞台：Element Plus 会套一层 wrapper，
             在 flex 容器里该 wrapper 高度可能为 0，导致预览区塌陷。 -->
        <div ref="stageRef" class="tp-stage">
          <div v-if="rendering" class="tp-rendering-bar">正在转换 PPT…（首次打开需要几秒）</div>
          <div v-if="previewError" class="tp-error">
            <div class="tp-error-title">预览失败</div>
            <div class="tp-error-desc">{{ previewError }}</div>
            <div class="tp-error-tip">
              可以点「下载」用本地 PowerPoint 打开。若后端未安装转换工具（LibreOffice / pdftoppm），
              在线预览会不可用，但下载始终可用。
            </div>
          </div>
          <!-- 按图片逐页预览：不依赖浏览器解析 PPT，宽高可控、无横向滚动 -->
          <div v-else-if="slideCount > 0" class="tp-slides">
            <img
              v-for="n in slideCount"
              :key="activeId + '-' + n"
              class="tp-slide"
              :src="slideUrl(activeId, n - 1)"
              :alt="'第 ' + n + ' 页'"
              loading="lazy"
            />
          </div>
          <div v-else-if="!rendering" class="tp-empty-stage">
            该 PPT 暂无法在线预览，请点「下载」查看。
          </div>
        </div>
      </template>
    </section>
  </div>
</template>

<script>
import {
  fetchTalentPptList,
  fetchTalentPptAccess,
  fetchTalentPptSlidesMeta,
  talentPptSlideUrl,
  uploadTalentPpt,
  deleteTalentPpt,
  downloadTalentPptFile
} from '../api'
import FeishuUploadGate from '../../pvaShared/FeishuUploadGate.vue'
import { isFeishuInAppBrowser, feishuRedirectUploadToSystemBrowser } from '../../../utils/feishuInAppBrowser'

const MAX_MB = 100

export default {
  name: 'TalentPptPanel',
  components: { FeishuUploadGate },
  props: {
    /** 预留：上游页面若整体只读，可强制关闭上传 */
    propWritable: { type: Boolean, default: true }
  },
  emits: ['changed'],
  data() {
    return {
      maxMb: MAX_MB,
      loading: false,
      uploading: false,
      deleting: false,
      downloading: false,
      rendering: false,
      /** 上传 / 删除权限：由 pva-service 的 /talent-ppt/access 给出 */
      canUpload: false,
      items: [],
      /** 列表加载失败原因（后端重启/断网时显示，可点重试） */
      loadError: '',
      activeId: '',
      /** 已转换的页数（0 = 后端无法转图） */
      slideCount: 0,
      previewError: '',
      stageWidth: 0
    }
  },
  computed: {
    writable() {
      return this.canUpload && this.propWritable
    },
    activeItem() {
      return this.items.find((it) => it.id === this.activeId) || null
    }
  },
  mounted() {
    this.load()
  },
  beforeUnmount() {
    // 换图预览不需要监听窗口尺寸
  },
  methods: {
    async load() {
      this.loading = true
      this.loadError = ''
      try {
        // 权限与列表并发拉：权限拿不到时按只读处理，不影响看历史 PPT
        const [items, canUpload] = await Promise.all([
          fetchTalentPptList(),
          fetchTalentPptAccess().catch(() => false)
        ])
        this.items = items
        this.canUpload = canUpload
        // 列表刷新后原选中项仍在就保留，否则自动选最新一份
        if (this.activeId && !this.items.some((it) => it.id === this.activeId)) {
          this.activeId = ''
          this.slideCount = 0
        }
        if (!this.activeId && this.items.length) {
          this.openPreview(this.items[0])
        }
      } catch (e) {
        // 后端刚重启 / 网络抖动时保留错误信息，页面提供「重试」
        this.loadError = e.message || '加载 PPT 列表失败'
        this.$message.error(this.loadError)
      } finally {
        this.loading = false
      }
    },
    pickFile() {
      if (!this.writable) return
      if (isFeishuInAppBrowser()) {
        feishuRedirectUploadToSystemBrowser()
        return
      }
      this.$refs.fileInputRef?.click()
    },
    async onFileChange(ev) {
      const file = ev.target?.files?.[0]
      ev.target.value = ''
      if (!file) return
      if (!/\.pptx$/i.test(file.name)) {
        this.$message.warning('请上传 .pptx 文件（旧版 .ppt 请先用 PowerPoint 另存为 .pptx）')
        return
      }
      this.uploading = true
      try {
        const item = await uploadTalentPpt(file)
        this.$message.success('上传成功，已开始在线预览')
        this.items = await fetchTalentPptList()
        this.$emit('changed')
        if (item?.id) this.openPreview(item)
        else if (this.items.length) this.openPreview(this.items[0])
      } catch (e) {
        this.$message.error(e.message || '上传失败')
      } finally {
        this.uploading = false
      }
    },
    async openPreview(item) {
      if (!item?.id) return
      this.activeId = item.id
      this.previewError = ''
      this.slideCount = 0
      this.rendering = true
      try {
        /*
         * 让后端把 PPT 转成 PNG 逐页图，前端只按 <img> 显示。
         * 这样宽高完全由 CSS 控制（左右不溢出、上下占满），也不依赖浏览器解析 PPT。
         * 后端首次转换需要几秒，之后走缓存立即返回。
         */
        const meta = await fetchTalentPptSlidesMeta(item.id)
        if (this.activeId !== item.id) return
        this.slideCount = meta?.count || 0
        if (!this.slideCount) {
          this.previewError = meta?.enabled === false
            ? '在线预览已关闭（pva.talent-ppt.render-images=false），请下载查看'
            : '后端未能把 PPT 转成图片：请在服务器安装 LibreOffice 与 poppler-utils 后重试'
        }
      } catch (e) {
        if (this.activeId !== item.id) return
        this.previewError = await this.readErrorAsync(e)
      } finally {
        if (this.activeId === item.id) this.rendering = false
      }
    },
    /** 第 n 页图片地址（n 从 0 开始） */
    slideUrl(id, index) {
      return talentPptSlideUrl(id, index)
    },
    reloadPreview() {
      const item = this.activeItem
      if (item) this.openPreview(item)
    },
    async removeActive() {
      const item = this.activeItem
      if (!item) return
      try {
        await this.$confirm(`确认删除「${item.fileName}」？删除后不可恢复。`, '删除 PPT', {
          type: 'warning'
        })
      } catch {
        return
      }
      this.deleting = true
      try {
        await deleteTalentPpt(item.id)
        this.$message.success('已删除')
        this.activeId = ''
        this.slideCount = 0
        this.$emit('changed')
        await this.load()
      } catch (e) {
        this.$message.error(e.message || '删除失败')
      } finally {
        this.deleting = false
      }
    },
    async downloadActive() {
      const item = this.activeItem
      if (!item) return
      this.downloading = true
      try {
        // 走带登录态的请求，避免 window.open 丢 X-Budget-Fv-Auth 被 401
        await downloadTalentPptFile(item)
      } catch (e) {
        this.$message.error(await this.readErrorAsync(e))
      } finally {
        this.downloading = false
      }
    },
    readError(e) {
      // 预览走 ArrayBuffer、下载走 Blob，错误体都是二进制，先解码再取 message
      const raw = e?.response?.data
      if (raw instanceof ArrayBuffer) {
        try {
          const text = new TextDecoder('utf-8').decode(new Uint8Array(raw))
          const parsed = JSON.parse(text)
          if (parsed?.message) return parsed.message
        } catch {
          /* ignore */
        }
      }
      if (e?.response?.status === 404) return 'PPT 不存在或已被删除'
      if (e?.response?.status === 401) return '登录已失效，请重新登录后再试'
      return e?.message || '读取 PPT 失败'
    },
    /**
     * 异步版：Blob 形式的错误体要 await text() 才能读到内容。
     * 后端返回的是 {"code":404,"message":"PPT 不存在..."}，解出来给用户看。
     */
    async readErrorAsync(e) {
      const raw = e?.response?.data
      if (raw instanceof Blob) {
        try {
          const text = await raw.text()
          const parsed = JSON.parse(text)
          if (parsed?.message) return String(parsed.message)
        } catch {
          /* ignore */
        }
      }
      return this.readError(e)
    },
    /** 只测量并写入宽度（换图预览不需要重建组件，保留供后续按需使用） */
    measureStageOnly() {
      const el = this.$refs.stageRef
      if (!el) return
      const cs = window.getComputedStyle(el)
      const raw = el.clientWidth - (parseFloat(cs.paddingLeft) || 0) - (parseFloat(cs.paddingRight) || 0)
      if (raw < 200) return
      this.stageWidth = Math.floor(raw)
    }
  }
}
</script>

<style scoped>
.tp-root {
  display: flex;
  flex-direction: row;   /* 左右分栏：左清单 + 右预览 */
  flex: 1 1 auto;
  min-width: 0;
  min-height: 0;
  height: 100%;
  gap: 0;
  overflow: hidden;
  background: #f6f8fa;
}

/* ── 左侧清单：窄屏自动收窄，把宽度让给 PPT ── */
.tp-side {
  display: flex;
  flex-direction: column;
  flex-shrink: 0;
  width: 260px;
  max-width: 34vw;
  min-height: 0;
  padding: 12px 12px 0;
  background: #fff;
  border-right: 1px solid #e3e9ee;
  box-sizing: border-box;
}
.tp-side-head {
  display: flex;
  align-items: baseline;
  justify-content: space-between;
  padding: 0 2px 8px;
}
.tp-side-title { font-size: 13px; font-weight: 700; color: #2f4a5a; }
.tp-side-count { font-size: 12px; color: #8a9aa6; }

.tp-file-input { display: none; }
.tp-upload-btn { width: 100%; }
.tp-side-tip {
  margin: 8px 2px 10px;
  font-size: 11.5px;
  line-height: 1.6;
  color: #a0aeb8;
}

.tp-list {
  flex: 1;
  min-height: 120px;
  overflow-y: auto;
  padding-bottom: 12px;
}
.tp-item {
  display: flex;
  align-items: flex-start;
  gap: 8px;
  padding: 8px 9px;
  margin-bottom: 6px;
  border: 1px solid #e3eaef;
  border-radius: 7px;
  background: #fbfdfe;
  cursor: pointer;
  transition: border-color 0.12s ease, background 0.12s ease;
}
.tp-item:hover { border-color: #b9d6e8; background: #f4fafd; }
.tp-item.is-active {
  border-color: #7fb4d6;
  background: #eef7fd;
  box-shadow: inset 3px 0 0 #4b8fc0;
}
.tp-item-icon {
  flex-shrink: 0;
  margin-top: 1px;
  padding: 1px 4px;
  font-size: 9px;
  font-weight: 700;
  color: #b5651d;
  background: #fdf1e3;
  border-radius: 3px;
  line-height: 14px;
}
.tp-item-main { display: flex; flex-direction: column; min-width: 0; gap: 2px; }
.tp-item-name {
  font-size: 12.5px;
  color: #24333d;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}
.tp-item-meta {
  font-size: 11px;
  color: #96a5af;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}
.tp-empty {
  padding: 18px 10px;
  font-size: 12px;
  line-height: 1.7;
  color: #a9b7bf;
  text-align: center;
}
.tp-empty-err { margin-bottom: 8px; color: #c0453b; word-break: break-all; }

/* ── 右侧预览 ── */
.tp-main {
  display: flex;
  flex-direction: column;
  flex: 1;
  min-width: 0;
  min-height: 0;
}
.tp-placeholder {
  display: flex;
  flex: 1;
  flex-direction: column;
  align-items: center;
  justify-content: center;
  gap: 6px;
}
.tp-placeholder-title { font-size: 15px; font-weight: 600; color: #7b8f9c; }
.tp-placeholder-desc { font-size: 12.5px; color: #a9b7bf; }

.tp-main-bar {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 12px;
  flex-shrink: 0;
  padding: 8px 16px;
  background: #fff;
  border-bottom: 1px solid #e3e9ee;
}
.tp-main-name {
  min-width: 0;
  font-size: 13px;
  font-weight: 600;
  color: #33495a;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}
.tp-main-actions { display: flex; flex-shrink: 0; gap: 8px; }
.tp-main-actions :deep(.el-button + .el-button) { margin-left: 0; }

.tp-stage {
  flex: 1;
  min-height: 0;
  /* 只允许上下滚动：左右不滑动 */
  overflow-y: auto;
  overflow-x: hidden;
  padding: 12px 16px 18px;
  background: #eef1f4;
}

/* 逐页图片：宽度撑满容器（不出现横向滚动），高度按比例自适应 */
.tp-slides { display: flex; flex-direction: column; gap: 12px; }
.tp-slide {
  display: block;
  width: 100%;
  height: auto;
  border-radius: 4px;
  background: #fff;
  box-shadow: 0 1px 4px rgba(31, 45, 56, 0.12);
}
.tp-empty-stage {
  padding: 40px 16px; text-align: center;
  font-size: 13px; color: #8a9aa6;
}
.tp-rendering-bar {
  margin: 0 0 10px; padding: 6px 12px; border-radius: 6px;
  font-size: 12px; color: #2b6f9e; background: #eaf4fb;
}

.tp-error {
  max-width: 560px;
  margin: 40px auto;
  padding: 18px 20px;
  background: #fff;
  border: 1px solid #f0d6d2;
  border-radius: 8px;
}
.tp-error-title { font-size: 14px; font-weight: 700; color: #c0453b; }
.tp-error-desc { margin-top: 8px; font-size: 12.5px; line-height: 1.7; color: #6b5a58; word-break: break-all; }
.tp-error-tip { margin-top: 10px; font-size: 12px; line-height: 1.7; color: #a99b98; }
</style>
