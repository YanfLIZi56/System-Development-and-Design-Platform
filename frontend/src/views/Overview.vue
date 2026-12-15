<script setup>
import { computed, onMounted, ref } from 'vue'
import { api, fmt } from '../api'
import { store, go, toast, refreshOverview } from '../store'

const ov = ref(null)
const loading = ref(true)

async function load() {
  loading.value = true
  ov.value = await api.overview(store.projectId)
  store.overview = ov.value
  loading.value = false
}
onMounted(load)

const chain = computed(() => ov.value?.chain || {})
const est = computed(() => ov.value?.estimation || {})
const issues = computed(() => ov.value?.issues || {})

const stages = computed(() => [
  { key: 'requirements', label: '需求条目', n: chain.value.requirements, view: 'requirements', note: '单一真源，编码贯穿到功能点' },
  { key: 'contexts', label: '限界上下文', n: chain.value.contexts, view: 'model', note: '业务边界，对应客户视图的模块' },
  { key: 'aggregates', label: '聚合 / 数据功能', n: chain.value.aggregates, view: 'model', note: '聚合根 → ILF，不是表 → ILF' },
  { key: 'useCases', label: '用例 / 事务', n: chain.value.useCases, view: 'model', note: 'Command→EI，Query→EQ，Report→EO' },
  { key: 'apis', label: '接口契约', n: chain.value.apis, view: 'contracts', note: '由用例推导，可导出 OpenAPI' },
  { key: 'fpItems', label: '功能点', n: chain.value.fpItems, view: 'estimation', note: '按 IFPUG 矩阵自动定级' }
])
</script>

<template>
  <div v-if="ov">
    <div class="kpi">
      <div class="cell">
        <div class="lab">未调整功能点 UFP</div>
        <div class="val">{{ fmt.n1(est.ufp) }}<small>FP</small></div>
        <div class="sub">{{ est.itemCount }} 条功能点 · 复用加权 {{ fmt.n1(est.ufpWeighted) }}</div>
      </div>
      <div class="cell">
        <div class="lab">调整后功能点 AFP</div>
        <div class="val">{{ fmt.n1(est.afp) }}<small>FP</small></div>
        <div class="sub">VAF {{ fmt.n2(est.vaf) }} · TDI {{ est.tdi }}</div>
      </div>
      <div class="cell">
        <div class="lab">工作量</div>
        <div class="val">{{ fmt.n1(est.days) }}<small>人日</small></div>
        <div class="sub">{{ fmt.n1(est.hours) }} 人时 · {{ fmt.n2(est.months) }} 人月</div>
      </div>
      <div class="cell">
        <div class="lab">人力成本</div>
        <div class="val">{{ fmt.money(est.cost) }}<small>元</small></div>
        <div class="sub">风险缓冲后计入报价</div>
      </div>
      <div class="cell">
        <div class="lab">建议报价</div>
        <div class="val">{{ fmt.money(est.quote) }}<small>元</small></div>
        <div class="sub">单 FP 均价 {{ fmt.n0(est.unitPrice) }} 元</div>
      </div>
    </div>

    <div class="card">
      <div class="hd">
        <h2>追溯链</h2>
        <span class="tag">每一环都能点进去，改模型即改估算</span>
      </div>
      <div class="bd">
        <div style="display:grid;grid-template-columns:repeat(6,1fr);gap:0;border:1px solid var(--line);border-radius:5px;overflow:hidden">
          <div v-for="(s, i) in stages" :key="s.key" class="stage" @click="go(s.view)">
            <div class="tiny muted" style="letter-spacing:.1em">STEP {{ i + 1 }}</div>
            <div class="num" style="font-family:'Noto Serif SC',Georgia,serif;font-size:26px;color:var(--navy);line-height:1.2">{{ s.n ?? 0 }}</div>
            <div style="font-weight:700;font-size:13px">{{ s.label }}</div>
            <div class="tiny muted" style="margin-top:2px">{{ s.note }}</div>
          </div>
        </div>
        <div class="hint" style="margin-top:10px">
          设计变更只需要改模型，功能点、接口、门禁结论全部随之重算——这是把估算做成"副产物"的前提。
        </div>
      </div>
    </div>

    <div class="grid2">
      <div class="card" style="margin:0">
        <div class="hd"><h2>当前卡点</h2><span class="tag">按重要性排序</span></div>
        <div class="bd">
          <div v-for="(a, i) in ov.nextActions" :key="i" class="row" style="align-items:flex-start;margin-bottom:10px">
            <span class="chip" :class="i === 0 ? 'warn' : ''">P{{ i + 1 }}</span>
            <span>{{ a }}</span>
          </div>
          <div class="row" style="margin-top:14px;gap:8px">
            <button class="btn sm pri" @click="go('ai')">去 AI 实验台</button>
            <button class="btn sm" @click="go('estimation')">看估算明细</button>
          </div>
        </div>
      </div>

      <div class="card" style="margin:0">
        <div class="hd"><h2>门禁结论</h2></div>
        <div class="bd">
          <div class="grid3">
            <div>
              <div class="tiny muted">必须修正</div>
              <div class="num" style="font-family:'Noto Serif SC',serif;font-size:24px;color:var(--red)">{{ issues.errors }}</div>
            </div>
            <div>
              <div class="tiny muted">建议核对</div>
              <div class="num" style="font-family:'Noto Serif SC',serif;font-size:24px;color:var(--amber)">{{ issues.warns }}</div>
            </div>
            <div>
              <div class="tiny muted">结论</div>
              <div style="font-weight:700;margin-top:6px" :style="{ color: issues.errors ? 'var(--red)' : 'var(--green)' }">
                {{ issues.errors ? '不可提交评审' : '可提交评审' }}
              </div>
            </div>
          </div>
          <div class="hint" style="margin-top:12px">
            门禁只报两类问题：会系统性影响 FP 的（缺 ILF、EI 无 FTR），以及评审一定会问的（追溯、重复、类型误判）。
          </div>
        </div>
      </div>
    </div>

    <div class="card">
      <div class="hd"><h2>按模块分布</h2><span class="tag">客户与评审都会先看这一张</span></div>
      <div class="bd tight">
        <table>
          <thead><tr><th>模块</th><th class="c">功能点数</th><th class="r">UFP</th><th class="r">复用加权</th><th class="r">占比</th><th style="width:34%">占比条</th></tr></thead>
          <tbody>
            <tr v-for="(v, k) in est.byModule" :key="k">
              <td>{{ k }}</td>
              <td class="c num">{{ v.count }}</td>
              <td class="r num">{{ fmt.n1(v.fp) }}</td>
              <td class="r num">{{ fmt.n1(v.weighted) }}</td>
              <td class="r num">{{ fmt.n1(v.ratio) }}%</td>
              <td>
                <div style="height:6px;background:#eee9dd;border-radius:3px;overflow:hidden">
                  <div :style="{ width: v.ratio + '%', height: '100%', background: 'linear-gradient(90deg,#1e3a5c,#2f5b86)' }"></div>
                </div>
              </td>
            </tr>
          </tbody>
        </table>
      </div>
    </div>
  </div>
  <div v-else class="empty">加载中…</div>
</template>

<style scoped>
.stage { padding: 14px 16px; border-right: 1px solid var(--line2); cursor: pointer; transition: .15s; background: #fff; }
.stage:last-child { border-right: none; }
.stage:hover { background: #f7f4ec; }
</style>