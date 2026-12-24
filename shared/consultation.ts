type Access = { consultationId?: string; caseId?: string; remainingMs: number }

// One watcher per page. A late response cannot renew another invitation.
export function consultationGuard(read: (path: string) => Promise<Access>, expired: () => void) {
  let generation = 0
  let until = 0
  let timer: ReturnType<typeof setTimeout> | undefined
  let deadline: ReturnType<typeof setTimeout> | undefined
  function stop() {
    generation++
    until = 0
    clearTimeout(timer)
    clearTimeout(deadline)
  }
  function deny() {
    stop()
    expired()
  }
  function valid() {
    if (until && Date.now() >= until) deny()
    return until > 0
  }
  function begin(id: string, invitation?: string, owner = false) {
    stop()
    const current = generation
    async function check(): Promise<boolean> {
      const started = Date.now()
      if (!owner && !invitation) {
        deny()
        return false
      }
      try {
        const grant = await read(
          owner
            ? '/cases/' + id + '/owner-access'
            : '/cases/' + id + '/consultations/' + invitation + '/access',
        )
        if (current !== generation) return false
        // Bound the time shown even if the next request hangs. Include round-trip latency.
        if (until && Date.now() >= until) throw Error('EXPIRED')
        const remaining = grant.remainingMs
        const matches = owner ? grant.caseId === id : grant.consultationId === invitation
        if (!matches || !Number.isSafeInteger(remaining) || remaining <= 0) throw Error('INVALID_ACCESS')
        until = started + Math.min(remaining, 30000)
        const delay = until - Date.now()
        if (delay <= 0) throw Error('EXPIRED')
        clearTimeout(deadline)
        deadline = setTimeout(() => {
          if (current === generation) deny()
        }, delay)
        if (delay > 15000) timer = setTimeout(check, 15000)
        return true
      } catch {
        if (current === generation) deny()
        return false
      }
    }
    return check()
  }
  return { begin, stop, valid }
}
