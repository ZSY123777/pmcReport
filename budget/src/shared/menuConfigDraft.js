/**
 * 菜单配置草稿：只落在当前浏览器标签页（sessionStorage），关掉浏览器/标签页即丢弃。
 *
 * 语义：
 * - 菜单配置页里改标题、排序、增删、移动 → 立即写草稿，并 postMessage 通知外层 Main.vue 重渲染侧栏；
 *   此时只有本浏览器这一个标签看到改动，数据库不变，别人不受影响。
 * - 点「保存生效」→ 写库 + 清草稿 + 通知外层改回服务器配置，其他人刷新后才看到。
 * - 没保存就关浏览器 → sessionStorage 消失，回到改动之前。
 *
 * sessionStorage 按「顶层标签页 + 同源」隔离：同一标签里的菜单配置 iframe 与外层 Main.vue 共享同一份。
 */
import { fetchMenuConfig } from './menuConfigApi'

const DRAFT_KEY = 'pmc:menuConfig:draft:main'

/** 配置页 → 外层 Main.vue：草稿有变化，侧栏按草稿重渲染 */
export const MENU_DRAFT_MSG = 'pmc-menu-config-draft'
/** 配置页 → 外层 Main.vue：草稿已写库或已放弃，侧栏改回服务器配置 */
export const MENU_APPLIED_MSG = 'pmc-menu-config-applied'

function storage() {
  try {
    return window.sessionStorage
  } catch (_) {
    return null
  }
}

/** 读草稿（无草稿或格式不对返回 null） */
export function readMenuDraft() {
  const store = storage()
  if (!store) return null
  try {
    const raw = store.getItem(DRAFT_KEY)
    if (!raw) return null
    const parsed = JSON.parse(raw)
    return parsed && Array.isArray(parsed.groups) ? parsed : null
  } catch (_) {
    return null
  }
}

/** 写草稿（仅本标签页） */
export function writeMenuDraft(config) {
  const store = storage()
  if (!store) return
  try {
    store.setItem(DRAFT_KEY, JSON.stringify(config))
  } catch (_) {
    /* 隐私模式 / 超配额：草稿退化为「只在当前页面内生效」 */
  }
}

/** 清草稿 */
export function clearMenuDraft() {
  const store = storage()
  if (!store) return
  try {
    store.removeItem(DRAFT_KEY)
  } catch (_) {
    /* ignore */
  }
}

export function hasMenuDraft() {
  return !!readMenuDraft()
}

/** 查看用配置：本标签页有草稿先看草稿（只影响本浏览器），否则读库 */
export async function loadMenuConfigForView() {
  const draft = readMenuDraft()
  if (draft) return draft
  return fetchMenuConfig()
}

function postToParent(payload) {
  if (typeof window === 'undefined') return
  const parent = window.parent
  if (!parent || parent === window) return
  try {
    parent.postMessage(payload, window.location.origin)
  } catch (_) {
    /* ignore */
  }
}

/** 草稿变化：落 sessionStorage + 通知外层侧栏立即重渲染 */
export function broadcastMenuDraft(config) {
  writeMenuDraft(config)
  postToParent({ type: MENU_DRAFT_MSG, config })
}

/** 草稿已作废（写库成功 / 放弃草稿）：通知外层按服务器配置重载 */
export function broadcastMenuApplied() {
  postToParent({ type: MENU_APPLIED_MSG })
}
