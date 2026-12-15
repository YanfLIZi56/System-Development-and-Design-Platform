<script setup>
import { computed } from 'vue'

/**
 * 分层依赖图：纯 SVG，无第三方图库。
 * 这样做的原因：交付要能离线跑、不能被 CDN 卡住，而分层布局对我们的元模型
 * （上下文→聚合→用例→接口）本来就是确定的，不需要力导向。
 */
const props = defineProps({
  nodes: { type: Array, default: () => [] },
  edges: { type: Array, default: () => [] }
})

const ORDER = ['context', 'aggregate', 'usecase', 'api']
const COLOR = {
  context: { fill: '#1e3a5c', text: '#fff', sub: '#a9c3db', w: 168 },
  aggregate: { fill: '#e2ebf6', text: '#1e3a5c', sub: '#5f7893', w: 178 },
  usecase: { fill: '#ffffff', text: '#1b2a38', sub: '#7c8894', w: 168 },
  api: { fill: '#f8f1e2', text: '#7a5620', sub: '#a5875a', w: 236 }
}

const layout = computed(() => {
  const layers = ORDER.map(t => props.nodes.filter(n => n.type === t))
  const gapY = 16
  const h = 42
  const gapX = 92
  let x = 24
  const pos = {}
  let maxH = 0
  const layerMeta = []
  layers.forEach((list, li) => {
    const w = COLOR[ORDER[li]].w
    const totalH = list.length * (h + gapY)
    maxH = Math.max(maxH, totalH)
    layerMeta.push({ type: ORDER[li], x, w, totalH })
    list.forEach((n, i) => {
      pos[n.id] = { x, y: 30 + i * (h + gapY), w, h, node: n }
    })
    x += w + gapX
  })
  const width = x - gapX + 24
  const height = Math.max(maxH + 60, 260)
  // 垂直居中每一层
  layers.forEach((list, li) => {
    const m = layerMeta[li]
    const offset = (maxH - m.totalH) / 2
    list.forEach(n => { pos[n.id].y += offset })
  })
  const links = props.edges
    .filter(e => pos[e.source] && pos[e.target])
    .map(e => {
      const a = pos[e.source]
      const b = pos[e.target]
      const x1 = a.x + a.w
      const y1 = a.y + a.h / 2
      const x2 = b.x
      const y2 = b.y + b.h / 2
      const mx = (x1 + x2) / 2
      return { d: `M${x1},${y1} C${mx},${y1} ${mx},${y2} ${x2},${y2}`, label: e.label, lx: mx, ly: (y1 + y2) / 2 - 4 }
    })
  return { pos, links, width, height, layerMeta }
})

function trunc(s, n) {
  s = s || ''
  return s.length > n ? s.slice(0, n) + '…' : s
}
</script>

<template>
  <div class="graph">
    <svg :width="layout.width" :height="layout.height">
      <g>
        <path v-for="(l, i) in layout.links" :key="'e' + i" :d="l.d" fill="none" stroke="#c9d4df" stroke-width="1.2" />
        <text v-for="(l, i) in layout.links" :key="'t' + i" :x="l.lx" :y="l.ly" text-anchor="middle" class="e-label">{{ l.label }}</text>
      </g>
      <g v-for="(n, id) in layout.pos" :key="id">
        <rect :x="n.x" :y="n.y" :width="n.w" :height="n.h" rx="4"
              :fill="COLOR[n.node.type].fill" stroke="#d7cfbe" stroke-width="1" />
        <text :x="n.x + 10" :y="n.y + 18" class="n-label" :fill="COLOR[n.node.type].text">
          {{ trunc(n.node.label, n.node.type === 'api' ? 26 : 14) }}
        </text>
        <text :x="n.x + 10" :y="n.y + 32" class="n-sub" :fill="COLOR[n.node.type].sub">
          {{ trunc(n.node.sub, n.node.type === 'api' ? 30 : 18) }}
        </text>
      </g>
    </svg>
  </div>
</template>