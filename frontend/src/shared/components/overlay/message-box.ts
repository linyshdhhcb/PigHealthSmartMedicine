import { h, render } from 'vue'
import MessageDialog from './MessageDialog.vue'
import type { MessageOptions } from './message-options'

function open(message: string, title: string, options: MessageOptions, prompt: boolean): Promise<string> {
  return new Promise((resolve, reject) => {
    const host = document.createElement('div')
    document.body.append(host)
    render(h(MessageDialog, {
      message, title, options, prompt,
      onConfirm: (value: string) => resolve(value),
      onCancel: (reason: 'cancel' | 'close') => reject(reason),
      onClosed: () => { render(null, host); host.remove() },
    }), host)
  })
}
// Programmatic confirmations use the same Element Plus Dialog and header as
// business overlays, not a separate modal/focus stack.
export const MzMessageBox = {
  confirm: (message: string, title: string, options: MessageOptions = {}) =>
    open(message, title, options, false).then(() => 'confirm' as const),
  prompt: (message: string, title: string, options: MessageOptions = {}) =>
    open(message, title, options, true).then(value => ({ value, action: 'confirm' as const })),
}
