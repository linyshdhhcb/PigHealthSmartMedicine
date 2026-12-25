export interface Row {
  proposedCount?: number
  initial?: string
  snapshot?: string
  reason?: string
  resolution?: string
  eventId?: string
  movement?: string
  effectiveCount?: number
  correctsId?: string
  earTags?: string
  type?: string
  earTag?: string
  grantId: string
  activated: boolean
  recipient: boolean
  id: string
  code: string
  login: string
  name: string
  status: string
  enabled: boolean
  admin: boolean
  rowVersion: number
  houseId: string
  penId: string
  batchId: string
  count: number
  version: number
  archived: boolean
  roles: string
  grantDetails?: string
  validTo?: string
}
export interface UserProfile {
  accountId: string
  login: string
  displayName: string
  realName: string
  phone: string
  email: string | null
  emailVerifiedAt: string | null
  bio: string
  avatarData: string | null
  rowVersion: number
  updatedAt: string | null
  emailVerificationEnabled: boolean
}
export interface Identity {
  user: {
    id?: string
    login: string
    sessionId: string
    spaceId: string | null
    contextVersion: number
    expiresAt: string
    admin: boolean
  }
  spaces: Row[]
  bindings: { role: string }[]
}
