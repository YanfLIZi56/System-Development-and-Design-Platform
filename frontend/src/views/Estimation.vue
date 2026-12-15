<script setup>
import { computed, onMounted, ref } from 'vue'
import { api, fmt } from '../api'
import { store, toast } from '../store'

const params = ref(null)
const fpa = ref(null)
const saving = ref(false)

const GSC = [
  ['数据通信', '0 单机 / 3 在线交互 / 5 多系统实时'],
  ['分布式处理', '0 无 / 3 分布式处理 / 5 多节点协同'],
  ['性能', '0 无要求 / 3 明确指标 / 5 严格高并发'],
  ['高配置性', '0 常规 / 3 多环境适配 / 5 异构专用设备'],
  ['事务速率', '0 低 / 3 高峰明显 / 5 极高吞吐'],
  ['在线数据录入', '0 无 / 3 较多 / 5 绝大部分在线'],
  ['最终用户效率', '0 无 / 3 明确易用要求 / 5 强交互设计'],
  ['在线更新', '0 无 / 3 日常在线更新 / 5 实时多文件更新'],
  ['复杂处理', '0 简单 / 3 较多校验计算 / 5 复杂算法与规则'],
  ['可复用性', '0 无 / 3 模块可复用 / 5 平台化组件'],
  ['安装简易性', '0 常规 / 3 需数据迁移 / 5 复杂多环境部署'],
  ['运行简易性', '0 常规 / 3 自动备份恢复 / 5 自愈无人值守'],
  ['多站点', '0 单站点 / 3 多站点同构 / 5 异构多站点同步'],
  ['易变更性', '0 无 / 3 规则可配置 / 5 结构可动态配置']
]

const gscArr = computed(() => (params.value?.gsc || '0,0,0,0,0,0,0,0,0,0,0,0,0,0').split(',').map(x => Number(x.trim()) || 0))

async function load() {
  params.value = await api.params(store.projectId)
  fpa.value = await api.fpa(store.projectId)
}
onMounted(load)

async function save() {
  saving.value = true
  params.value.gsc = gscArr.value.join(',')
  await api.saveParams(store.projectId, params.value)
  await api.derive(store.projectId)
  fpa.value = await api.fpa(store.projectId)
  saving.value = false
  toast('参数已保存，估算已重算')
  window.dispatchEvent(new Event('sddp:refresh'))
}

function setGsc(i, v) {
  const arr = [...gscArr.value]
  arr[i] = Number(v)
  params.value.gsc = arr.join(',')
  save()
}

function preset() {
  params.value.gsc = '2,1,3,1,2,3,3,3,3,1,1,1,1,2'
  save()
}

const sum = computed(() => fpa.value?.summary)
const exportUrl = p => `/api/projects/${store.projectId}/export/${p}`
</script>

