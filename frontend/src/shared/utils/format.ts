export const time = (value: string) =>
  value ? new Date(value).toLocaleString('zh-CN', { hour12: false }) : '—'
export const err = (e: unknown) =>
  e instanceof Error && !(e instanceof TypeError) ? e.message : '连接失败，请检查网络后重试'
