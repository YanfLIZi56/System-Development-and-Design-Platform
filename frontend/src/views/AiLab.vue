<script setup>
import { computed, onMounted, ref } from 'vue'
import { api } from '../api'
import { store, toast } from '../store'

const status = ref(null)
const text = ref('')
const mode = ref('heuristic')
const autoApply = ref(false)
const running = ref(false)
const log = ref([])
const steps = ref([
  { name: '需求解析', sub: '切分需求条目', st: 'idle' },
  { name: '划上下文', sub: '聚类业务边界', st: 'idle' },
  { name: '建聚合', sub: '实体与字段', st: 'idle' },
  { name: '枚举用例', sub: '事务与 DET', st: 'idle' },
  { name: '预检与落候选', sub: '规则扫描', st: 'idle' }
])
const candidates = ref([])
const runs = ref([])
const filterKind = ref('ALL')

const SAMPLE = `一、捐赠受理
1. 工作人员登记捐赠单，录入捐赠人姓名、联系方式、物资名称、规格型号、数量、金额、捐赠日期，支持暂存后提交审核。
2. 审核人员对捐赠单进行审核，通过后生成捐赠编号；审核不通过需填写退回原因。
3. 审核通过后可打印捐赠证书，证书含捐赠人、金额、物资明细与捐赠日期。
4. 按捐赠人姓名、捐赠日期区间、物资名称查询捐赠记录。

二、物资管理
5. 仓库管理员登记物资入库，录入物资名称、分类、规格型号、批次号、入库数量、存放位置、效期。
6. 按分类、名称、批次查询物资库存。
7. 库存低于预警阈值时生成库存预警报表，计算缺口数量与建议采购量。

三、发放管理
8. 登记受助对象信息，录入姓名、证件号、联系电话、家庭住址、困难类型、所属区域，提交审核。
9. 发放经办人登记物资发放，选择受助对象与物资，录入发放数量、发放日期、签收人，扣减库存。
10. 按受助对象、发放日期查询发放记录。

四、查询统计
11. 按月统计捐赠金额与物资数量，生成捐赠统计月报。
12. 按查询条件导出捐赠明细。`

async function load() {
  status.value = await api.aiStatus()
  candidates.value = await api.candidates(store.projectId)
  runs.value = await api.aiRuns(store.projectId)
  if (status.value.llmConfigured) mode.value = 'llm'
}
onMounted(load)

const pending = computed(() => candidates.value.filter(c => c.status === 'PENDING'))
const list = computed(() => {
  const arr = filterKind.value === 'ALL' ? candidates.value : candidates.value.filter(c => c.kind === filterKind.value)
  // 待确认的排在最前，已处理的沉底——一眼看到还有多少要裁决
  return [...arr].sort((a, b) => (a.status === 'PENDING' ? 0 : 1) - (b.status === 'PENDING' ? 0 : 1))
})
const kindLabel = { REQUIREMENT: '需求', CONTEXT: '上下文', AGGREGATE: '聚合', USE_CASE: '用例' }

function parsed(c) {
  try { return JSON.parse(c.payload) } catch { return {} }
}

function summaryOf(c) {
  const p = parsed(c)
  if (c.kind === 'REQUIREMENT') return { title: p.title, note: `${p.code} · ${p.module || '通用'}` }
  if (c.kind === 'CONTEXT') return { title: p.name, note: `${p.type || ''} · ${p.actors || ''}` }
  if (c.kind === 'AGGREGATE') return { title: p.name, note: `${(p.fields || []).length} 字段 · ${p.contextName || ''}` }
  return { title: p.name, note: `${p.action} · ${(p.elements || []).length} DET · ${p.aggregateName || ''}` }
}