<template>
  <div v-if="params && sum">
    <div class="kpi">
      <div class="cell"><div class="lab">UFP</div><div class="val">{{ fmt.n1(sum.ufp) }}<small>FP</small></div><div class="sub">{{ sum.itemCount }} 条</div></div>
      <div class="cell"><div class="lab">TDI / VAF</div><div class="val">{{ sum.tdi }}<small>× {{ fmt.n2(sum.vaf) }}</small></div><div class="sub">{{ sum.tdi ? '0.65 + 0.01 × TDI' : 'GSC 未评估，不做调整' }}</div></div>
      <div class="cell"><div class="lab">AFP</div><div class="val">{{ fmt.n1(sum.afp) }}<small>FP</small></div><div class="sub">复用加权 {{ fmt.n1(sum.ufpWeighted) }}</div></div>
      <div class="cell"><div class="lab">工作量</div><div class="val">{{ fmt.n1(sum.days) }}<small>人日</small></div><div class="sub">{{ fmt.n2(sum.months) }} 人月</div></div>
      <div class="cell"><div class="lab">建议报价</div><div class="val">{{ fmt.money(sum.quote) }}<small>元</small></div><div class="sub">单 FP {{ fmt.n0(sum.unitPrice) }} 元</div></div>
    </div>

    <div class="grid2">
      <div class="card" style="margin:0">
        <div class="hd">
          <h2>估算参数</h2>
          <span class="tag">改动即重算</span>
          <div class="sp"><button class="btn sm" @click="preset">填入典型 GSC</button><button class="btn sm pri" :disabled="saving" @click="save">{{ saving ? '计算中…' : '保存并重算' }}</button></div>
        </div>
        <div class="bd">
          <div class="grid3">
            <div class="field"><label>生产率（人时/FP）</label><input type="number" step="0.1" v-model.number="params.productivity" /></div>
            <div class="field"><label>每日工时</label><input type="number" step="0.5" v-model.number="params.hoursPerDay" /></div>
            <div class="field"><label>每月人日</label><input type="number" step="0.25" v-model.number="params.daysPerMonth" /></div>
            <div class="field"><label>人日单价（元）</label><input type="number" step="100" v-model.number="params.rate" /></div>
            <div class="field"><label>风险缓冲</label><input type="number" step="0.01" v-model.number="params.buffer" /></div>
            <div class="field"><label>RUF 新 / 改 / 复</label>
              <div class="row" style="gap:4px">
                <input type="number" step="0.05" v-model.number="params.rufNew" style="flex:1;min-width:0" />
                <input type="number" step="0.05" v-model.number="params.rufMod" style="flex:1;min-width:0" />
                <input type="number" step="0.05" v-model.number="params.rufReuse" style="flex:1;min-width:0" />
              </div>
            </div>
          </div>
          <div class="hint">
            计算链：UFP →（按复用档加权）→ × VAF → AFP → × 生产率 = 人时 → ÷ 每日工时 = 人日 → × 单价 ×（1+缓冲）= 报价。
            参数属于项目资产，换项目不复用，避免"拿旧项目单价套新项目"。
          </div>
        </div>
      </div>

      <div class="card" style="margin:0">
        <div class="hd"><h2>敏感性分析</h2><span class="tag">给甲方看区间，而不是一个数</span></div>
        <div class="bd">
          <table>
            <thead><tr><th>情景</th><th>假设</th><th class="r">人日</th><th class="r">报价（元）</th></tr></thead>
            <tbody>
              <tr v-for="s in sum.scenarios" :key="s.name" :style="s.name === '基准' ? 'background:#f7f4ec' : ''">
                <td><b v-if="s.name === '基准'">{{ s.name }}</b><span v-else>{{ s.name }}</span></td>
                <td class="tiny muted">{{ s.assumption }}</td>
                <td class="r num">{{ fmt.n1(s.days) }}</td>
                <td class="r num">{{ fmt.money(s.quote) }}</td>
              </tr>
            </tbody>
          </table>
          <div style="margin-top:14px">
            <div class="section-title" style="font-size:13px">按类型分布</div>
            <table>
              <thead><tr><th>类型</th><th class="c">数量</th><th class="r">UFP</th><th class="r">占比</th></tr></thead>
              <tbody>
                <tr v-for="(v, k) in sum.byType" :key="k">
                  <td><span class="bdg" :class="'t-' + k">{{ k }}</span></td>
                  <td class="c num">{{ v.count }}</td>
                  <td class="r num">{{ fmt.n1(v.fp) }}</td>
                  <td class="r num">{{ fmt.n1(v.ratio) }}%</td>
                </tr>
              </tbody>
            </table>
          </div>
        </div>
      </div>
    </div>

    <div class="card">
      <div class="hd">
        <h2>14 项系统特征（GSC）</h2>
        <span class="tag">只改动与默认值不同的项，改完自动重算 VAF</span>
      </div>
      <div class="bd">
        <div class="grid2">
          <div v-for="(g, i) in GSC" :key="g[0]" class="row" style="margin-bottom:8px;gap:10px">
            <span style="width:96px;font-size:12.5px">{{ g[0] }}</span>
            <div class="row" style="gap:3px">
              <button v-for="n in [0, 1, 2, 3, 4, 5]" :key="n" class="lv" :class="{ on: gscArr[i] === n }" @click="setGsc(i, n)">{{ n }}</button>
            </div>
            <span class="tiny muted" style="flex:1">{{ g[1] }}</span>
          </div>
        </div>
        <div class="hint" style="margin-top:10px">
          VAF 合法区间 0.65 ～ 1.35。TDI 超过 70 属于极端复杂度，评审通常要求逐项说明理由。
        </div>
      </div>
    </div>

    <div class="card">
      <div class="hd">
        <h2>制品导出</h2>
        <span class="tag">评审要的不是截图，是可核对的表</span>
      </div>
      <div class="bd row" style="gap:8px">
        <a class="btn" :href="exportUrl('fpa.csv')">下载 FPA 明细 CSV</a>
        <a class="btn" :href="exportUrl('design.md')">下载设计说明书 Markdown</a>
        <a class="btn" :href="exportUrl('ddl')" target="_blank">查看建表 DDL</a>
        <a class="btn" :href="exportUrl('openapi')" target="_blank">查看 OpenAPI</a>
      </div>
    </div>
  </div>
  <div v-else class="empty">加载中…</div>
</template>

<style scoped>
.lv { width: 26px; height: 24px; border: 1px solid var(--line); border-radius: 3px; font-size: 12px; background: #fff; color: var(--ink2); }
.lv:hover { border-color: var(--navy2); }
.lv.on { background: var(--navy); border-color: var(--navy); color: #fff; font-weight: 700; }
a.btn { text-decoration: none; display: inline-block; }
</style>