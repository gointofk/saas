import assert from 'node:assert/strict'
import { after, before, test } from 'node:test'
import { fileURLToPath } from 'node:url'
import { createServer } from 'vite'
import { createSSRApp } from 'vue'
import { renderToString } from '@vue/server-renderer'

let server, App, storefrontBrand
const storage = new Map()
const locationState = { pathname: '/invite', search: '', origin: 'https://shop.example' }

before(async () => {
  globalThis.localStorage = { getItem: key => storage.get(key) ?? null, setItem: (key, value) => storage.set(key, value), removeItem: key => storage.delete(key) }
  globalThis.sessionStorage = { getItem: () => null, setItem() {}, removeItem() {} }
  globalThis.location = locationState
  globalThis.history = {
    pushState(_state, _title, url) {
      const next = new URL(url, locationState.origin)
      locationState.pathname = next.pathname
      locationState.search = next.search
    },
  }
  globalThis.document = {
    documentElement: { lang: '' },
    addEventListener() {},
    removeEventListener() {},
    querySelector: () => null,
  }
  globalThis.window = {
    location: locationState,
    history: globalThis.history,
    setTimeout,
    clearTimeout,
    scrollTo() {},
  }
  server = await createServer({
    root: fileURLToPath(new URL('..', import.meta.url)),
    optimizeDeps: { noDiscovery: true },
    server: { middlewareMode: true, hmr: false, ws: false },
    appType: 'custom',
  })
  ;({ default: App } = await server.ssrLoadModule('/src/App.vue'))
  ;({ storefrontBrand } = await server.ssrLoadModule('/src/lib/storefront.ts'))
})

after(async () => { await server?.close() })

function resetRoute() {
  storage.clear()
  locationState.pathname = '/invite'
  locationState.search = ''
  Object.assign(storefrontBrand, {
    name: 'Test Store',
    logoUrl: '',
    theme: 'classic',
    registrationEnabled: true,
    commissionEnabled: true,
    referralRewardEnabled: true,
    referralRewardAmount: '10.00',
    whatsappNumber: null,
    telegramUrl: null,
  })
}

async function renderApp(configure = () => {}) {
  const component = {
    ...App,
    setup(props, context) {
      const state = App.setup(props, context)
      configure(state)
      return state
    },
  }
  const html = await renderToString(createSSRApp(component))
  return html
}

test('unauthenticated /invite renders a public standalone campaign page without personal or storefront content', async () => {
  resetRoute()
  const html = await renderApp()
  assert.match(html, /class="demo-customer-shell invite-standalone-shell"/)
  assert.match(html, /invite-activity-page/)
  assert.match(html, /Store credit/)
  assert.match(html, /Create account/)
  assert.match(html, /Sign In/)
  assert.doesNotMatch(html, /Available reward balance/)
  assert.doesNotMatch(html, /Total earned/)
  assert.doesNotMatch(html, /Copy link/)
  assert.doesNotMatch(html, /Share my invite/)
  assert.doesNotMatch(html, /View reward history/)
  assert.doesNotMatch(html, /customer-header/)
  assert.doesNotMatch(html, /customer-footer/)
  assert.doesNotMatch(html, /customer-auth-screen/)
})

test('authenticated /invite keeps personal share tools while omitting storefront chrome and reward statistics', async () => {
  resetRoute()
  const html = await renderApp(state => {
    state.loggedIn.value = true
    state.referralRewardSummary.value = {
      customerId: 9,
      name: 'Reward Buyer',
      email: 'buyer@example.test',
      userCode: 'BUY123',
      inviteCode: 'BUY123',
      availableBalance: '25.00',
      frozenBalance: '0.00',
      blockedFromRewards: false,
      totalEarned: '30.00',
      totalUsed: '5.00',
      invitationCount: 3,
      referralRewardEnabled: true,
      referralRewardAmount: '10.00',
    }
  })
  assert.match(html, /class="demo-customer-shell invite-standalone-shell"/)
  assert.match(html, /invite-activity-page/)
  assert.match(html, /BUY123/)
  assert.match(html, /Share your invitation/)
  assert.match(html, /Copy link/)
  assert.doesNotMatch(html, /Available reward balance/)
  assert.doesNotMatch(html, /Total earned/)
  assert.doesNotMatch(html, /Invited customers/)
  assert.doesNotMatch(html, /\$25\.00/)
  assert.doesNotMatch(html, /\$30\.00/)
  assert.doesNotMatch(html, /customer-header/)
  assert.doesNotMatch(html, /customer-footer/)
  assert.doesNotMatch(html, /customer-auth-screen/)
})

test('public invite registration CTA opens registration with the shared invite code prefilled', async () => {
  resetRoute()
  let state
  await renderApp(current => { state = current })
  assert.equal(state.standaloneInvite.value, true)
  state.handleInviteNavigate('register', 'ab12')
  assert.equal(locationState.pathname, '/')
  assert.equal(locationState.search, '?register=1&invite=AB12')
  assert.equal(state.customerPage.value, 'products')
})

test('public invite sign-in CTA opens customer login without forcing registration', async () => {
  resetRoute()
  let state
  await renderApp(current => { state = current })
  state.handleInviteNavigate('login')
  assert.equal(locationState.pathname, '/')
  assert.equal(locationState.search, '')
  assert.equal(state.customerPage.value, 'products')
})
