import { CircleCheck, Clock, Document, Loading } from '@element-plus/icons-vue'

export const STATUS_BOARD_META = [
  { key: 'all', label: '总表单', icon: Document, tone: 'tone-total' },
  { key: '待办', label: '待办', icon: Clock, tone: 'tone-pending' },
  { key: '已外发', label: '已外发', icon: Loading, tone: 'tone-processing' },
  { key: '结案', label: '结案', icon: CircleCheck, tone: 'tone-done' }
]

export function emptyStatusBoardCounts() {
  return {
    total: 0,
    待办: 0,
    已外发: 0,
    结案: 0
  }
}

export function buildStatusBoardCards(formCounts = {}) {
  const counts = { ...emptyStatusBoardCounts(), ...formCounts }
  return STATUS_BOARD_META.map(meta => ({
    ...meta,
    count: meta.key === 'all' ? (Number(counts.total) || 0) : (Number(counts[meta.key]) || 0)
  }))
}
