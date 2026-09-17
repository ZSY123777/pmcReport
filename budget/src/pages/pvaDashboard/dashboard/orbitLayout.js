/**
 * 7 槽椭圆环：上后小、下前大；位置以槽位椭圆为主，3D 投影仅轻量微调
 */

const STAGE_CX = 50
const GLOBE_CY = 42
const GLOBE_HALF = 9
const GLOBE_TOP = GLOBE_CY - GLOBE_HALF
const GLOBE_BOTTOM = GLOBE_CY + GLOBE_HALF
const GLOBE_HALF_W = 13
const STAGE_TOP_MIN = 5

const RING_RX = 42
const RING_RY_TOP = 26
const RING_RY_BOT = 36

const INWARD_PULL = 0.03
const SIDE_LIFT = 5
const BACK_LIFT = 4
const FRONT_DROP = 2

export const SLOT_STEP = (Math.PI * 2) / 7
export const SLOT_ORIGIN = -Math.PI / 2

export const MODULE_SLOTS = {
  consume: 0,
  fee: 1,
  top: 2,
  budget: 3,
  stockForm: 4,
  group: 5,
  month: 6
}

export function orbitSlotXYZ(moduleId, radius) {
  const slot = MODULE_SLOTS[moduleId]
  if (slot === undefined) return null
  const angle = SLOT_ORIGIN + slot * SLOT_STEP
  const sinA = Math.sin(angle)
  const cosA = Math.cos(angle)
  const ry = sinA >= 0 ? 0.52 : 0.28
  let y = -sinA * radius * ry
  if (sinA < 0) y = Math.min(y, radius * 0.28)
  return {
    x: radius * cosA,
    y,
    z: radius * sinA
  }
}

function panelAngle(lay) {
  return Math.atan2(
    (lay.sy ?? GLOBE_CY / 100) - GLOBE_CY / 100,
    (lay.sx ?? 0.5) - STAGE_CX / 100
  )
}

function ringY(sinA) {
  if (sinA >= 0) return GLOBE_CY + sinA * RING_RY_BOT
  return GLOBE_CY + sinA * RING_RY_TOP
}

function projectXY(lay) {
  return {
    x: 1 + lay.sx * 98,
    y: 4 + lay.sy * 90
  }
}

export function resolveOrbitRotation(layout) {
  const ref = layout?.consume
  if (!ref) return 0
  const base = SLOT_ORIGIN + MODULE_SLOTS.consume * SLOT_STEP
  return panelAngle(ref) - base
}

export function computePanelsFromTheta(orbitTheta, meta = {}) {
  const result = {}
  Object.keys(MODULE_SLOTS).forEach((moduleId) => {
    const m = meta[moduleId] || {}
    result[moduleId] = computePanelTarget(
      {
        depth: m.depth ?? 0.4,
        behindGlobe: !!m.behindGlobe,
        sx: m.sx,
        sy: m.sy
      },
      moduleId,
      orbitTheta
    )
  })
  return result
}

