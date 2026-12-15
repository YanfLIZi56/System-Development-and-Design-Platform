<script setup>
import { onMounted, ref, computed } from 'vue'
import { api } from '../api'
import { store, toast } from '../store'

const tab = ref('api')
const apis = ref([])
const openapi = ref(null)
const ddl = ref('')
const md = ref('')
const loading = ref(false)

async function load() {
  apis.value = await api.useCases(store.projectId).then(async ucs => {
    const res = await fetch(`/api/projects/${store.projectId}/views/domain`).then(r => r.json())
    const apiNodes = res.nodes.filter(n => n.type === 'api')
    const byId = Object.fromEntries(apiNodes.map(n => [n.id.replace('api', ''), n]))
    return apiNodes.map(n => ({
      seq: Number(n.id.replace('api', '')),
      path: n.label.split(' ')[1],
      method: n.label.split(' ')[0],
      summary: n.sub
    }))
  })
}

async function loadTab(name) {
  tab.value = name
  loading.value = true
  try {
    if (name === 'openapi' && !openapi.value) openapi.value = await api.openapi(store.projectId)
    if (name === 'ddl' && !ddl.value) ddl.value = await api.ddl(store.projectId)
    if (name === 'md' && !md.value) md.value = await api.designMd(store.projectId)
  } finally { loading.value = false }
}

onMounted(load)

function copy(text) {
  navigator.clipboard?.writeText(text)
  toast('已复制到剪贴板')
}

function download(name, text, type = 'text/plain') {
  const blob = new Blob([text], { type: type + ';charset=utf-8' })
  const a = document.createElement('a')
  a.href = URL.createObjectURL(blob)
  a.download = name
  a.click()
  setTimeout(() => URL.revokeObjectURL(a.href), 2000)
}

const ddlLines = computed(() => ddl.value.split('\n'))

const grouped = computed(() => {
  const g = {}
  apis.value.forEach(a => {
    const seg = a.path.split('/')[2] || 'common'
    ;(g[seg] = g[seg] || []).push(a)
  })
  return g
})
</script>

<template>
  <div class="card">
    <div class="hd">
      <h2>接口与数据结构</h2>
      <span class="tag">由用例与聚合推导，可直接提交进代码仓库</span>
      <div class="sp">
        <button class="btn sm" @click="openapi = null; ddl = ''; md = ''; loadTab(tab)">重新生成</button>
        <button class="btn sm pri" v-if="tab === 'ddl'" @click="download('schema.sql', ddl)">下载 schema.sql</button>
        <button class="btn sm pri" v-if="tab === 'md'" @click="download('设计说明书.md', md)">下载设计说明书</button>
        <button class="btn sm pri" v-if="tab === 'openapi'" @click="download('openapi.json', JSON.stringify(openapi, null, 2), 'application/json')">下载 openapi.json</button>
      </div>
    </div>
    <div class="bd">
      <div class="tabs">
        <button :class="{ on: tab === 'api' }" @click="loadTab('api')">接口清单 {{ apis.length }}</button>
        <button :class="{ on: tab === 'openapi' }" @click="loadTab('openapi')">OpenAPI 契约</button>
        <button :class="{ on: tab === 'ddl' }" @click="loadTab('ddl')">建表 DDL</button>
        <button :class="{ on: tab === 'md' }" @click="loadTab('md')">设计说明书</button>
      </div>

      <div v-if="tab === 'api'">
        <div v-for="(list, seg) in grouped" :key="seg" style="margin-bottom:16px">
          <div class="row" style="margin-bottom:6px">
            <b class="mono" style="color:var(--navy)">/{{ seg }}</b>
            <span class="tiny muted">{{ list.length }} 个端点</span>
          </div>
          <table>
            <thead><tr><th style="width:74px" class="c">方法</th><th>路径</th><th>说明</th><th style="width:120px">权限/角色</th></tr></thead>
            <tbody>
              <tr v-for="a in list" :key="a.seq">
                <td class="c">
                  <span class="bdg" :class="a.method === 'GET' ? 't-EQ' : a.method === 'DELETE' ? 't-EO' : 't-EI'">{{ a.method }}</span>
                </td>
                <td class="mono">{{ a.path }}</td>
                <td>{{ a.summary }}</td>
                <td class="tiny muted">按用例角色</td>
              </tr>
            </tbody>
          </table>
        </div>
        <div v-if="!apis.length" class="empty">还没有接口。先在「领域设计」里为聚合枚举用例。</div>
      </div>

      <div v-else-if="tab === 'openapi'">
        <div class="row" style="margin-bottom:8px">
          <span class="chip navy">OpenAPI 3.0.3</span>
          <span class="tiny muted">可直接导入 Apifox / Postman / Knife4j</span>
          <button class="btn sm" style="margin-left:auto" @click="copy(JSON.stringify(openapi, null, 2))">复制</button>
        </div>
        <pre class="code">{{ JSON.stringify(openapi, null, 2) }}</pre>
      </div>

      <div v-else-if="tab === 'ddl'">
        <div class="row" style="margin-bottom:8px">
          <span class="chip navy">PostgreSQL / H2 兼容</span>
          <span class="tiny muted">表名与字段名由聚合自动推导，可在聚合编辑里覆盖</span>
          <button class="btn sm" style="margin-left:auto" @click="copy(ddl)">复制</button>
        </div>
        <pre class="code">{{ ddl }}</pre>
      </div>

      <div v-else>
        <div class="row" style="margin-bottom:8px">
          <span class="chip navy">Markdown</span>
          <span class="tiny muted">可直接进 Wiki / 仓库 docs 目录，也可转 Word 交甲方</span>
          <button class="btn sm" style="margin-left:auto" @click="copy(md)">复制</button>
        </div>
        <pre class="code" style="max-height:560px">{{ md }}</pre>
      </div>
    </div>
  </div>
</template>