async function run() {
  if (!text.value.trim()) return toast('请先粘贴需求文本')
  running.value = true
  log.value = []
  steps.value = steps.value.map(s => ({ ...s, st: 'idle' }))
  steps.value[0].st = 'run'

  const timers = []
  // 步骤动画只是反馈，真实进度以接口返回的日志为准
  for (let i = 1; i < steps.value.length; i++) {
    timers.push(setTimeout(() => {
      if (steps.value[i - 1].st === 'run') steps.value[i - 1].st = 'done'
      if (steps.value[i].st === 'idle') steps.value[i].st = 'run'
    }, 320 * i))
  }

  try {
    const res = await api.aiRun(store.projectId, { text: text.value, mode: mode.value, autoApply: autoApply.value })
    log.value = res.log || []
    steps.value = steps.value.map(s => ({ ...s, st: 'done' }))
    if (!res.ok) steps.value[4].st = 'err'
    await load()
    if (res.run) runs.value = await api.aiRuns(store.projectId)
    toast(res.ok ? `完成：需求 ${res.run?.reqCount ?? 0} 条，用例 ${res.run?.useCaseCount ?? 0} 个` : '流程失败，看日志')
    window.dispatchEvent(new Event('sddp:refresh'))
  } catch (e) {
    log.value.push('错误：' + e.message)
    steps.value[4].st = 'err'
    toast('流程失败')
  } finally {
    timers.forEach(clearTimeout)
    running.value = false
  }
}

async function accept(c) {
  await api.acceptCandidate(c.id)
  await load()
  toast('已采纳')
  window.dispatchEvent(new Event('sddp:refresh'))
}
async function reject(c) {
  await api.rejectCandidate(c.id)
  await load()
}
async function acceptAll() {
  const r = await api.acceptAll(store.projectId)
  await api.derive(store.projectId)
  await load()
  toast(`已采纳 ${r.applied} 项并完成推导`)
  window.dispatchEvent(new Event('sddp:refresh'))
}
</script>

<template>
  <div class="card">
    <div class="hd">
      <h2>AI 实验台</h2>
      <span class="tag">先用规则引擎跑通流程，再用大模型做增量；同一份需求可以两种模式各跑一次对照</span>
      <div class="sp" v-if="status">
        <span class="chip ok">离线规则：可用</span>
        <span class="chip" :class="status.llmConfigured ? 'ok' : 'warn'">
          大模型：{{ status.llmConfigured ? status.model : '未配置 Key' }}
        </span>
      </div>
    </div>
    <div class="bd">
      <div class="steps">
        <div v-for="(s, i) in steps" :key="s.name" class="step" :class="s.st">
          <div class="no">STEP {{ i + 1 }}</div>
          <span class="nm">{{ s.name }}</span>
          <div class="st">{{ s.sub }} · {{ { idle: '待执行', run: '执行中…', done: '✓ 完成', err: '✕ 失败' }[s.st] }}</div>
        </div>
      </div>

      <div class="field" style="margin-top:14px">
        <div class="row" style="margin-bottom:5px">
          <label style="margin:0">需求文本（需求说明书、售前方案、PRD 片段都可直接粘）</label>
          <button class="btn sm" style="margin-left:auto" @click="text = SAMPLE">载入示例需求</button>
        </div>
        <textarea v-model="text" rows="10" placeholder="把需求文档粘进来，点运行。系统会切分需求条目、划分上下文、建聚合与字段、枚举用例，全部作为候选等你确认。"></textarea>
      </div>

      <div class="row" style="gap:10px">
        <div class="field" style="margin:0;width:180px">
          <label>通道</label>
          <select v-model="mode">
            <option value="heuristic">离线规则引擎</option>
            <option value="llm">大模型（OpenAI 兼容）</option>
            <option value="spring-ai">Spring AI ChatClient</option>
          </select>
        </div>
        <label style="display:flex;align-items:center;gap:6px;margin:14px 0 0">
          <input type="checkbox" v-model="autoApply" style="width:auto" />
          <span class="tiny">跑完自动采纳并推导（演示用）</span>
        </label>
        <button class="btn pri" style="margin-left:auto;margin-top:14px" :disabled="running" @click="run">
          {{ running ? '运行中…' : '▶ 运行 Agent 流程' }}
        </button>
      </div>

      <div v-if="log.length" class="logbox" style="margin-top:12px"><span v-for="(l, i) in log" :key="i" :class="l.includes('失败') ? 'hl' : ''">{{ l }}
