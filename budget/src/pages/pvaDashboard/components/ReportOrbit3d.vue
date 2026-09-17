<template>
  <div
    ref="host"
    class="orbit-host"
    @pointerdown="onPointerDown"
    @pointermove="onPointerMove"
    @pointerup="onPointerUp"
    @pointerleave="onPointerUp"
    @pointercancel="onPointerUp"
  ></div>
</template>

<script>
import * as THREE from 'three'
import { GLOBE_ASSETS } from '../dashboard/globeAssets'
import { MODULE_SLOTS, orbitSlotXYZ } from '../dashboard/orbitLayout'
import { PLANET_THEMES, paintPlanetCanvas } from '../dashboard/planetStyles'

const GLOBE_R = 0.44
const GLOBE_Y = 1.16
const GLOBE_LOOK_BIAS = 0.4
const ORBIT_R = 1.34
const LAYOUT_EMIT_MS = 180
const IDLE_FRAME_MS = 72
const PAUSED_FRAME_MS = 250

export default {
  name: 'ReportOrbit3d',
  props: {
    nodes: { type: Array, default: () => [] },
    activeId: { type: String, default: '' },
    kpi: { type: Object, default: () => ({}) },
    paused: { type: Boolean, default: false }
  },
  emits: ['select', 'focus', 'depths', 'layout', 'dragging', 'orbit-angle'],
  data() {
    return {
      focusedId: '',
      orbitTheta: 0,
      orbitPhi: 0.18,
      _depthEmitAt: 0,
      _snapTarget: null,
      _snapTargetPhi: null,
      _dragging: false,
      _dragX: 0,
      _dragY: 0,
      _dragTheta: 0,
      _dragPhi: 0,
      _pointerDownX: 0,
      _pointerDownY: 0,
      _didDrag: false,
      _dragNotified: false,
      _vec: null
    }
  },
  watch: {
    nodes: { deep: true, handler() { this.rebuildNodes() } }
  },
  mounted() {
    this.initScene()
    this._ro = new ResizeObserver(() => this.resize())
    this._ro.observe(this.$refs.host)
  },
  beforeUnmount() {
    this._ro?.disconnect()
    if (this._raf) cancelAnimationFrame(this._raf)
    this._disposeGroup(this.carouselGroup)
    this._disposeGroup(this.orbitTracksGroup)
    this._disposeGroup(this.panelCarousel)
    this._disposeGroup(this.globeGroup)
    this.renderer?.dispose()
  },
  methods: {
    initScene() {
      const host = this.$refs.host
      const w = host.clientWidth || 600
      const h = host.clientHeight || 400

      this.scene = new THREE.Scene()
      this.scene.fog = new THREE.Fog(0xd8eef8, 8, 22)
      this._vec = new THREE.Vector3()

      this.camera = new THREE.PerspectiveCamera(40, w / h, 0.1, 50)
      this.camera.position.set(0, GLOBE_Y + 0.02, 3.55)
      this.camera.lookAt(0, GLOBE_Y - GLOBE_LOOK_BIAS, 0)

      this.renderer = new THREE.WebGLRenderer({ antialias: true, alpha: true })
      this.renderer.setPixelRatio(Math.min(window.devicePixelRatio, 1.25))
      this.renderer.setSize(w, h)
      this.renderer.setClearColor(0x000000, 0)
      host.appendChild(this.renderer.domElement)

      this.raycaster = new THREE.Raycaster()
      this.pointer = new THREE.Vector2()

      this.scene.add(new THREE.AmbientLight(0xffffff, 1))
      const sun = new THREE.DirectionalLight(0xffffff, 0.6)
      sun.position.set(4, 9, 5)
      this.scene.add(sun)
      const fill = new THREE.DirectionalLight(0xc8ecff, 0.4)
      fill.position.set(-3, 5, -2)
      this.scene.add(fill)

      this.globeGroup = new THREE.Group()
      this.globeGroup.position.y = GLOBE_Y
      this.scene.add(this.globeGroup)
      this._buildGlobe()

      this.panelCarousel = new THREE.Group()
      this.panelCarousel.position.y = GLOBE_Y
      this.scene.add(this.panelCarousel)

      this.carouselGroup = new THREE.Group()
      this.panelCarousel.add(this.carouselGroup)
      this._buildOrbitTracks()

      this.nodeEntries = []
      this.rebuildNodes()
      this.animate()
      this._emitOrbitAngle()
    },
    _emitOrbitAngle() {
      if (this.paused) return
      const proj = {}
      this.nodeEntries?.forEach((entry) => {
        const wp = entry.worldPos || this._worldPos(entry)
        const s = this._screenFromWorld(wp)
        proj[entry.id] = { sx: s.sx, sy: s.sy }
      })
      this.$emit('orbit-angle', { theta: this.orbitTheta, phi: this.orbitPhi, proj })
    },
    _buildGlobe() {
      const earthMat = new THREE.MeshPhongMaterial({
        color: 0x4a9fd8,
        specular: new THREE.Color(0x446688),
        shininess: 18
      })
      this.earthMesh = new THREE.Mesh(new THREE.SphereGeometry(GLOBE_R, 72, 54), earthMat)
      this.earthMesh.userData = { globeClickable: true }
      this.globeGroup.add(this.earthMesh)

      const loader = new THREE.TextureLoader()
      loader.setCrossOrigin('anonymous')
      loader.load(GLOBE_ASSETS.earthMap, (tex) => {
        earthMat.map = tex
        earthMat.color.set(0xffffff)
        earthMat.needsUpdate = true
      })
      loader.load(GLOBE_ASSETS.bumpMap, (tex) => {
        earthMat.bumpMap = tex
        earthMat.bumpScale = 0.035
        earthMat.needsUpdate = true
      })
      loader.load(GLOBE_ASSETS.specMap, (tex) => {
        earthMat.specularMap = tex
        earthMat.needsUpdate = true
      })

      const atmo = new THREE.Mesh(
        new THREE.SphereGeometry(GLOBE_R * 1.1, 48, 36),
        new THREE.MeshStandardMaterial({
          color: 0x98e4ff,
          emissive: 0x58c8f0,
          emissiveIntensity: 0.22,
          transparent: true,
          opacity: 0.12,
          side: THREE.BackSide,
          depthWrite: false
        })
      )
      atmo.userData = { globeClickable: true }
      this.globeGroup.add(atmo)

    },
    _buildOrbitTracks() {
      this.orbitTracksGroup = new THREE.Group()

      const ring = new THREE.Mesh(
        new THREE.TorusGeometry(ORBIT_R, 0.012, 12, 160),
        new THREE.MeshBasicMaterial({
          color: 0xc8ecff,
          transparent: true,
          opacity: 0.34,
          side: THREE.DoubleSide
        })
      )
      ring.rotation.x = Math.PI / 2
      this.orbitTracksGroup.add(ring)

      this.panelCarousel.add(this.orbitTracksGroup)
    },
    _orbitAnchor(node) {
      const p = orbitSlotXYZ(node.id, ORBIT_R)
      if (!p) return null
      return new THREE.Vector3(p.x, p.y, p.z)
    },
    rebuildNodes() {
      if (!this.carouselGroup) return
      this._disposeGroup(this.carouselGroup)
      this.carouselGroup = new THREE.Group()
      this.panelCarousel.add(this.carouselGroup)
      this.nodeEntries = []

      const list = (this.nodes || []).filter((node) => MODULE_SLOTS[node.id] !== undefined)
      list.forEach((node) => {
        const anchor = this._orbitAnchor(node)
        if (!anchor) return
        const group = new THREE.Group()
        group.userData = { id: node.id, clickable: true }
        group.position.copy(anchor)

        this._buildMiniPlanet(group, node)

        const theme = PLANET_THEMES[node.id] || PLANET_THEMES.group
        const lineGeo = new THREE.BufferGeometry().setFromPoints([
          anchor.clone().negate(),
          new THREE.Vector3(0, 0, 0)
        ])
        const line = new THREE.Line(
          lineGeo,
          new THREE.LineBasicMaterial({
            color: theme.light,
            transparent: true,
            opacity: 0.36,
            linewidth: 1
          })
        )
        group.add(line)

        this.carouselGroup.add(group)
        this.nodeEntries.push({ id: node.id, group, anchor: anchor.clone() })
      })
    },
    _planetTexture(moduleId) {
      const theme = PLANET_THEMES[moduleId] || PLANET_THEMES.group
      const size = 128
      const canvas = document.createElement('canvas')
      canvas.width = size
      canvas.height = size
      paintPlanetCanvas(canvas.getContext('2d'), size, theme)
      const tex = new THREE.CanvasTexture(canvas)
      tex.minFilter = THREE.LinearFilter
      if (!this._planetTexCache) this._planetTexCache = {}
      this._planetTexCache[moduleId] = tex
      return tex
    },
    _buildMiniPlanet(group, node) {
      const theme = PLANET_THEMES[node.id] || PLANET_THEMES.group
      const id = node.id
      const tex = this._planetTexture(id)
      const body = new THREE.Mesh(
        new THREE.SphereGeometry(0.082, 20, 16),
        new THREE.MeshStandardMaterial({
          map: tex,
          metalness: 0.08,
          roughness: 0.62,
          emissive: new THREE.Color(theme.dark),
          emissiveIntensity: 0.08
        })
      )
      body.userData = { id, clickable: true }
      group.add(body)

      if (theme.ring) {
        const ring = new THREE.Mesh(
          new THREE.TorusGeometry(0.11, 0.012, 8, 32),
          new THREE.MeshStandardMaterial({
            color: theme.ringColor || theme.light,
            emissive: new THREE.Color(theme.ringColor || theme.light),
            emissiveIntensity: 0.25,
            metalness: 0.3,
            roughness: 0.5,
            transparent: true,
            opacity: 0.85,
            side: THREE.DoubleSide
          })
        )
        ring.rotation.x = Math.PI / 2.3
        ring.userData = { id, clickable: true }
        group.add(ring)
      }
    },
    _worldPos(entry) {
      entry.group.getWorldPosition(this._vec)
      return this._vec.clone()
    },
    _depthFromWorld(worldPos) {
      const center = new THREE.Vector3(0, GLOBE_Y, 0)
      const outward = worldPos.clone().sub(center).normalize()
      const toCam = this.camera.position.clone().sub(worldPos).normalize()
      const facing = outward.dot(toCam)
      return Math.max(0, Math.min(1, (facing + 0.15) / 1.15))
    },
    _behindGlobe(worldPos) {
      const center = new THREE.Vector3(0, GLOBE_Y, 0)
      const outward = worldPos.clone().sub(center).normalize()
      const toCam = this.camera.position.clone().sub(center).normalize()
      return outward.dot(toCam) < 0.12
    },
    _screenFromWorld(worldPos) {
      const ndc = worldPos.clone().project(this.camera)
      return {
        sx: (ndc.x + 1) / 2,
        sy: (-ndc.y + 1) / 2,
        depth: this._depthFromWorld(worldPos)
      }
    },
    _updateNodePositions(dt = 1) {
      if (!this.paused) this.globeGroup.rotation.y += 0.0002 * dt
      this.panelCarousel.rotation.y = this.orbitTheta
      this.panelCarousel.rotation.x = this.orbitPhi
      this.nodeEntries.forEach((entry) => {
        const wp = this._worldPos(entry)
        entry.worldPos = wp
        entry.currentDepth = this._depthFromWorld(wp)
      })
    },
    _updateFocus() {
      const depths = { kpi: 0.8 }
      let focusId = ''
      let best = 0.42

      this.nodeEntries.forEach((entry) => {
        const d = entry.currentDepth ?? 0.35
        depths[entry.id] = d
        if (d > best) {
          best = d
          focusId = entry.id
        }
      })

      if (!this._dragging && focusId !== this.focusedId) {
        this.focusedId = focusId
        this.$emit('focus', focusId)
      }

      const layout = {}
      this.nodeEntries.forEach((entry) => {
        const wp = entry.worldPos || this._worldPos(entry)
        const screen = this._screenFromWorld(wp)
        layout[entry.id] = {
          depth: depths[entry.id] ?? screen.depth,
          behindGlobe: this._behindGlobe(wp),
          sx: screen.sx,
          sy: screen.sy,
          x: wp.x,
          y: wp.y,
          z: wp.z
        }
      })
      if (!this.paused) {
        this._pendingLayout = layout
        const now = performance.now()
        const layoutInterval = this._dragging ? 0 : LAYOUT_EMIT_MS
        if (!this._lastLayoutEmit || now - this._lastLayoutEmit >= layoutInterval) {
          this._lastLayoutEmit = now
          this.$emit('layout', layout)
        }

        if (!this._dragging) {
          const nowMs = Date.now()
          if (nowMs - this._depthEmitAt > 120) {
            this._depthEmitAt = nowMs
            this.$emit('depths', depths)
          }
        }
      }

      const active = this.activeId || focusId
      const scaleLerp = this._dragging ? 0.22 : 0.07
      this.nodeEntries.forEach((entry) => {
        const d = depths[entry.id] ?? 0.32
        const isActive = entry.id === active
        const wp = entry.worldPos || this._worldPos(entry)
        const screen = this._screenFromWorld(wp)
        let vertScale = 1
        if (screen.sy < 0.38) {
          vertScale = 0.55 + screen.sy * 0.85
        }
        const target = (0.64 + d * 0.52 + (isActive ? 0.06 : 0)) * vertScale
        if (entry._scaleV === undefined) entry._scaleV = target
        entry._scaleV += (target - entry._scaleV) * scaleLerp
        entry.group.scale.setScalar(entry._scaleV)
      })
    },
    _snapToFront(id) {
      const entry = this.nodeEntries.find((e) => e.id === id)
      if (!entry) return
      const cam = this.camera.position.clone()
      cam.y -= GLOBE_Y
      const camA = Math.atan2(cam.z, cam.x)
      const nodeA = Math.atan2(entry.anchor.z, entry.anchor.x)
      let delta = camA - nodeA - this.orbitTheta
      delta = ((delta % (Math.PI * 2)) + Math.PI * 3) % (Math.PI * 2) - Math.PI
      this._snapTarget = this.orbitTheta + delta
      const targetPhi = -Math.asin(Math.max(-1, Math.min(1, entry.anchor.y / ORBIT_R))) * 0.42
      this._snapTargetPhi = targetPhi
      this._snapping = true
    },
    _pointerNdc(event) {
      const host = this.$refs.host
      const rect = host.getBoundingClientRect()
      this.pointer.x = ((event.clientX - rect.left) / rect.width) * 2 - 1
      this.pointer.y = -((event.clientY - rect.top) / rect.height) * 2 + 1
      this.raycaster.setFromCamera(this.pointer, this.camera)
    },
    _resolveHitId(hit) {
      let id = hit?.object?.userData?.id
      if (id) return id
      let p = hit?.object?.parent
      while (p && !id) {
        id = p.userData?.id
        p = p.parent
      }
      return id || ''
    },
    rotateNext() {
      if (this.paused) return
      const ids = (this.nodes || []).map((n) => n.id).filter(Boolean)
      if (!ids.length) return
      const current = this.focusedId && ids.includes(this.focusedId) ? this.focusedId : ids[0]
      const idx = ids.indexOf(current)
      const nextId = ids[(idx + 1) % ids.length]
      this._snapToFront(nextId)
      this.$emit('select', nextId)
    },
    rotateTo(id) {
      if (!id || this.paused) return
      this._snapToFront(id)
      this.$emit('select', id)
    },
    onPointerDown(event, captureEl) {
      if (this.paused) return
      this._dragging = true
      this._dragX = event.clientX
      this._dragY = event.clientY
      this._dragTheta = this.orbitTheta
      this._dragPhi = this.orbitPhi
      this._pointerDownX = event.clientX
      this._pointerDownY = event.clientY
      this._didDrag = false
      this._dragNotified = false
      this._snapping = false
      const cap = captureEl || this.$refs.host
      cap?.setPointerCapture?.(event.pointerId)
    },
    onPointerMove(event) {
      if (!this._dragging || this.paused) return
      const dx = event.clientX - this._dragX
      const dy = event.clientY - this._dragY
      if (Math.abs(event.clientX - this._pointerDownX) > 4 || Math.abs(event.clientY - this._pointerDownY) > 4) {
        if (!this._didDrag) {
          this._didDrag = true
          if (!this._dragNotified) {
            this._dragNotified = true
            this.$emit('dragging', true)
          }
        }
      }
      this.orbitTheta = this._dragTheta - dx * 0.005
      this.orbitPhi = Math.max(-0.18, Math.min(0.18, this._dragPhi - dy * 0.003))
      this._updateNodePositions(1)
      this._updateFocus()
      this._emitOrbitAngle()
      this.renderer?.render(this.scene, this.camera)
    },
    onPointerUp(event) {
      if (!this._dragging) return
      this._dragging = false
      if (this._dragNotified) this.$emit('dragging', false)
      this._dragNotified = false
      if (!this._didDrag) this.onHostClick(event)
    },
    onHostClick(event) {
      if (this.paused) return
      this._pointerNdc(event)
      const planetTargets = []
      this.nodeEntries.forEach((e) => {
        e.group.traverse((c) => { if (c.isMesh && c.userData.clickable) planetTargets.push(c) })
      })
      const planetHits = this.raycaster.intersectObjects(planetTargets, false)
      if (planetHits.length) {
        const id = this._resolveHitId(planetHits[0])
        if (id) this.rotateTo(id)
        return
      }
      const globeTargets = []
      this.globeGroup?.traverse((c) => {
        if (c.isMesh && c.userData.globeClickable) globeTargets.push(c)
      })
      const globeHits = this.raycaster.intersectObjects(globeTargets, false)
      if (globeHits.length) this.rotateNext()
    },
    _disposeGroup(group) {
      if (!group) return
      group.traverse((obj) => {
        if (obj.geometry) obj.geometry.dispose()
        if (obj.material) {
          if (obj.material.map) obj.material.map.dispose()
          if (Array.isArray(obj.material)) obj.material.forEach((m) => m.dispose())
          else obj.material.dispose()
        }
      })
      group.parent?.remove(group)
    },
    resize() {
      const host = this.$refs.host
      if (!host || !this.renderer || !this.camera) return
      const w = host.clientWidth
      const h = host.clientHeight
      if (!w || !h) return
      this.camera.aspect = w / h
      this.camera.updateProjectionMatrix()
      this.renderer.setSize(w, h)
    },
    animate() {
      this._raf = requestAnimationFrame(() => this.animate())

      const now = performance.now()
      const busy = this._dragging || this._snapping
      const dt = Math.min(2.5, (now - (this._lastFrameAt || now)) / 16.67) || 1
      this._lastFrameAt = now
      const idleMs = this.paused ? PAUSED_FRAME_MS : IDLE_FRAME_MS
      if (!busy && now - (this._lastRenderAt || 0) < idleMs) return
      this._lastRenderAt = now

      if (this._snapping && this._snapTarget !== null) {
        const diff = this._snapTarget - this.orbitTheta
        const phiDiff = this._snapTargetPhi !== null ? this._snapTargetPhi - this.orbitPhi : 0
        if (Math.abs(diff) < 0.0015 && Math.abs(phiDiff) < 0.0015) {
          this.orbitTheta = this._snapTarget
          if (this._snapTargetPhi !== null) this.orbitPhi = this._snapTargetPhi
          this._snapping = false
          this._snapTarget = null
          this._snapTargetPhi = null
        } else {
          this.orbitTheta += diff * 0.09
          if (this._snapTargetPhi !== null) this.orbitPhi += phiDiff * 0.09
        }
      } else if (!this.paused && !this._dragging) {
        this.orbitTheta += 0.00026 * dt
      }

      this._updateNodePositions(dt)
      this._updateFocus()
      this._emitOrbitAngle()

      if (!this.paused && this._dragging && this._pendingLayout) {
        this._lastLayoutEmit = now
        this.$emit('layout', this._pendingLayout)
      } else if (!this.paused && this._pendingLayout && now - (this._lastLayoutEmit || 0) >= LAYOUT_EMIT_MS) {
        this._lastLayoutEmit = now
        this.$emit('layout', this._pendingLayout)
      }

      this.renderer?.render(this.scene, this.camera)
    },
    unlock() {
      this._snapping = false
      this._snapTarget = null
      this._snapTargetPhi = null
    },
    snapToFront(id) {
      this._snapToFront(id)
    }
  }
}
</script>

<style scoped>
.orbit-host {
  width: 100%;
  height: 100%;
  cursor: grab;
  touch-action: none;
}
.orbit-host:active {
  cursor: grabbing;
}
.orbit-host :deep(canvas) {
  display: block;
  width: 100% !important;
  height: 100% !important;
  outline: none;
}
</style>
