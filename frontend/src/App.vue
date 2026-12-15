<script setup>
import { computed, onMounted, ref, shallowRef, watch } from 'vue'
import { store, loadProjects, refreshOverview, go } from './store'
import Overview from './views/Overview.vue'
import Requirements from './views/Requirements.vue'
import Model from './views/Model.vue'
import Contracts from './views/Contracts.vue'
import Views from './views/Views.vue'
import Estimation from './views/Estimation.vue'
import AiLab from './views/AiLab.vue'

const NAV = [
  { grp: '设计与估算主线' },
  { key: 'overview', label: '项目总览', icon: '◎' },
  { key: 'requirements', label: '需求基线', icon: '≡' },
  { key: 'model', label: '领域设计', icon: '◈' },
  { key: 'contracts', label: '接口与结构', icon: '⌘' },
  { grp: '交付物' },
  { key: 'views', label: '三套视图', icon: '⌗' },
  { key: 'estimation', label: '估算与报告', icon: '￥' },
  { grp: '智能' },
  { key: 'ai', label: 'AI 实验台', icon: '✦' }
]

const VIEWS = { overview: Overview, requirements: Requirements, model: Model, contracts: Contracts, views: Views, estimation: Estimation, ai: AiLab }
const current = computed(() => VIEWS[store.view] || Overview)
const comp = shallowRef(Overview)
watch(() => store.view, v => { comp.value = VIEWS[v] || Overview })

const pending = ref(0)
const errs = ref(0)

async function boot() {
  await loadProjects()
  await refreshOverview()
  tick()
}

async function tick() {
  if (!store.projectId) return
  const { api } = await import('./api')
  const c = await api.candidates(store.projectId, 'PENDING')
  pending.value = c.length
  const o = await api.overview(store.projectId)
  errs.value = o.issues.errors
  store.overview = o
}

onMounted(boot)
window.addEventListener('sddp:refresh', () => { tick() })

function switchProject(e) {
  store.projectId = Number(e.target.value)
  localStorage.setItem('sddp.projectId', String(store.projectId))
  refreshOverview()
  tick()
  window.dispatchEvent(new Event('sddp:refresh'))
}
</script>

<template>
  <div class="shell">
    <aside class="side">
      <div class="brand">
        <span class="mk"></span>
        <h1>SDDP</h1>
        <em>System Design &amp; Estimation</em>
      </div>
      <nav>
        <template v-for="item in NAV" :key="item.key || item.grp">
          <div v-if="item.grp" class="grp">{{ item.grp }}</div>
          <a v-else :class="{ on: store.view === item.key }" @click="go(item.key)">
            <span style="width:14px;text-align:center;opacity:.8">{{ item.icon }}</span>
            <span>{{ item.label }}</span>
            <span v-if="item.key === 'overview' && errs" class="badge">{{ errs }}</span>
            <span v-if="item.key === 'ai' && pending" class="badge warn">{{ pending }}</span>
          </a>
        </template>
      </nav>
      <div class="foot">
        需求 → 领域模型 → 契约 → FPA<br />
        <span style="opacity:.7">一条链路，三种视图</span>
      </div>
    </aside>

    <div class="main">
      <div class="topbar">
        <span class="title">{{ store.overview?.project?.name || '未选择项目' }}</span>
        <span class="sub" v-if="store.overview">
          {{ store.overview.project.client }} · {{ store.overview.project.version }}
        </span>
        <div class="sp">
          <select v-if="store.projects.length" :value="store.projectId" @change="switchProject" style="width:auto;min-width:180px">
            <option v-for="p in store.projects" :key="p.id" :value="p.id">{{ p.name }}</option>
          </select>
          <span class="chip" :class="errs ? 'err' : 'ok'">
            {{ errs ? errs + ' 项阻断' : '可提交评审' }}
          </span>
        </div>
      </div>
      <div class="content">
        <component v-if="store.projectId" :is="comp" :key="store.view + '-' + store.projectId" />
        <div v-else class="empty">加载项目中…</div>
      </div>
    </div>

    <div v-if="store.toast.show" style="position:fixed;left:50%;bottom:32px;transform:translateX(-50%);background:#1e3a5c;color:#fff;padding:9px 18px;border-radius:4px;font-size:13px;z-index:200;box-shadow:0 12px 30px -12px rgba(0,0,0,.5)">
      {{ store.toast.text }}
    </div>
  </div>
</template>