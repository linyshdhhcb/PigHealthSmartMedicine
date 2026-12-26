import { h, render } from 'vue'
import MessageDialog from './MessageDialog.vue'
import { messageDismissal, type MessageOptions } from './message-options'

// Programmatic dialogs have their own Vue roots. They must not outlive the
// workspace that requested confirmation, even partway through an exit.
const openBoxes = new Set<() => void>()
export function dismissMessageBoxes() {
  for (const dismiss of openBoxes) dismiss()
}

function open(message: string, title: string, options: MessageOptions, prompt: boolean): Promise<string> {
  return new Promise((resolve, reject) => {
    const host = document.createElement('div')
    function dispose() {
      openBoxes.delete(dismiss)
      render(null, host)
      host.remove()
    }
    function dismiss() {
      reject(messageDismissal(false, options))
      dispose()
    }
    openBoxes.add(dismiss)
    document.body.append(host)
    render(h(MessageDialog, {
      message, title, options, prompt,
      onConfirm: (value: string) => resolve(value),
      onCancel: (reason: 'cancel' | 'close') => reject(reason),
      onClosed: dispose,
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
