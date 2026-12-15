<script setup>
import { computed, onMounted, ref } from 'vue'
import { api } from '../api'
import { store, toast } from '../store'

const ctxs = ref([])
const aggs = ref([])
const ucs = ref([])
const expanded = ref(new Set())
const editingAgg = ref(null)
const editingFields = ref(null)
const editingUc = ref(null)
const deriving = ref(false)

async function load() {
  ctxs.value = await api.contexts(store.projectId)
  aggs.value = await api.aggregates(store.projectId)
  ucs.value = await api.useCases(store.projectId)
}
onMounted(load)

const grouped = computed(() => {
  const g = ctxs.value.map(c => ({
    ctx: c,
    list: aggs.value.filter(a => a.aggregate.contextId === c.id)
  }))
  const orphan = aggs.value.filter(a => !ctxs.value.some(c => c.id === a.aggregate.contextId))
  if (orphan.length) g.push({ ctx: { id: 0, name: '未归属', type: '—', track: '—', actors: '' }, list: orphan })
  return g
})

function ucsOf(aggId) { return ucs.value.filter(u => u.aggregateId === aggId) }

function toggle(id) {
  const s = new Set(expanded.value)
  s.has(id) ? s.delete(id) : s.add(id)
  expanded.value = s
}

async function derive() {
  deriving.value = true
  const r = await api.derive(store.projectId)
  deriving.value = false
  await load()
  toast(`重算完成：功能点 ${r.fpItems} 项，接口 ${r.apis} 个，门禁 ${r.errors} 项阻断`)
  window.dispatchEvent(new Event('sddp:refresh'))
}

// ---------- 上下文 ----------
async function addCtx() {
  const name = prompt('上下文名称（业务职责，如：捐赠受理）')
  if (!name) return
  await api.addContext(store.projectId, { name, description: '', type: 'SUPPORTING', track: 'FULL_DDD', actors: '业务人员' })
  await load()
  toast('已新增上下文')
}

// ---------- 聚合 ----------
function newAgg(ctxId) {
  editingAgg.value = {
    id: null, name: '', contextId: ctxId || ctxs.value[0]?.id, kind: 'AGGREGATE',
    description: '', invariants: '', ret: 1, external: false, countable: true, reuse: 'new', tableName: ''
  }
}
function editAgg(row) { editingAgg.value = { ...row.aggregate } }

async function saveAgg() {
  const a = editingAgg.value
  if (!a.name) return toast('请填写聚合名')
  if (a.id) await api.updateAggregate(store.projectId, a.id, a)
  else await api.addAggregate(store.projectId, a)
  editingAgg.value = null
  await load()
  await derive()
  toast('已保存并重算')
}

async function delAgg(row) {
  if (!confirm(`删除聚合「${row.aggregate.name}」及其字段？`)) return
  await api.deleteAggregate(store.projectId, row.aggregate.id)
  await load()
  await derive()
  toast('已删除')
}

// ---------- 字段 ----------
function openFields(row) {
  editingFields.value = {
    aggId: row.aggregate.id,
    name: row.aggregate.name,
    text: (row.fields || []).map(f => `${f.name},${f.dataType},${f.meaning || ''}`).join('\n')
  }
}
async function saveFields() {
  const { aggId, text } = editingFields.value
  const fields = text.split('\n').map(s => s.trim()).filter(Boolean).map(line => {
    const [name, dataType, meaning] = line.split(',').map(x => (x || '').trim())
    return { name, dataType: dataType || 'VARCHAR(64)', meaning: meaning || name, countable: true }
  })
  await api.saveFields(store.projectId, aggId, fields)
  editingFields.value = null
  await load()
  await derive()
  toast('字段已保存，DET 已重算')
}

// ---------- 用例 ----------
function newUc(aggId) {
  editingUc.value = {
    id: null, aggregateId: aggId, name: '', action: 'CREATE', description: '',
    actors: '业务人员', elements: '', refAggregates: '', reuse: 'new', countable: true
  }
}
function editUc(u) { editingUc.value = { ...u } }

