// Event suffixes identify individual records and must stay out of display text.
export function clinicalEvent(event?: string) {
  if (event === 'MANAGER_NUDGE') return '管理者催办接诊'
  if (event === 'FOLLOW_UP_REQUEST') return '管理者请求复查'
  if (event === 'FOLLOW_UP_RECORDED') return '主诊已记录复查结果'
  if (event === 'TRIAGE_WITHDRAW') return '上报已撤销'
  if (event === 'CANCELLED') return '待办已取消'
  if (event?.startsWith('CONSULT_ENDED_')) return '会诊未收到意见，邀请已失效，请按需重新邀请'
  if (event?.startsWith('ADOPTION_RECHECK_')) return '辅助草稿引用已撤回，请复核病例'
  if (event?.startsWith('TRIAGE_CASE_CLOSE_')) return '病例已结案'
  if (event?.startsWith('TRIAGE_CASE_REOPEN_')) return '病例已重开'
  if (event?.startsWith('CARE_'))
    return (
      (
        {
          BLOCK: '任务受阻',
          PARTIAL: '部分完成',
          COMPLETE: '执行完成',
          TERMINATE: '任务终止',
          LATE: '历史补传待核实',
        } as Record<string, string>
      )[event.split('_')[1]!] || '处置进度更新'
    )
  if (event?.startsWith('OPINION_')) return '已收到会诊意见'
}
