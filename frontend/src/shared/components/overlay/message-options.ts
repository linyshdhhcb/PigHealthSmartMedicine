export interface MessageOptions {
  confirmButtonText?: string
  cancelButtonText?: string
  type?: 'success' | 'warning' | 'info' | 'error'
  inputType?: 'text' | 'textarea'
  inputPlaceholder?: string
  inputPattern?: RegExp
  inputErrorMessage?: string
  distinguishCancelAndClose?: boolean
  inputValidator?: (value: string) => boolean | string
}
export function validateMessageInput(value: string, options: MessageOptions): string {
  if (options.inputPattern) {
    // Avoid mutating a caller's stateful regex or alternating results.
    const pattern = new RegExp(options.inputPattern.source, options.inputPattern.flags)
    if (!pattern.test(value)) return options.inputErrorMessage || '输入内容不符合要求'
  }
  const result = options.inputValidator?.(value)
  if (result === false || typeof result === 'string')
    return typeof result === 'string' && result ? result : options.inputErrorMessage || '输入内容不符合要求'
  return ''
}

export function messageDismissal(explicitCancel: boolean, options: MessageOptions): 'cancel' | 'close' {
  return !explicitCancel && options.distinguishCancelAndClose ? 'close' : 'cancel'
}
