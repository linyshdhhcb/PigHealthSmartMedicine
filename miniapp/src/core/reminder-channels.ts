export type Channel = 'GATEWAY' | 'EMAIL'
export type Delivery = { id: string; state: string; attempt?: number; retries: number; lastError?: string | null
  createdAt?: string | null; nextAt?: string | null; sentAt?: string | null; failedAt?: string | null; retryable?: boolean }
export type ReminderChannel = { channel: Channel; configured: boolean; eligible: boolean; subscriptionId?: string | null; items?: Delivery[] }
export type Reminders = { configured: boolean; subscriptionId?: string | null; items?: Delivery[]; channels?: ReminderChannel[] }
export function reminderChannels(data?: Reminders): ReminderChannel[] {
  if (!data) return []
  // Older backends support only the explicit gateway channel.
  if (!Array.isArray(data.channels)) return [{channel:'GATEWAY',configured:data.configured,eligible:true,subscriptionId:data.subscriptionId,items:data.items}]
  return (['GATEWAY','EMAIL'] as const).flatMap(channel => {
    const value=data.channels!.find(item=>item.channel===channel)
    return value ? [value] : []
  })
}
export function deliveryLabel(row: Delivery) {
  if (row.state==='SENT') return '通道已接收（非已读）'
  if (row.state==='SENDING') return '正在投递'
  if (row.state==='WAITING') return '等待投递'
  if (row.state==='FAILED') return row.lastError==='UNKNOWN' ? '接收结果未知，不再重复投递' : '投递失败'
  return '状态待核对'
}
export function mayRetry(channel: ReminderChannel,row: Delivery) {
  return channel.configured && channel.eligible && !!channel.subscriptionId && row.state==='FAILED' &&
    row.lastError!=='UNKNOWN' && (typeof row.retryable==='boolean' ? row.retryable : channel.channel==='GATEWAY' && row.retries<3)
}
export function channelLabel(channel: Channel) { return channel==='EMAIL' ? '邮箱提醒' : '组织网关提醒' }
