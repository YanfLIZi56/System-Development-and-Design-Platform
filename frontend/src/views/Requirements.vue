<script setup>
import { onMounted, ref, computed } from 'vue'
import { api } from '../api'
import { store, toast } from '../store'

const rows = ref([])
const ctxs = ref([])
const filter = ref('ALL')
const editing = ref(null)
const bulk = ref(null)
const bulkText = ref('')

async function load() {
  rows.value = await api.requirements(store.projectId)
  ctxs.value = await api.contexts(store.projectId)
}
onMounted(load)

const list = computed(() => filter.value === 'ALL' ? rows.value : rows.value.filter(r => r.status === filter.value))
const counts = computed(() => ({
  ALL: rows.value.length,
  CONFIRMED: rows.value.filter(r => r.status === 'CONFIRMED').length,
  CANDIDATE: rows.value.filter(r => r.status === 'CANDIDATE').length,
  REJECTED: rows.value.filter(r => r.status === 'REJECTED').length
}))

function blank() {
  return { code: 'REQ-' + String(rows.value.length + 1).padStart(3, '0'), title: '', detail: '', module: '', source: 'PRD', priority: 'P1', status: 'CONFIRMED', contextId: null }
}

function openNew() { editing.value = blank() }
function openEdit(r) { editing.value = { ...r } }

async function save() {
  const e = editing.value
  if (!e.title) return toast('请填写需求标题')
  if (e.id) await api.updateRequirement(store.projectId, e.id, e)
  else await api.addRequirement(store.projectId, e)
  editing.value = null
  await load()
  toast('已保存')
  window.dispatchEvent(new Event('sddp:refresh'))
}

async function remove(r) {
  if (!confirm(`删除 ${r.code}？`)) return
  await api.deleteRequirement(store.projectId, r.id)
  await load()
  toast('已删除')
}

async function toggleStatus(r) {
  const next = r.status === 'CONFIRMED' ? 'CANDIDATE' : 'CONFIRMED'
  await api.updateRequirement(store.projectId, r.id, { ...r, status: next })
  await load()
}

async function doBulk() {
  const lines = bulkText.value.split('\n').map(s => s.trim()).filter(Boolean)
  let n = 0
  for (const line of lines) {
    const parts = line.split('|').map(s => s.trim())
    const [title, detail, module] = [parts[0], parts[1] || parts[0], parts[2] || '通用']
    if (!title) continue
    await api.addRequirement(store.projectId, {
      code: 'REQ-' + String(rows.value.length + n + 1).padStart(3, '0'),
      title, detail, module, source: 'PRD', priority: 'P1', status: 'CONFIRMED'
    })
    n++
  }
  bulk.value = false
  bulkText.value = ''
  await load()
  toast(`已录入 ${n} 条需求`)
}

const sourceLabel = { CLIENT: '甲方口径', PRESALE: '售前方案', PRD: '产品文档', MANUAL: '人工录入' }
</script>

