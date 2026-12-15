import axios from 'axios'

const http = axios.create({ baseURL: '/api', timeout: 120000 })

http.interceptors.response.use(
  r => r.data,
  e => {
    const msg = e.response?.data?.message || e.message
    return Promise.reject(new Error(msg))
  }
)

export const api = {
  projects: () => http.get('/projects'),
  createProject: p => http.post('/projects', p),
  project: id => http.get(`/projects/${id}`),
  updateProject: (id, p) => http.put(`/projects/${id}`, p),
  overview: id => http.get(`/projects/${id}/overview`),
  params: id => http.get(`/projects/${id}/params`),
  saveParams: (id, p) => http.put(`/projects/${id}/params`, p),

  requirements: id => http.get(`/projects/${id}/requirements`),
  addRequirement: (id, r) => http.post(`/projects/${id}/requirements`, r),
  updateRequirement: (id, rid, r) => http.put(`/projects/${id}/requirements/${rid}`, r),
  deleteRequirement: (id, rid) => http.delete(`/projects/${id}/requirements/${rid}`),

  contexts: id => http.get(`/projects/${id}/contexts`),
  addContext: (id, c) => http.post(`/projects/${id}/contexts`, c),
  updateContext: (id, cid, c) => http.put(`/projects/${id}/contexts/${cid}`, c),
  deleteContext: (id, cid) => http.delete(`/projects/${id}/contexts/${cid}`),

  aggregates: id => http.get(`/projects/${id}/aggregates`),
  addAggregate: (id, a) => http.post(`/projects/${id}/aggregates`, a),
  updateAggregate: (id, aid, a) => http.put(`/projects/${id}/aggregates/${aid}`, a),
  deleteAggregate: (id, aid) => http.delete(`/projects/${id}/aggregates/${aid}`),
  saveFields: (id, aid, fields) => http.put(`/projects/${id}/aggregates/${aid}/fields`, fields),

  useCases: id => http.get(`/projects/${id}/use-cases`),
  addUseCase: (id, u) => http.post(`/projects/${id}/use-cases`, u),
  updateUseCase: (id, uid, u) => http.put(`/projects/${id}/use-cases/${uid}`, u),
  deleteUseCase: (id, uid) => http.delete(`/projects/${id}/use-cases/${uid}`),

  derive: id => http.post(`/projects/${id}/derive`),

  business: id => http.get(`/projects/${id}/views/business`),
  domain: id => http.get(`/projects/${id}/views/domain`),
  fpa: id => http.get(`/projects/${id}/views/fpa`),

  openapi: id => http.get(`/projects/${id}/export/openapi`),
  ddl: id => http.get(`/projects/${id}/export/ddl`),
  designMd: id => http.get(`/projects/${id}/export/design.md`),

  aiStatus: () => http.get('/ai/status'),
  aiRun: (id, body) => http.post(`/projects/${id}/ai/run`, body),
  candidates: (id, status) => http.get(`/projects/${id}/ai/candidates`, { params: { status } }),
  acceptCandidate: cid => http.post(`/ai/candidates/${cid}/accept`),
  rejectCandidate: cid => http.post(`/ai/candidates/${cid}/reject`),
  acceptAll: id => http.post(`/projects/${id}/ai/accept-all`),
  aiRuns: id => http.get(`/projects/${id}/ai/runs`)
}

export const fmt = {
  n1: v => Number(v ?? 0).toLocaleString('zh-CN', { minimumFractionDigits: 1, maximumFractionDigits: 1 }),
  n2: v => Number(v ?? 0).toLocaleString('zh-CN', { minimumFractionDigits: 2, maximumFractionDigits: 2 }),
  n0: v => Math.round(Number(v ?? 0)).toLocaleString('zh-CN'),
  money: v => Math.round(Number(v ?? 0)).toLocaleString('zh-CN')
}
