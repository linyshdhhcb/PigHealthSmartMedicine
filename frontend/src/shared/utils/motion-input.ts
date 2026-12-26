// Capture input before Element Plus handles it, including in teleported overlays.
// Keyboard activation can generate a click, but never a pointerdown.
export function installMotionInput() {
  function markInput(event: Event) {
    document.documentElement.toggleAttribute('data-mz-keyboard', event.type === 'keydown')
  }
  document.addEventListener('keydown', markInput, true)
  document.addEventListener('pointerdown', markInput, true)
  return () => {
    document.removeEventListener('keydown', markInput, true)
    document.removeEventListener('pointerdown', markInput, true)
    document.documentElement.removeAttribute('data-mz-keyboard')
  }
}
