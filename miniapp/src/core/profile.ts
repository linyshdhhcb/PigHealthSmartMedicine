export type UserProfile = {
  accountId: string; login: string; displayName: string; realName: string; phone: string
  email: string | null; emailVerifiedAt: string | null; bio: string; avatarData: string | null
  rowVersion: number; updatedAt: string | null; emailVerificationEnabled: boolean
}
export type ProfileForm = { displayName: string; realName: string; phone: string; bio: string; email: string }
export const emptyProfileForm = (): ProfileForm => ({displayName:'',realName:'',phone:'',bio:'',email:''})
export function profileForm(p: UserProfile): ProfileForm {
  return {displayName:p.displayName,realName:p.realName,phone:p.phone,bio:p.bio,email:p.email || ''}
}
export function validEmail(input: string) {
  const value = input.trim().toLowerCase()
  if (value.length > 254 || !/^[a-z0-9.!#$%&'*+/=?^_`{|}~-]{1,64}@[a-z0-9-]+(?:[.][a-z0-9-]+)+$/.test(value)) return false
  const [local, domain] = value.split('@')
  return !!local && !local.startsWith('.') && !local.endsWith('.') && !local.includes('..') &&
    domain.split('.').every(part => part.length <= 63 && !part.startsWith('-') && !part.endsWith('-'))
}
export function normalizeProfile(form: ProfileForm, current: UserProfile) {
  const clean = (value: string, max: number, multiline = false) => {
    const text = value.trim()
    if (text.length > max || (multiline ? /[\x00-\x08\x0b\x0c\x0e-\x1f\x7f-\x9f]/ : /[\x00-\x1f\x7f-\x9f]/).test(text))
      throw Error('个人资料长度或字符不符合要求')
    return text
  }
  const phone = clean(form.phone,32)
  if (phone && !/^[+0-9() -]{5,32}$/.test(phone)) throw Error('请填写有效联系电话')
  const email = current.emailVerificationEnabled ? current.email : form.email.trim().toLowerCase() || null
  if (email && !validEmail(email)) throw Error('请填写有效邮箱地址')
  return { displayName:clean(form.displayName,48), realName:clean(form.realName,48), phone,
    bio:clean(form.bio,500,true), email }
}
export function safeAvatarData(value: unknown): string | null {
  // Backend re-encodes to a bounded 192px PNG. Reject external URLs, other data
  // types, malformed/oversized base64 and unexpected signatures.
  return typeof value === 'string' && value.length <= 349550 &&
    /^data:image\/png;base64,iVBORw0KGgo[A-Za-z0-9+/]*={0,2}$/.test(value) ? value : null
}
export function validateAvatarFile(size: number, image: { type?: string; width: number; height: number }) {
  if (!Number.isFinite(size) || !Number.isFinite(image.width) || !Number.isFinite(image.height) || size < 1 || size > 2 * 1024 * 1024 ||
    !['png','jpeg','jpg'].includes(String(image.type || '').toLowerCase()) ||
    image.width < 1 || image.height < 1 || image.width > 4096 || image.height > 4096 ||
    image.width * image.height > 8000000)
    throw Error('请选择不超过2 MB的PNG或JPEG图片（最大4096像素、800万像素）')
}
