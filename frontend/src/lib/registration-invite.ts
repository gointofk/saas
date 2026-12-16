export function normalizeInviteCode(value: string | null | undefined) {
  const code = (value || '').trim().toUpperCase()
  return /^[0-9A-Z]{3,8}$/.test(code) ? code : ''
}

export function parseRegistrationDeepLink(query: string, registrationEnabled: boolean, inviteEnabled: boolean) {
  const params = new URLSearchParams(query || '')
  const inviteCode = normalizeInviteCode(params.get('invite'))
  return {
    inviteCode,
    openRegistration: params.get('register') === '1' && registrationEnabled,
    prefillInviteCode: inviteEnabled ? inviteCode : '',
  }
}