async function saveUc() {
  const u = editingUc.value
  if (!u.name) return toast('请填写用例名')
  if (u.id) await api.updateUseCase(store.projectId, u.id, u)
  else await api.addUseCase(store.projectId, u)
  editingUc.value = null
  await load()
  await derive()
  toast('已保存并重算')
}
async function delUc(u) {
  if (!confirm(`删除用例「${u.name}」？`)) return
  await api.deleteUseCase(store.projectId, u.id)
  await load()
  await derive()
  toast('已删除')
}

const kindLabel = { AGGREGATE: '聚合根', ENTITY: '实体', VO: '值对象', EXTERNAL: '外部数据' }
const actionLabel = { CREATE: '新增', UPDATE: '修改', DELETE: '删除', APPROVE: '审核', QUERY: '查询', EXPORT: '导出', STAT: '统计', IMPORT: '导入', PRINT: '打印' }
</script>

<template>
  <div class="card">
    <div class="hd">
      <h2>领域设计</h2>
      <span class="tag">上下文 → 聚合 → 字段 / 用例；改完立即重算功能点与契约</span>
      <div class="sp">
        <button class="btn sm" @click="addCtx">+ 上下文</button>
        <button class="btn sm" @click="newAgg(null)">+ 聚合</button>
        <button class="btn sm pri" :disabled="deriving" @click="derive">{{ deriving ? '重算中…' : '重新推导' }}</button>
      </div>
    </div>

    <div class="bd" v-for="g in grouped" :key="g.ctx.id" style="border-bottom:1px solid var(--line2)">
      <div class="row" style="margin-bottom:10px">
        <h3 style="font-size:14px">{{ g.ctx.name }}</h3>
        <span class="chip" :class="g.ctx.type === 'CORE' ? 'navy' : ''">{{ { CORE: '核心域', SUPPORTING: '支撑域', GENERIC: '通用域' }[g.ctx.type] || g.ctx.type }}</span>
        <span class="chip">{{ g.ctx.track === 'FULL_DDD' ? '完整 DDD' : '精简 CRUD' }}</span>
        <span class="tiny muted">{{ g.ctx.actors }}</span>
        <span class="tiny muted" style="margin-left:auto">{{ g.list.length }} 个聚合</span>
      </div>

      <div v-for="row in g.list" :key="row.aggregate.id" class="agg-block">
        <div class="row" style="cursor:pointer" @click="toggle(row.aggregate.id)">
          <span style="width:12px;color:var(--muted)">{{ expanded.has(row.aggregate.id) ? '▾' : '▸' }}</span>
          <b>{{ row.aggregate.name }}</b>
          <span class="bdg" :class="row.aggregate.external ? 't-EIF' : 't-ILF'">{{ row.aggregate.external ? 'EIF' : 'ILF' }}</span>
          <span class="chip">{{ kindLabel[row.aggregate.kind] }}</span>
          <span class="mono muted">{{ row.tableName }}</span>
          <span class="tiny muted">DET {{ row.fields.filter(f => f.countable !== false).length }}</span>
          <span class="tiny muted">{{ ucsOf(row.aggregate.id).length }} 个用例</span>
          <span style="margin-left:auto" class="row">
            <button class="btn sm" @click.stop="openFields(row)">字段</button>
            <button class="btn sm" @click.stop="editAgg(row)">编辑</button>
            <button class="btn sm danger" @click.stop="delAgg(row)">删</button>
          </span>
        </div>

        <div v-if="expanded.has(row.aggregate.id)" class="agg-detail">
          <div class="grid2">
            <div>
              <div class="section-title" style="font-size:13px">字段（DET 来源）</div>
              <div class="row" style="gap:5px">
                <span v-for="f in row.fields" :key="f.id" class="chip" style="font-size:11px">
                  {{ f.name }}<span class="muted" style="font-size:10px">{{ f.dataType }}</span>
                </span>
                <span v-if="!row.fields.length" class="tiny muted">还没有字段，DET 会是 0</span>
              </div>
              <div v-if="row.aggregate.invariants" style="margin-top:10px">
                <div class="section-title" style="font-size:13px">不变量</div>
                <div class="tiny" style="line-height:1.8;color:var(--ink2)">
                  <div v-for="(inv, i) in row.aggregate.invariants.split('\n')" :key="i">· {{ inv }}</div>
                </div>
              </div>
            </div>
            <div>
              <div class="row" style="margin-bottom:6px">
                <div class="section-title" style="font-size:13px;margin:0">用例（事务来源）</div>
                <button class="btn sm" style="margin-left:auto" @click="newUc(row.aggregate.id)">+ 用例</button>
              </div>
              <table>
                <thead><tr><th>用例</th><th class="c" style="width:58px">动作</th><th class="c" style="width:46px">类型</th><th class="c" style="width:46px">DET</th><th style="width:80px"></th></tr></thead>
                <tbody>
                  <tr v-for="u in ucsOf(row.aggregate.id)" :key="u.id">
                    <td>{{ u.name }}</td>
                    <td class="c tiny">{{ actionLabel[u.action] || u.action }}</td>
                    <td class="c"><span class="bdg" :class="'t-' + u.fpType">{{ u.fpType }}</span></td>
                    <td class="c num tiny">{{ (u.elements || '').split(/[,，]/).filter(Boolean).length }}</td>
                    <td class="c nowrap">
                      <button class="btn sm" @click="editUc(u)">改</button>
                      <button class="btn sm danger" style="margin-left:2px" @click="delUc(u)">删</button>
                    </td>
                  </tr>
                  <tr v-if="!ucsOf(row.aggregate.id).length"><td colspan="5" class="tiny muted" style="padding:10px">没有用例——这条数据功能会触发 GR05 告警</td></tr>
                </tbody>
              </table>
            </div>
          </div>
        </div>
      </div>

      <button class="btn sm ghost" style="margin-top:8px" @click="newAgg(g.ctx.id)">+ 在「{{ g.ctx.name }}」下新增聚合</button>
    </div>
    <div v-if="!ctxs.length" class="empty">
      还没有上下文。可以从「AI 实验台」用需求文本自动生成，或手动新增。
    </div>
  </div>

  <!-- 聚合弹窗 -->
  <div v-if="editingAgg" class="mask" @mousedown.self="editingAgg = null">
    <div class="dlg">
      <div class="dh"><h3>{{ editingAgg.id ? '编辑聚合' : '新增聚合' }}</h3><button class="x" @click="editingAgg = null">×</button></div>
      <div class="db">
        <div class="grid3">
          <div class="field"><label>名称</label><input v-model="editingAgg.name" placeholder="如：捐赠单" /></div>
          <div class="field"><label>归属上下文</label>
            <select v-model="editingAgg.contextId">
              <option v-for="c in ctxs" :key="c.id" :value="c.id">{{ c.name }}</option>
            </select>
          </div>
          <div class="field"><label>类型</label>
            <select v-model="editingAgg.kind">
              <option value="AGGREGATE">聚合根</option><option value="ENTITY">实体</option>
              <option value="VO">值对象</option><option value="EXTERNAL">外部数据</option>
            </select>
          </div>
        </div>
        <div class="field"><label>业务含义</label><input v-model="editingAgg.description" /></div>
        <div class="field"><label>不变量（每行一条，客户与开发都会看）</label>
          <textarea v-model="editingAgg.invariants" rows="3" placeholder="捐赠单审核通过后不可修改&#10;金额必须大于 0"></textarea>
        </div>
        <div class="grid4">
          <div class="field"><label>RET 记录类型数</label><input type="number" min="1" v-model.number="editingAgg.ret" /></div>
          <div class="field"><label>外部只读（EIF）</label>
            <select v-model="editingAgg.external"><option :value="false">否（ILF）</option><option :value="true">是（EIF）</option></select>
          </div>
          <div class="field"><label>计入 FPA</label>
            <select v-model="editingAgg.countable"><option :value="true">计入</option><option :value="false">不计（技术表/值对象）</option></select>
          </div>
          <div class="field"><label>复用档</label>
            <select v-model="editingAgg.reuse">
              <option value="new">新开发 ×1.0</option><option value="mod">改造 ×0.6</option><option value="reuse">复用 ×0.2</option>
            </select>
          </div>
        </div>
        <div class="field"><label>物理表名（留空自动推导）</label><input v-model="editingAgg.tableName" placeholder="t_donation_order" /></div>
      </div>
      <div class="df"><button class="btn" @click="editingAgg = null">取消</button><button class="btn pri" @click="saveAgg">保存并重算</button></div>
    </div>
  </div>

  <!-- 字段弹窗 -->
  <div v-if="editingFields" class="mask" @mousedown.self="editingFields = null">
    <div class="dlg">
      <div class="dh"><h3>「{{ editingFields.name }}」字段清单</h3><button class="x" @click="editingFields = null">×</button></div>
      <div class="db">
        <div class="field">
          <label>每行一个字段：名称,类型,业务含义</label>
          <textarea v-model="editingFields.text" rows="12" class="mono" placeholder="捐赠单号,VARCHAR(64),业务唯一编号&#10;金额,DECIMAL(18,2),本次捐赠折价金额"></textarea>
        </div>
        <div class="hint">DET 自动取这里的行数。id / created_at / deleted 这类技术字段不计入 DET，不要写进来。</div>
      </div>
      <div class="df"><button class="btn" @click="editingFields = null">取消</button><button class="btn pri" @click="saveFields">保存并重算</button></div>
    </div>
  </div>

  <!-- 用例弹窗 -->
  <div v-if="editingUc" class="mask" @mousedown.self="editingUc = null">
    <div class="dlg">
      <div class="dh"><h3>{{ editingUc.id ? '编辑用例' : '新增用例' }}</h3><button class="x" @click="editingUc = null">×</button></div>
      <div class="db">
        <div class="grid3">
          <div class="field"><label>用例名称</label><input v-model="editingUc.name" placeholder="如：新增捐赠单" /></div>
          <div class="field"><label>动作（决定事务类型）</label>
            <select v-model="editingUc.action">
              <option v-for="(v, k) in actionLabel" :key="k" :value="k">{{ v }}（{{ { CREATE: 'EI', UPDATE: 'EI', DELETE: 'EI', APPROVE: 'EI', IMPORT: 'EI', QUERY: 'EQ', EXPORT: 'EO', STAT: 'EO', PRINT: 'EO' }[k] }}）</option>
            </select>
          </div>
          <div class="field"><label>操作角色</label><input v-model="editingUc.actors" /></div>
        </div>
        <div class="field"><label>业务描述</label><input v-model="editingUc.description" /></div>
        <div class="field"><label>界面 / 报文字段（DET 来源，逗号分隔）</label>
          <textarea v-model="editingUc.elements" rows="3" placeholder="捐赠单号,捐赠人姓名,联系方式,金额,捐赠日期"></textarea>
        </div>
        <div class="grid2">
          <div class="field"><label>引用其他聚合（决定 FTR）</label>
            <select multiple v-model="editingUc.refAggregates" style="height:88px">
              <option v-for="a in aggs" :key="a.aggregate.id" :value="String(a.aggregate.id)">{{ a.aggregate.name }}</option>
            </select>
            <div class="hint">所属聚合会自动计入 FTR，这里只选额外引用的。</div>
          </div>
          <div class="field"><label>复用档</label>
            <select v-model="editingUc.reuse">
              <option value="new">新开发 ×1.0</option><option value="mod">改造 ×0.6</option><option value="reuse">复用 ×0.2</option>
            </select>
          </div>
        </div>
      </div>
      <div class="df"><button class="btn" @click="editingUc = null">取消</button><button class="btn pri" @click="saveUc">保存并重算</button></div>
    </div>
  </div>
</template>

<style scoped>
.agg-block { border-bottom: 1px solid var(--line2); padding: 8px 0; }
.agg-block:last-child { border-bottom: none; }
.agg-detail { background: #fbf9f4; border: 1px solid var(--line2); border-radius: 4px; padding: 12px 14px; margin: 8px 0 4px 20px; }
</style>