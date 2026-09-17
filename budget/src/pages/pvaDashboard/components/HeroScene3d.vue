<template>
  <div ref="host" class="hero-scene-host" :title="hint"></div>
</template>

<script>
import * as THREE from 'three'
import { OrbitControls } from 'three/examples/jsm/controls/OrbitControls.js'

const BW = 1000000

function num(v) {
  const n = Number(String(v ?? '').replace(/,/g, ''))
  return Number.isFinite(n) ? n : 0
}

export default {
  name: 'HeroScene3d',
  props: {
    pillars: { type: Array, default: () => [] }
  },
  data() {
    return {
      hint: '拖拽旋转 · 滚轮缩放'
    }
  },
  watch: {
    pillars: {
      deep: true,
      handler() {
        this.rebuildBars()
      }
    }
  },
  mounted() {
    this.initScene()
    this._ro = new ResizeObserver(() => this.resize())
    this._ro.observe(this.$refs.host)
  },
  beforeUnmount() {
    this._ro?.disconnect()
    if (this._raf) cancelAnimationFrame(this._raf)
    this.controls?.dispose()
    this._disposeGroup(this.barsGroup)
    this._disposeGroup(this.cityGroup)
    this.platform?.geometry?.dispose()
    this.platform?.material?.dispose()
    this.ring?.geometry?.dispose()
    this.ring?.material?.dispose()
    this.grid?.geometry?.dispose()
    this.grid?.material?.dispose()
    this.renderer?.dispose()
  },
  methods: {
    initScene() {
      const host = this.$refs.host
      const w = host.clientWidth || 400
      const h = host.clientHeight || 280

      this.scene = new THREE.Scene()
      this.camera = new THREE.PerspectiveCamera(42, w / h, 0.1, 100)
      this.camera.position.set(7.2, 5.8, 7.2)

      this.renderer = new THREE.WebGLRenderer({ antialias: true, alpha: true })
      this.renderer.setPixelRatio(Math.min(window.devicePixelRatio, 2))
      this.renderer.setSize(w, h)
      this.renderer.setClearColor(0x000000, 0)
      host.appendChild(this.renderer.domElement)

      this.controls = new OrbitControls(this.camera, this.renderer.domElement)
      this.controls.enableDamping = true
      this.controls.dampingFactor = 0.06
      this.controls.autoRotate = true
      this.controls.autoRotateSpeed = 0.65
      this.controls.minDistance = 5.5
      this.controls.maxDistance = 16
      this.controls.maxPolarAngle = Math.PI / 2.15
      this.controls.target.set(0, 0.8, 0)

      this.scene.add(new THREE.AmbientLight(0xffffff, 0.82))
      const key = new THREE.DirectionalLight(0xffffff, 0.72)
      key.position.set(6, 10, 4)
      this.scene.add(key)
      const fill = new THREE.DirectionalLight(0xa8d8f0, 0.35)
      fill.position.set(-4, 3, -6)
      this.scene.add(fill)

      const platformGeo = new THREE.CylinderGeometry(4.2, 4.5, 0.22, 64)
      const platformMat = new THREE.MeshStandardMaterial({
        color: 0xe8f6ff,
        metalness: 0.35,
        roughness: 0.45,
        transparent: true,
        opacity: 0.92
      })
      this.platform = new THREE.Mesh(platformGeo, platformMat)
      this.platform.position.y = -0.1
      this.scene.add(this.platform)

      const ringGeo = new THREE.RingGeometry(3.6, 3.75, 64)
      const ringMat = new THREE.MeshBasicMaterial({
        color: 0x1aa3d8,
        transparent: true,
        opacity: 0.55,
        side: THREE.DoubleSide
      })
      this.ring = new THREE.Mesh(ringGeo, ringMat)
      this.ring.rotation.x = -Math.PI / 2
      this.ring.position.y = 0.02
      this.scene.add(this.ring)

      this.grid = new THREE.GridHelper(12, 24, 0x9ad4f0, 0xd4ecf8)
      this.grid.position.y = -0.22
      this.grid.material.transparent = true
      this.grid.material.opacity = 0.45
      this.scene.add(this.grid)

      this.cityGroup = new THREE.Group()
      this._buildCitySilhouette()
      this.scene.add(this.cityGroup)

      this.barsGroup = new THREE.Group()
      this.scene.add(this.barsGroup)
      this.rebuildBars()
      this.animate()
    },
    _buildCitySilhouette() {
      const mat = new THREE.MeshStandardMaterial({
        color: 0xf0f8ff,
        metalness: 0.15,
        roughness: 0.85,
        transparent: true,
        opacity: 0.38
      })
      for (let i = 0; i < 16; i++) {
        const height = 0.6 + Math.random() * 2.4
        const width = 0.25 + Math.random() * 0.45
        const mesh = new THREE.Mesh(new THREE.BoxGeometry(width, height, width), mat.clone())
        const angle = (i / 16) * Math.PI * 2
        const dist = 7.5 + Math.random() * 2
        mesh.position.set(Math.cos(angle) * dist, height / 2 - 0.35, Math.sin(angle) * dist)
        mesh.lookAt(0, mesh.position.y, 0)
        this.cityGroup.add(mesh)
      }
    },
    rebuildBars() {
      if (!this.barsGroup) return
      this._disposeGroup(this.barsGroup)
      this.barsGroup = new THREE.Group()
      this.scene.add(this.barsGroup)

      const list = (this.pillars || []).filter((p) => num(p.value) > 0)
      if (!list.length) return

      const values = list.map((p) => num(p.value) / BW)
      const max = Math.max(...values, 0.01)
      const core = list.slice(0, 3)
      const outer = list.slice(3)

      core.forEach((p, i) => {
        const v = num(p.value) / BW
        const h = (v / max) * 2.8 + 0.2
        const x = (i - 1) * 0.95
        this._addBar(p.name, h, x, 0, 0.42, 0.42, p.color)
      })

      const n = outer.length
      outer.forEach((p, i) => {
        const v = num(p.value) / BW
        const h = (v / max) * 1.9 + 0.15
        const angle = (i / n) * Math.PI * 2 - Math.PI / 2
        const r = 2.55
        const x = Math.cos(angle) * r
        const z = Math.sin(angle) * r
        this._addBar(p.name, h, x, z, 0.32, 0.32, p.color, 0.55)
      })
    },
    _addBar(label, height, x, z, w, d, color, opacity = 0.88) {
      const hex = new THREE.Color(color || '#1aa3d8')
      const bodyMat = new THREE.MeshStandardMaterial({
        color: hex,
        metalness: 0.42,
        roughness: 0.38,
        transparent: true,
        opacity,
        emissive: hex.clone().multiplyScalar(0.12)
      })
      const body = new THREE.Mesh(new THREE.BoxGeometry(w, height, d), bodyMat)
      body.position.set(x, height / 2 + 0.02, z)
      this.barsGroup.add(body)

      const capMat = new THREE.MeshStandardMaterial({
        color: hex.clone().lerp(new THREE.Color(0xffffff), 0.45),
        metalness: 0.55,
        roughness: 0.25,
        emissive: hex.clone().multiplyScalar(0.18)
      })
      const cap = new THREE.Mesh(new THREE.BoxGeometry(w * 1.04, 0.08, d * 1.04), capMat)
      cap.position.set(x, height + 0.06, z)
      this.barsGroup.add(cap)

      const edge = new THREE.LineSegments(
        new THREE.EdgesGeometry(new THREE.BoxGeometry(w, height, d)),
        new THREE.LineBasicMaterial({ color: 0xffffff, transparent: true, opacity: 0.35 })
      )
      edge.position.copy(body.position)
      this.barsGroup.add(edge)
    },
    _disposeGroup(group) {
      if (!group) return
      group.traverse((obj) => {
        if (obj.geometry) obj.geometry.dispose()
        if (obj.material) {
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
      this.controls?.update()
      this.ring.rotation.z += 0.002
      this.renderer?.render(this.scene, this.camera)
    }
  }
}
</script>

<style scoped>
.hero-scene-host {
  width: 100%;
  height: 100%;
  min-height: 200px;
  cursor: grab;
}
.hero-scene-host:active {
  cursor: grabbing;
}
.hero-scene-host :deep(canvas) {
  display: block;
  width: 100% !important;
  height: 100% !important;
  outline: none;
}
</style>
