export type Kind = 'DISEASE' | 'MEDICINE'
export interface Reference { kind: Kind; slug: string; title: string }
export interface Entry extends Reference {
  aliases: string[]
  category: string
  summary: string
  cautions: string
  source: string
  sourceUrl: string
}
export const rootOf = (kind: Kind) => kind === 'DISEASE' ? '/diseases' : '/medicines'
export const detailOf = (row: Reference) => rootOf(row.kind) + '/' + encodeURIComponent(row.slug)
export const labelOf = (kind: Kind) => kind === 'DISEASE' ? '疾病百科' : '药品查询'
export function matching(rows: Entry[], query: string, category: string) {
  const normalized = (text: string) => text.normalize('NFKC').replace(/\s+/g, '').toLowerCase()
  const term = normalized(query)
  return rows.filter(row => !category || row.category === category)
    .map(row => {
      const names = [row.title, ...row.aliases].map(normalized)
      const relevance = !term ? 1 : names.includes(term) ? 4 :
        names.some(v => v.includes(term)) ? 3 :
        [row.category, row.summary, row.cautions].some(v => normalized(v).includes(term)) ? 1 : 0
      return { row, relevance }
    })
    .filter(hit => hit.relevance)
    .sort((a,b) => b.relevance - a.relevance)
    .map(hit => hit.row)
}

export async function catalog(kind: Kind, signal: AbortSignal): Promise<Entry[]> {
  const response = await fetch('/api/v1/public/catalog?kind=' + kind, {
    signal, credentials: 'omit', redirect: 'error',
  })
  if (!response.ok) throw new Error('目录暂时无法访问')
  const rows: Entry[] = await response.json()
  if (!Array.isArray(rows) || rows.some(row => row.kind !== kind || !row.sourceUrl.startsWith('https://')
    || !Array.isArray(row.aliases))) throw new Error('无法读取目录')
  return rows
}
