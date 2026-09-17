/** 各模块迷你星球配色（非纯色，带条纹/大气感） */
export const PLANET_THEMES = {
  consume: {
    name: 'Mars',
    base: '#b84a38',
    dark: '#7a2a1e',
    light: '#e08068',
    highlight: '#f0a890',
    ring: false
  },
  top: {
    name: 'Neptune',
    base: '#2868b0',
    dark: '#143870',
    light: '#58a8e8',
    highlight: '#88d0ff',
    ring: false
  },
  group: {
    name: 'Earth',
    base: '#2a78b0',
    dark: '#1a4878',
    light: '#48a878',
    highlight: '#90d0f0',
    ring: false
  },
  budget: {
    name: 'Saturn',
    base: '#c8a050',
    dark: '#907028',
    light: '#e8c878',
    highlight: '#fff0b0',
    ring: true,
    ringColor: '#d8b868'
  },
  stockForm: {
    name: 'Jupiter',
    base: '#c08040',
    dark: '#885020',
    light: '#e0a860',
    highlight: '#f0d090',
    ring: false
  },
  month: {
    name: 'Violet',
    base: '#6848b0',
    dark: '#402878',
    light: '#9878e0',
    highlight: '#c0a8f8',
    ring: false
  },
  fee: {
    name: 'Venus',
    base: '#b84888',
    dark: '#782858',
    light: '#e078a8',
    highlight: '#f8b0d0',
    ring: false
  }
}

/** 在 canvas 上绘制迷你星球贴图 */
export function paintPlanetCanvas(ctx, size, theme) {
  const cx = size / 2
  const cy = size / 2
  const r = size * 0.44

  ctx.clearRect(0, 0, size, size)

  const grd = ctx.createRadialGradient(cx - r * 0.3, cy - r * 0.35, r * 0.1, cx, cy, r)
  grd.addColorStop(0, theme.highlight)
  grd.addColorStop(0.35, theme.light)
  grd.addColorStop(0.7, theme.base)
  grd.addColorStop(1, theme.dark)
  ctx.fillStyle = grd
  ctx.beginPath()
  ctx.arc(cx, cy, r, 0, Math.PI * 2)
  ctx.fill()

  ctx.save()
  ctx.beginPath()
  ctx.arc(cx, cy, r, 0, Math.PI * 2)
  ctx.clip()

  for (let i = 0; i < 5; i++) {
    const y = cy - r + (i + 0.5) * (r * 2 / 5)
    const bandH = r * 0.18 + (i % 2) * r * 0.06
    ctx.fillStyle = i % 2 === 0 ? theme.dark : theme.light
    ctx.globalAlpha = 0.35 + (i % 3) * 0.1
    ctx.fillRect(cx - r, y - bandH / 2, r * 2, bandH)
  }
  ctx.globalAlpha = 1

  if (theme.name === 'Earth') {
    ctx.fillStyle = theme.light
    ctx.globalAlpha = 0.55
    ctx.beginPath()
    ctx.ellipse(cx - r * 0.15, cy + r * 0.05, r * 0.35, r * 0.22, -0.3, 0, Math.PI * 2)
    ctx.fill()
    ctx.beginPath()
    ctx.ellipse(cx + r * 0.2, cy - r * 0.2, r * 0.2, r * 0.14, 0.4, 0, Math.PI * 2)
    ctx.fill()
    ctx.globalAlpha = 1
  }

  ctx.restore()

  const atmo = ctx.createRadialGradient(cx, cy, r * 0.85, cx, cy, r * 1.05)
  atmo.addColorStop(0, 'rgba(255,255,255,0)')
  atmo.addColorStop(0.7, 'rgba(200,230,255,0.15)')
  atmo.addColorStop(1, 'rgba(150,200,255,0.35)')
  ctx.fillStyle = atmo
  ctx.beginPath()
  ctx.arc(cx, cy, r * 1.05, 0, Math.PI * 2)
  ctx.fill()
}
