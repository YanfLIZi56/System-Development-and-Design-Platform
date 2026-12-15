<script setup>
import { computed, onMounted, ref } from 'vue'
import { api, fmt } from '../api'
import { store, toast } from '../store'
import Graph from '../components/Graph.vue'

const tab = ref('business')
const biz = ref(null)
const domain = ref(null)
const fpa = ref(null)
const openIssue = ref(null)

async function load() {
  biz.value = await api.business(store.projectId)
  domain.value = await api.domain(store.projectId)
  fpa.value = await api.fpa(store.projectId)
}
onMounted(load)

const summary = computed(() => fpa.value?.summary)
const issues = computed(() => fpa.value?.issues || [])
const errors = computed(() => issues.value.filter(i => i.severity === 'ERROR'))
const warns = computed(() => issues.value.filter(i => i.severity === 'WARN'))

function printReport() {
  window.print()
}
</script>

<template>
  <div class="card">
    <div class="hd">
      <h2>三套视图</h2>
      <span class="tag">同一份模型的三个切面：客户看流程、开发看依赖、评审看依据</span>
      <div class="sp">
        <button class="btn sm" v-if="tab === 'fpa'" @click="printReport">打印</button>
      </div>
    </div>
    <div class="bd">
      <div class="tabs">
        <button :class="{ on: tab === 'business' }" @click="tab = 'business'">业务视图 · 给客户</button>
        <button :class="{ on: tab === 'domain' }" @click="tab = 'domain'">领域视图 · 给开发</button>
        <button :class="{ on: tab === 'fpa' }" @click="tab = 'fpa'">评审视图 · 给评审</button>
      </div>

      <!-- 业务视图 -->
      <div v-if="tab === 'business' && biz">
        <div class="row" style="margin-bottom:12px">
          <b style="font-family:'Noto Serif SC',serif">{{ biz.projectName }}</b>
          <span class="tiny muted">委托方：{{ biz.client }}</span>
          <span class="chip" style="margin-left:auto">共 {{ biz.modules.length }} 个模块</span>
        </div>
        <div class="escope">{{ biz.scope }}</div>

        <div class="flow">
          <div v-for="(m, i) in biz.modules" :key="m.name" class="fmod">
            <div class="fhead">
              <span class="fno">0{{ i + 1 }}</span>
              <b>{{ m.name }}</b>
              <span class="tiny muted">{{ m.actors }}</span>
            </div>
            <div class="fbody">
              <div class="tiny muted" style="margin-bottom:6px">涉及单据</div>
              <div class="row" style="gap:5px;margin-bottom:10px">
                <span v-for="d in m.documents" :key="d.name" class="chip" :class="d.external ? '' : 'navy'">
                  {{ d.name }}{{ d.external ? '（外部）' : '' }}
                </span>
                <span v-if="!m.documents.length" class="tiny muted">—</span>
              </div>
              <div class="tiny muted" style="margin-bottom:6px">业务步骤（{{ m.steps.length }}）</div>
              <ol class="steps-list">
                <li v-for="s in m.steps" :key="s.no">
                  <span class="who">{{ s.who }}</span>
                  <span class="what">{{ s.what }}</span>
                  <span class="obj">{{ s.object }}</span>
                </li>
              </ol>
            </div>
          </div>
        </div>

        <div class="legend card" style="margin-top:16px">
          <div class="bd">
            <div class="section-title" style="font-size:13px">读图说明</div>
            <div class="grid3">
              <div v-for="l in biz.legend" :key="l.term">
                <b style="font-size:13px">{{ l.term }}</b>
                <div class="tiny muted">{{ l.meaning }}</div>
              </div>
            </div>
            <div class="hint" style="margin-top:10px">
              这一页刻意不出现类名、接口、表结构——客户关心的是"谁、在哪个模块、处理什么单据"，技术细节放到开发视图。
            </div>
          </div>
        </div>
      </div>

      <!-- 领域视图 -->
      <div v-if="tab === 'domain' && domain">
        <div class="row" style="margin-bottom:10px">
          <span class="chip navy">{{ domain.stats.contexts }} 上下文</span>
          <span class="chip navy">{{ domain.stats.aggregates }} 聚合</span>
          <span class="chip navy">{{ domain.stats.useCases }} 用例</span>
          <span class="chip navy">{{ domain.stats.apis }} 接口</span>
          <span class="tiny muted" style="margin-left:auto">从左到右：上下文 → 聚合 → 用例 → 接口</span>
        </div>
        <Graph :nodes="domain.nodes" :edges="domain.edges" />

        <div class="grid2" style="margin-top:16px">
          <div>
            <div class="section-title" style="font-size:13px">聚合清单（开发从这里建类）</div>
            <table>
              <thead><tr><th>类名</th><th>表名</th><th class="c">数据功能</th></tr></thead>
              <tbody>
                <tr v-for="n in domain.nodes.filter(x => x.type === 'aggregate')" :key="n.id">
                  <td class="mono">{{ n.label }}</td>
                  <td class="mono tiny">{{ n.table }}</td>
                  <td class="c"><span class="bdg" :class="n.sub.includes('EIF') ? 't-EIF' : 't-ILF'">{{ n.sub.includes('EIF') ? 'EIF' : 'ILF' }}</span></td>
                </tr>
              </tbody>
            </table>
          </div>
          <div>
            <div class="section-title" style="font-size:13px">依赖关系（谁能调谁）</div>
            <div class="tiny muted" style="line-height:1.9">
              <div v-for="(e, i) in domain.edges.filter(x => x.label === '拥有').slice(0, 12)" :key="i">
                <span class="mono">{{ domain.nodes.find(n => n.id === e.source)?.label }}</span>
                <span style="color:var(--gold)"> → 拥有 → </span>
                <span>{{ domain.nodes.find(n => n.id === e.target)?.label }}</span>
              </div>
            </div>
            <div class="hint">聚合之间不允许直接改对方状态，只能通过用例（应用服务）调用——这是避免"大泥球"的第一条纪律。</div>
          </div>
        </div>
      </div>

      <!-- 评审视图 -->
      <div v-if="tab === 'fpa' && fpa">
        <div class="grid4" style="margin-bottom:14px">
          <div class="cell card" style="margin:0;padding:11px 14px">
            <div class="tiny muted">UFP</div>
            <div style="font-family:'Noto Serif SC',serif;font-size:22px;color:var(--navy)">{{ fmt.n1(summary.ufp) }}</div>
          </div>
          <div class="cell card" style="margin:0;padding:11px 14px">
            <div class="tiny muted">复用加权 / VAF</div>
            <div style="font-family:'Noto Serif SC',serif;font-size:22px;color:var(--navy)">
              {{ fmt.n1(summary.ufpWeighted) }} <small style="font-size:12px;color:var(--muted)">× {{ fmt.n2(summary.vaf) }}</small>
            </div>
          </div>
          <div class="cell card" style="margin:0;padding:11px 14px">
            <div class="tiny muted">AFP</div>
            <div style="font-family:'Noto Serif SC',serif;font-size:22px;color:var(--navy)">{{ fmt.n1(summary.afp) }}</div>
          </div>
          <div class="cell card" style="margin:0;padding:11px 14px">
            <div class="tiny muted">门禁</div>
            <div style="font-weight:700;margin-top:4px" :style="{ color: fpa.readyForReview ? 'var(--green)' : 'var(--red)' }">
              {{ fpa.readyForReview ? '可提交评审' : errors.length + ' 项阻断' }}
            </div>
          </div>
        </div>

        <div class="table-wrap" style="max-height:420px;border:1px solid var(--line);border-radius:4px">
          <table>
            <thead>
              <tr>
                <th style="width:30px" class="c">#</th><th style="width:96px">模块</th><th>功能点</th>
                <th class="c" style="width:52px">类型</th><th class="c" style="width:44px">DET</th>
                <th class="c" style="width:44px">RET</th><th class="c" style="width:44px">FTR</th>
                <th class="c" style="width:56px">复杂度</th><th class="c" style="width:44px">FP</th>
                <th class="r" style="width:56px">加权</th><th style="width:22%">推导依据</th>
              </tr>
            </thead>
            <tbody>
              <tr v-for="(it, i) in fpa.items" :key="it.id">
                <td class="c tiny">{{ i + 1 }}</td>
                <td class="tiny">{{ it.module }}</td>
                <td>{{ it.name }}</td>
                <td class="c"><span class="bdg" :class="'t-' + it.fpType">{{ it.fpType }}</span></td>
                <td class="c num">{{ it.det }}</td>
                <td class="c num">{{ it.ret || '—' }}</td>
                <td class="c num">{{ it.ftr || '—' }}</td>
                <td class="c"><span class="cpl" :class="it.complexity">{{ it.complexity }}</span></td>
                <td class="c num" style="font-weight:700">{{ it.weight }}</td>
                <td class="r num">{{ fmt.n1(it.fpAdj) }}</td>
                <td class="tiny muted" style="line-height:1.4">{{ it.basis }}</td>
              </tr>
            </tbody>
          </table>
        </div>

        <div style="margin-top:16px">
          <div class="row" style="margin-bottom:8px">
            <div class="section-title" style="margin:0;font-size:13px">门禁明细</div>
            <span class="chip err">{{ errors.length }} 阻断</span>
            <span class="chip warn">{{ warns.length }} 核对</span>
          </div>
          <div v-for="it in issues.slice(0, 12)" :key="it.id" class="issue" :class="it.severity.toLowerCase()">
            <div class="row">
              <span class="chip" :class="it.severity === 'ERROR' ? 'err' : it.severity === 'WARN' ? 'warn' : ''">{{ it.ruleCode }}</span>
              <b style="font-size:13px">{{ it.title }}</b>
            </div>
            <div class="tiny muted" style="margin-top:3px">{{ it.message }}</div>
            <div class="tiny" style="margin-top:3px;color:var(--navy)">建议：{{ it.suggestion }}</div>
          </div>
          <div v-if="!issues.length" class="empty">未发现问题。</div>
        </div>

        <details style="margin-top:16px">
          <summary class="tiny muted" style="cursor:pointer">查看全部 {{ fpa.rules.length }} 条门禁规则</summary>
          <div class="tiny muted" style="line-height:1.9;margin-top:8px">
            <div v-for="r in fpa.rules" :key="r">{{ r }}</div>
          </div>
        </details>
      </div>
    </div>
  </div>
