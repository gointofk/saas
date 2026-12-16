import assert from 'node:assert/strict'
import { after, before, test } from 'node:test'
import { fileURLToPath } from 'node:url'
import { createServer } from 'vite'
import { createSSRApp, h } from 'vue'
import { renderToString } from '@vue/server-renderer'

let server, Component, customerRegistrationApi, parseRegistrationDeepLink

before(async () => {
  server = await createServer({ root: fileURLToPath(new URL('..', import.meta.url)), optimizeDeps: { noDiscovery: true }, server: { middlewareMode: true, hmr: false, ws: false }, appType: 'custom' })
  ;({ default: Component } = await server.ssrLoadModule('/src/components/LoginScreen.vue'))
  ;({ customerRegistrationApi } = await server.ssrLoadModule('/src/lib/api.ts'))
  ;({ parseRegistrationDeepLink } = await server.ssrLoadModule('/src/lib/registration-invite.ts'))
})

after(async () => { await server?.close() })

async function registration(commissionEnabled = true, referralRewardEnabled = false) {
  let state
  const props = {
    area: 'customer',
    account: 'buyer@example.test',
    password: '',
    error: '',
    busy: false,
    language: 'en',
    registrationEnabled: true,
    commissionEnabled,
    referralRewardEnabled,
    merchantName: 'Test merchant',
    merchantLogoUrl: '',
    t: text => text,
  }
  const wrapper = { ...Component, setup(componentProps, context) {
    state = Component.setup(componentProps, context)
    state.openRegistration()
    return state
  } }
  const html = await renderToString(createSSRApp({ render: () => h(wrapper, props) }))
  return { html, state }
}

test('invitation code is optional and omitted from the registration request when blank', async () => {
  const { html, state } = await registration()
  assert.match(html, /Invitation code \(optional\)/)
  assert.doesNotMatch(html, /Invitation code \(optional\)<input[^>]*required/)

  const originalRegister = customerRegistrationApi.register
  let calls = 0
  let body
  customerRegistrationApi.register = async value => { calls++; body = value; return { registered: true } }
  try {
    state.registrationEmail.value = 'buyer@example.test'
    state.registrationCode.value = '123456'
    state.registrationName.value = 'Buyer'
    state.registrationPassword.value = 'RegistrationPass123!'
    state.registrationConfirmation.value = 'RegistrationPass123!'
    state.registrationInviteCode.value = ''
    await state.register()
    assert.equal(calls, 1)
    assert.equal(state.registrationFieldErrors.inviteCode, '')
    assert.equal(body.inviteCode, undefined)
  } finally {
    customerRegistrationApi.register = originalRegister
  }
})

test('a provided invitation code must still contain 3 to 8 letters or digits', async () => {
  const { state } = await registration()

  const originalRegister = customerRegistrationApi.register
  let calls = 0
  customerRegistrationApi.register = async () => { calls++; return { registered: true } }
  try {
    state.registrationEmail.value = 'buyer@example.test'
    state.registrationCode.value = '123456'
    state.registrationName.value = 'Buyer'
    state.registrationPassword.value = 'RegistrationPass123!'
    state.registrationConfirmation.value = 'RegistrationPass123!'
    state.registrationInviteCode.value = 'AB'
    await state.register()
    assert.equal(calls, 0)
    assert.match(state.registrationFieldErrors.inviteCode, /3 to 8/)
  } finally {
    customerRegistrationApi.register = originalRegister
  }
})

test('invitation code field remains visible when only referral rewards are enabled', async () => {
  const { html, state } = await registration(false, true)
  assert.match(html, /Invitation code \(optional\)/)

  const originalRegister = customerRegistrationApi.register
  let body
  customerRegistrationApi.register = async value => { body = value; return { registered: true } }
  try {
    state.registrationEmail.value = 'buyer@example.test'
    state.registrationCode.value = '123456'
    state.registrationName.value = 'Buyer'
    state.registrationPassword.value = 'RegistrationPass123!'
    state.registrationConfirmation.value = 'RegistrationPass123!'
    state.registrationInviteCode.value = 'ab12'
    await state.register()
    assert.equal(body.inviteCode, 'AB12')
  } finally {
    customerRegistrationApi.register = originalRegister
  }
})

test('invitation code field remains hidden when commission and referral rewards are both disabled', async () => {
  const { html } = await registration(false, false)
  assert.doesNotMatch(html, /Invitation code/)
})

test('registration deep links prefill valid invite codes only when invitations are enabled', () => {
  assert.deepEqual(parseRegistrationDeepLink('?register=1&invite=ab12', true, true), {
    inviteCode: 'AB12',
    openRegistration: true,
    prefillInviteCode: 'AB12',
  })
  assert.deepEqual(parseRegistrationDeepLink('?register=1&invite=ab12', true, false), {
    inviteCode: 'AB12',
    openRegistration: true,
    prefillInviteCode: '',
  })
  assert.deepEqual(parseRegistrationDeepLink('?register=1&invite=bad-code', true, true), {
    inviteCode: '',
    openRegistration: true,
    prefillInviteCode: '',
  })
  assert.equal(parseRegistrationDeepLink('?register=1&invite=AB12', false, true).openRegistration, false)
})

test('customer registration enforces the 6-32 character password policy', async () => {
  const { html, state } = await registration(false)
  assert.match(html, /Password<input[^>]*minlength="6"[^>]*maxlength="32"/)
  assert.match(html, /Confirm password<input[^>]*minlength="6"[^>]*maxlength="32"/)

  const originalRegister = customerRegistrationApi.register
  let calls = 0
  customerRegistrationApi.register = async () => { calls++; return { registered: true } }
  try {
    state.registrationEmail.value = 'buyer@example.test'
    state.registrationCode.value = '123456'
    state.registrationName.value = 'Buyer'
    state.registrationPassword.value = '12345'
    state.registrationConfirmation.value = '12345'
    await state.register()
    assert.equal(calls, 0)
    assert.equal(state.registrationFieldErrors.password, 'Password must be 6–32 characters.')

    state.registrationPassword.value = '123456'
    state.registrationConfirmation.value = '123456'
    await state.register()
    assert.equal(calls, 1)
    assert.equal(state.registrationFieldErrors.password, '')

    state.registrationPassword.value = 'x'.repeat(33)
    state.registrationConfirmation.value = 'x'.repeat(33)
    await state.register()
    assert.equal(calls, 1)
    assert.equal(state.registrationFieldErrors.password, 'Password must be 6–32 characters.')
  } finally {
    customerRegistrationApi.register = originalRegister
  }
})