export function computePanelTarget(lay, moduleId = '', orbitRot = 0) {
  if (!lay) return null

  const d = lay.depth ?? 0.4
  const behindGlobe = !!lay.behindGlobe
  const slot = MODULE_SLOTS[moduleId] ?? 0
  const angle = SLOT_ORIGIN + slot * SLOT_STEP + orbitRot
  const sinA = Math.sin(angle)
  const cosA = Math.cos(angle)

  let px = STAGE_CX + cosA * RING_RX
  let py = ringY(sinA)

  px += (STAGE_CX - px) * INWARD_PULL
  const pullY = sinA < 0 ? INWARD_PULL * 0.25 : INWARD_PULL
  py += (GLOBE_CY - py) * pullY

  const sideFactor = Math.pow(Math.abs(cosA), 0.72)
  py -= SIDE_LIFT * sideFactor

  if (sinA < 0) {
    py -= BACK_LIFT * Math.pow(Math.abs(sinA), 0.85)
    if (Math.abs(cosA) < 0.42) {
      py -= 5 * Math.pow(Math.abs(sinA), 0.65)
    }
  } else if (sinA > 0) {
    py += FRONT_DROP * Math.pow(sinA, 0.9)
  }

  const frontness = (sinA + 1) / 2
  const behindLayer = sinA < 0

  let w
  let h

  if (behindLayer) {
    w = 15 + frontness * 8
    h = 13 + frontness * 7
  } else {
    const rank = Math.pow(frontness * 0.74 + d * 0.26, 1.04)
    w = 20 + rank * 28
    h = 17 + rank * 24
    if (frontness > 0.68 && d > 0.35) {
      const boost = (frontness - 0.68) / 0.32
      w += boost * 8
      h += boost * 7
    }
    if (sinA > 0.55) {
      const low = (sinA - 0.55) / 0.45
      w += low * 5
      h += low * 6
    }
    w = Math.min(w, 46)
    h = Math.min(h, 38)
    if (behindGlobe) {
      w *= 0.93
      h *= 0.93
    }
    if (sinA > 0.42 && Math.abs(cosA) < 0.34) {
      w = Math.min(w, 40)
      h = Math.min(h, 32)
    }
  }

  let panelTop = py - h / 2

  if (lay.sx != null && lay.sy != null) {
    const proj = projectXY(lay)
    if (behindLayer) {
      const t = 0.18
      px = px * (1 - t) + proj.x * t
      const ellipseTop = py - h / 2
      const projTop = proj.y - h * 0.22 - 2
      panelTop = ellipseTop * (1 - t) + projTop * t
      py = panelTop + h / 2
    } else {
      const t = 0.08 + frontness * 0.1
      px = px * (1 - t) + proj.x * t
      py = py * (1 - t) + (proj.y + h * 0.04) * t
      panelTop = py - h / 2
    }
  }

  if (!behindLayer && sinA > 0.5) {
    const push = ((sinA - 0.5) / 0.5) * 4
    py += push
    panelTop = py - h / 2
  }

  if (!behindLayer && sinA > 0.42 && Math.abs(cosA) < 0.34) {
    const minTop = GLOBE_BOTTOM + 0.8
    if (panelTop < minTop) {
      panelTop = minTop
      py = panelTop + h / 2
    }
  }

  // 仅后半球顶部居中：上移避让地球，前方大面板不动
  if (behindLayer && sinA < -0.35 && Math.abs(cosA) < 0.4) {
    const topBack = Math.pow((Math.abs(sinA) - 0.35) / 0.65, 0.75)
    const centerBias = 1 - Math.abs(cosA) / 0.4
    py -= 5 + topBack * 5 + centerBias * 4
    panelTop = py - h / 2

    const visualGlobeTop = 25
    const overGlobeX = Math.abs(px - STAGE_CX) < GLOBE_HALF_W + w * 0.18
    if (overGlobeX && panelTop + h > visualGlobeTop) {
      panelTop = visualGlobeTop - h - 2
      py = panelTop + h / 2
    }
  }

  const zIndex = behindLayer
    ? Math.round(12 + frontness * 10)
    : Math.round(28 + frontness * 36 + d * 12)

  return {
    left: clamp(px - w / 2, 0.2, 99.5 - w),
    top: clamp(panelTop, STAGE_TOP_MIN, 99.2 - h),
    width: w,
    height: h,
    opacity: behindLayer ? 0.7 : 0.84 + frontness * 0.16,
    scale: behindLayer ? 0.9 : 0.94 + frontness * 0.08,
    zIndex,
    depth: d,
    frontness,
    sinA,
    behindGlobe,
    behindLayer
  }
}

export function expandedPanelStyle() {
  return {
    position: 'absolute',
    left: '6%',
    top: '10%',
    width: '88%',
    height: '82%',
    zIndex: 55,
    opacity: 1,
    visibility: 'visible',
    pointerEvents: 'auto',
    transition: 'opacity 0.18s ease-out'
  }
}

export function hiddenPanelStyle() {
  return {
    visibility: 'hidden',
    pointerEvents: 'none',
    opacity: 0
  }
}

export function lerpPanel(prev, target, t = 0.16) {
  if (!target) return prev
  if (!prev) return { ...target }

  const keys = ['left', 'top', 'width', 'height', 'depth', 'frontness', 'opacity', 'scale', 'sinA']
  const next = {
    ...prev,
    behindGlobe: target.behindGlobe,
    behindLayer: target.behindLayer
  }
  keys.forEach((k) => {
    if (target[k] !== undefined) {
      next[k] = prev[k] + (target[k] - prev[k]) * t
    }
  })
  next.zIndex = target.zIndex
  return next
}

export function formatPanelStyle(s) {
  if (!s) return { visibility: 'hidden', pointerEvents: 'none' }
  if (s.width < 3) {
    return {
      display: 'none',
      visibility: 'hidden',
      pointerEvents: 'none',
      opacity: 0
    }
  }
  const scale = s.scale ?? 1
  const originY = s.behindLayer ? 'center top' : 'center bottom'
  return {
    position: 'absolute',
    left: `${s.left}%`,
    top: `${s.top}%`,
    width: `${s.width}%`,
    height: `${s.height}%`,
    opacity: s.opacity ?? 1,
    zIndex: s.zIndex,
    visibility: 'visible',
    pointerEvents: 'auto',
    transform: `translate3d(0,0,0) scale(${scale})`,
    transformOrigin: `center ${originY}`,
    filter: s.behindLayer ? 'brightness(0.88) saturate(0.9)' : 'none',
    transition: 'opacity 0.18s ease-out',
    backfaceVisibility: 'hidden'
  }
}

function clamp(v, min, max) {
  return Math.min(max, Math.max(min, v))
}
