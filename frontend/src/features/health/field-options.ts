import type { useSession } from '@/stores/session'
import type { Row } from '@/types/session'
import type { Candidate, Position } from './model'

type Session = Pick<ReturnType<typeof useSession>, 'api' | 'base' | 'manager' | 'farm'>

function positionsOf(directory: Record<string, Row[]>): Position[] {
  const pens = new Map(directory.pens!.map(p => [p.id, p]))
  const houses = new Map(directory.houses!.map(h => [h.id, h]))
  return directory.balances!.filter(row => row.count > 0).map(b => {
    const pen = pens.get(b.penId)
    const house = pen && houses.get(pen.houseId)
    if (!pen || !house) throw new Error('场舍与存栏信息不一致，请刷新后重试')
    return {
      penId: b.penId,
      batchId: b.batchId,
      houseId: house.id,
      count: b.count,
      label: [house.name, pen.name, b.code, b.count + ' 头'].join(' · '),
    }
  })
}

// No directory or assignment data is kept between edits. A roster may have
// changed after opening the list, and the server still validates every command.
export async function fieldOptions(session: Session, action: string) {
  const needsPositions = ['临时上报', '新建计划', '调整计划'].includes(action)
  const needsCandidates = ['新建计划', '调整计划', '重新分派', '安排值班', '分派兽医', '改派补充'].includes(action)
  if (!session.farm || (needsCandidates && !session.manager))
    throw new Error('猪场或分派权限已变化，请刷新后重试')
  const [positions, candidates] = await Promise.all([
    needsPositions
      ? session.api<Record<string, Row[]>>(session.base + '/directory').then(positionsOf)
      : [],
    needsCandidates ? session.api<Candidate[]>(session.base + '/duty-candidates') : [],
  ])
  return { positions, candidates }
}