</span></div>
    </div>
  </div>

  <div class="card">
    <div class="hd">
      <h2>候选对象</h2>
      <span class="tag">必须人工确认才落库——这是防止模型幻觉污染设计基线的唯一办法</span>
      <div class="sp">
        <select v-model="filterKind" style="width:auto">
          <option value="ALL">全部</option>
          <option value="REQUIREMENT">需求</option>
          <option value="CONTEXT">上下文</option>
          <option value="AGGREGATE">聚合</option>
          <option value="USE_CASE">用例</option>
        </select>
        <button class="btn sm pri" :disabled="!pending.length" @click="acceptAll">全部采纳并推导</button>
      </div>
    </div>
    <div class="bd tight">
      <div class="table-wrap" style="max-height:440px">
        <table>
          <thead>
            <tr><th style="width:64px" class="c">类型</th><th>对象</th><th style="width:180px">依据</th><th class="c" style="width:58px">置信度</th><th class="c" style="width:70px">状态</th><th class="c" style="width:110px">操作</th></tr>
          </thead>
          <tbody>
            <tr v-for="c in list" :key="c.id" :style="c.status !== 'PENDING' ? 'opacity:.5' : ''">
              <td class="c"><span class="chip tiny">{{ kindLabel[c.kind] }}</span></td>
              <td>
                <div style="font-weight:600">{{ summaryOf(c).title }}</div>
                <div class="tiny muted">{{ summaryOf(c).note }}</div>
              </td>
              <td class="tiny muted" style="line-height:1.4">{{ c.evidence }}</td>
              <td class="c num tiny">{{ (c.confidence ?? 0).toFixed(2) }}</td>
              <td class="c">
                <span class="chip" :class="c.status === 'ACCEPTED' ? 'ok' : c.status === 'REJECTED' ? 'err' : 'warn'">
                  {{ { PENDING: '待确认', ACCEPTED: '已采纳', REJECTED: '已丢弃' }[c.status] }}
                </span>
              </td>
              <td class="c nowrap">
                <button class="btn sm" :disabled="c.status !== 'PENDING'" @click="accept(c)">采纳</button>
                <button class="btn sm danger" style="margin-left:3px" :disabled="c.status !== 'PENDING'" @click="reject(c)">弃</button>
              </td>
            </tr>
            <tr v-if="!list.length"><td colspan="6" class="empty">还没有候选。粘贴需求文本后运行一次流程。</td></tr>
          </tbody>
        </table>
      </div>
    </div>
  </div>

  <div class="card">
    <div class="hd"><h2>运行记录</h2><span class="tag">同一需求不同通道的产出可以直接对比</span></div>
    <div class="bd tight">
      <table>
        <thead><tr><th>时间</th><th>通道</th><th>模型</th><th class="c">需求</th><th class="c">上下文</th><th class="c">聚合</th><th class="c">用例</th><th class="r">耗时</th><th class="c">状态</th></tr></thead>
        <tbody>
          <tr v-for="r in runs" :key="r.id">
            <td class="tiny mono">{{ new Date(r.createdAt).toLocaleString('zh-CN', { hour12: false }) }}</td>
            <td class="tiny">{{ r.mode }}</td>
            <td class="tiny mono">{{ r.model }}</td>
            <td class="c num">{{ r.reqCount }}</td>
            <td class="c num">{{ r.contextCount }}</td>
            <td class="c num">{{ r.aggregateCount }}</td>
            <td class="c num">{{ r.useCaseCount }}</td>
            <td class="r num tiny">{{ (r.latencyMs / 1000).toFixed(1) }}s</td>
            <td class="c"><span class="chip" :class="r.status === 'SUCCESS' ? 'ok' : 'err'">{{ r.status }}</span></td>
          </tr>
          <tr v-if="!runs.length"><td colspan="9" class="empty">暂无运行记录</td></tr>
        </tbody>
      </table>
    </div>
  </div>
</template>