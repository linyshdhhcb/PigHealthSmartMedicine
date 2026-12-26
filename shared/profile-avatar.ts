// The server returns a 192px PNG capped at 256 KiB, encoded as a data URL.
export function safeAvatarData(value: unknown): string | null {
  return typeof value === 'string' && value.length <= 349550 &&
    /^data:image\/png;base64,iVBORw0KGgo[A-Za-z0-9+/]*={0,2}$/.test(value) ? value : null
}