</template>

<style scoped>
.escope { background: #fbf9f4; border-left: 3px solid var(--gold); padding: 8px 12px; font-size: 12.5px; color: var(--ink2); margin-bottom: 16px; line-height: 1.7; }
.flow { display: grid; grid-template-columns: repeat(auto-fit, minmax(260px, 1fr)); gap: 12px; }
.fmod { border: 1px solid var(--line); border-radius: 5px; background: #fff; overflow: hidden; }
.fhead { display: flex; align-items: baseline; gap: 8px; padding: 10px 12px; background: #1e3a5c; color: #fff; }
.fhead .fno { font-size: 11px; color: #e8c07a; letter-spacing: .1em; }
.fhead .tiny { color: #a9c3db; margin-left: auto; }
.fbody { padding: 12px; }
.steps-list { margin: 0; padding-left: 18px; font-size: 12.5px; line-height: 1.9; }
.steps-list li::marker { color: var(--gold); font-weight: 700; }
.who { color: var(--navy); font-weight: 600; }
.what { color: var(--ink2); }
.obj { color: var(--muted); }
.issue { border: 1px solid var(--line2); border-left: 3px solid var(--navy2); border-radius: 4px; padding: 9px 12px; margin-bottom: 8px; background: #fff; }
.issue.error { border-left-color: var(--red); }
.issue.warn { border-left-color: var(--amber); }
@media print { .side, .topbar, .tabs { display: none !important; } }
</style>