<template>
  <div class="card">
    <div class="hd">
      <h2>需求基线</h2>
      <span class="tag">单一真源：编码贯穿设计到功能点，评审可逐条追溯</span>
      <div class="sp">
        <button class="btn sm" @click="bulk = true">批量录入</button>
        <button class="btn sm pri" @click="openNew">+ 新增需求</button>
      </div>
    </div>
    <div class="bd" style="padding-bottom:8px">
      <div class="row" style="margin-bottom:12px">
        <button v-for="f in ['ALL', 'CONFIRMED', 'CANDIDATE', 'REJECTED']" :key="f" class="btn sm"
                :class="{ pri: filter === f }" @click="filter = f">
          {{ { ALL: '全部', CONFIRMED: '已确认', CANDIDATE: '待确认', REJECTED: '已剔除' }[f] }}
          <span style="opacity:.7">{{ counts[f] }}</span>
        </button>
        <span class="hint" style="margin:0 0 0 auto">三源口径不一致时，在同一行标注冲突说明，比事后扯皮便宜</span>
      </div>
    </div>
    <div class="bd tight">
      <div class="table-wrap">
        <table>
          <thead>
            <tr>
              <th style="width:74px">编码</th>
              <th>需求</th>
              <th style="width:96px">模块</th>
              <th style="width:88px">来源</th>
              <th style="width:92px">归属上下文</th>
              <th style="width:60px" class="c">优先级</th>
              <th style="width:82px" class="c">状态</th>
              <th style="width:96px" class="c">操作</th>
            </tr>
          </thead>
          <tbody>
            <tr v-for="r in list" :key="r.id" :style="r.status === 'REJECTED' ? 'opacity:.45' : ''">
              <td class="mono">{{ r.code }}</td>
              <td>
                <div style="font-weight:600">{{ r.title }}</div>
                <div class="tiny muted" style="line-height:1.45">{{ (r.detail || '').slice(0, 70) }}</div>
                <div v-if="r.conflictNote" class="tiny" style="color:var(--red)">⚠ {{ r.conflictNote }}</div>
              </td>
              <td class="tiny">{{ r.module || '—' }}</td>
              <td class="tiny">{{ sourceLabel[r.source] || r.source }}</td>
              <td class="tiny">
                {{ ctxs.find(c => c.id === r.contextId)?.name || '未归属' }}
              </td>
              <td class="c tiny">{{ r.priority }}</td>
              <td class="c">
                <span class="chip" :class="r.status === 'CONFIRMED' ? 'ok' : r.status === 'REJECTED' ? 'err' : 'warn'"
                      style="cursor:pointer" @click="toggleStatus(r)">
                  {{ { CONFIRMED: '已确认', CANDIDATE: '待确认', REJECTED: '已剔除' }[r.status] }}
                </span>
              </td>
              <td class="c nowrap">
                <button class="btn sm" @click="openEdit(r)">编辑</button>
                <button class="btn sm danger" style="margin-left:3px" @click="remove(r)">删</button>
              </td>
            </tr>
            <tr v-if="!list.length"><td colspan="8" class="empty">还没有需求。点右上角新增，或到「AI 实验台」把需求文档粘进去自动切分。</td></tr>
          </tbody>
        </table>
      </div>
    </div>
  </div>

  <div v-if="editing" class="mask" @mousedown.self="editing = null">
    <div class="dlg">
      <div class="dh"><h3>{{ editing.id ? '编辑需求' : '新增需求' }}</h3><button class="x" @click="editing = null">×</button></div>
      <div class="db">
        <div class="grid3">
          <div class="field"><label>编码</label><input v-model="editing.code" /></div>
          <div class="field"><label>模块</label><input v-model="editing.module" placeholder="如：捐赠受理" /></div>
          <div class="field"><label>来源</label>
            <select v-model="editing.source">
              <option value="CLIENT">甲方口径</option><option value="PRESALE">售前方案</option>
              <option value="PRD">产品文档</option><option value="MANUAL">人工录入</option>
            </select>
          </div>
        </div>
        <div class="field"><label>需求标题</label><input v-model="editing.title" /></div>
        <div class="field"><label>需求描述</label><textarea v-model="editing.detail" rows="4"></textarea></div>
        <div class="grid3">
          <div class="field"><label>归属上下文</label>
            <select v-model="editing.contextId">
              <option :value="null">未归属</option>
              <option v-for="c in ctxs" :key="c.id" :value="c.id">{{ c.name }}</option>
            </select>
          </div>
          <div class="field"><label>优先级</label>
            <select v-model="editing.priority"><option>P0</option><option>P1</option><option>P2</option></select>
          </div>
          <div class="field"><label>状态</label>
            <select v-model="editing.status">
              <option value="CONFIRMED">已确认</option><option value="CANDIDATE">待确认</option><option value="REJECTED">已剔除</option>
            </select>
          </div>
        </div>
        <div class="field"><label>冲突说明（可选）</label><input v-model="editing.conflictNote" placeholder="如：与售前方案第 3 条的审核级数不一致" /></div>
      </div>
      <div class="df"><button class="btn" @click="editing = null">取消</button><button class="btn pri" @click="save">保存</button></div>
    </div>
  </div>

  <div v-if="bulk" class="mask" @mousedown.self="bulk = false">
    <div class="dlg">
      <div class="dh"><h3>批量录入需求</h3><button class="x" @click="bulk = false">×</button></div>
      <div class="db">
        <div class="field">
          <label>每行一条：标题 | 描述 | 模块</label>
          <textarea v-model="bulkText" rows="10" placeholder="捐赠登记|工作人员登记捐赠单，录入捐赠人、物资与金额|捐赠受理&#10;捐赠审核|审核通过后生成编号并打印证书|捐赠受理"></textarea>
        </div>
        <div class="hint">批量录入适合已经整理好的清单；如果是整篇需求文档，请用「AI 实验台」，它会自动切分并给出类型判断。</div>
      </div>
      <div class="df"><button class="btn" @click="bulk = false">取消</button><button class="btn pri" @click="doBulk">录入</button></div>
    </div>
  </div>
</template>