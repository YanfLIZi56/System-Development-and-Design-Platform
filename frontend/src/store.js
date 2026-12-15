import { reactive } from 'vue'
import { api } from './api'

/** 极简全局状态：当前项目 + 当前视图。够用就好，不引入 pinia。 */
export const store = reactive({
  projects: [],
  projectId: null,
  view: 'overview',
  overview: null,
  loading: false,
  toast: { text: '', show: false }
})

export async function loadProjects() {
  store.projects = await api.projects()
  const saved = Number(localStorage.getItem('sddp.projectId'))
  if (saved && store.projects.some(p => p.id === saved)) {
    store.projectId = saved
  }
  if (!store.projectId && store.projects.length) {
    store.projectId = store.projects[0].id
    localStorage.setItem('sddp.projectId', String(store.projectId))
  }
}

export async function refreshOverview() {
  if (!store.projectId) return
  store.overview = await api.overview(store.projectId)
}

export function go(view) {
  store.view = view
  window.scrollTo({ top: 0, behavior: 'smooth' })
}

let timer = null
export function toast(text) {
  store.toast = { text, show: true }
  clearTimeout(timer)
  timer = setTimeout(() => (store.toast.show = false), 2200)
}
