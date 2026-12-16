import assert from 'node:assert/strict'
import { after, before, test } from 'node:test'
import { fileURLToPath } from 'node:url'
import { createServer } from 'vite'
import { createSSRApp } from 'vue'
import { renderToString } from '@vue/server-renderer'

let server, AccountPage, chineseCustomerText

const rewardSummary = {
  customerId: 7,
  name: 'Buyer',
  email: 'buyer@example.test',
  userCode: 'BUY123',
  inviteCode: 'BUY123',
  availableBalance: '25.00',
  frozenBalance: '0.00',
  blockedFromRewards: false,
  totalEarned: '25.00',
  totalUsed: '0.00',
  invitationCount: 2,
  referralRewardEnabled: true,
  referralRewardAmount: '10.00',
}

before(async () => {
  server = await createServer({
    root: fileURLToPath(new URL('..', import.meta.url)),
    optimizeDeps: { noDiscovery: true },
    server: { middlewareMode: true, hmr: false, ws: false },
    appType: 'custom',
  })
  ;({ default: AccountPage } = await server.ssrLoadModule('/src/components/CustomerAccountPage.vue'))
  ;({ chineseCustomerText } = await server.ssrLoadModule('/src/lib/customer-locale.ts'))
})

after(async () => { await server?.close() })

const money = value => `$${Number(value || 0).toFixed(2)}`
const translate = text => chineseCustomerText[text] || text

async function renderAccount(overrides = {}) {
  let state
  const props = {
    tab: 'profile',
    commissionEnabled: true,
    referralRewardEnabled: true,
    customer: { id: 7, userCode: 'BUY123', name: 'Buyer', email: 'buyer@example.test' },
    profileName: 'Buyer',
    referrals: [],
    referralSummary: {},
    referralRewardSummary: rewardSummary,
    referralRewardRecords: { items: [], total: 0, page: 1, totalPages: 1 },
    addresses: [],
    oldPassword: '',
    newPassword: '',
    passwordConfirmation: '',
    profileSaving: false,
    addressSaving: false,
    passwordChanging: false,
    t: translate,
    money,
    formatDateTime: value => String(value || ''),
    ...overrides,
  }
  const wrapper = {
    ...AccountPage,
    setup(componentProps, context) {
      state = AccountPage.setup(componentProps, context)
      return state
    },
  }
  const html = await renderToString(createSSRApp(wrapper, props))
  return { html, state }
}

test('account page splits referrals and rewards into separate tabs', async () => {
  const { html, state } = await renderAccount()
  assert.deepEqual(state.tabs.value, ['profile', 'referrals', 'rewards', 'address', 'security'])
  assert.match(html, />推荐<\/button>/)
  assert.match(html, />抵扣金<\/button>/)
  assert.doesNotMatch(html, /推荐与邀请奖励/)

  const referrals = await renderAccount({ tab: 'referrals' })
  assert.match(referrals.html, /总佣金单/)
  assert.doesNotMatch(referrals.html, /可用余额/)

  const rewards = await renderAccount({ tab: 'rewards' })
  assert.match(rewards.html, /可用余额/)
  assert.doesNotMatch(rewards.html, /总佣金单/)
  assert.doesNotMatch(rewards.html, /冻结余额/)
  assert.doesNotMatch(rewards.html, /活动说明/)
  assert.doesNotMatch(rewards.html, /奖励流水/)
  assert.doesNotMatch(rewards.html, /复制邀请码/)
  assert.doesNotMatch(rewards.html, /复制链接/)
  assert.doesNotMatch(rewards.html, /您的邀请码/)
  assert.match(rewards.html, /<button[^>]*aria-label="邀请链接"/)
  assert.match(rewards.html, /邀请链接<\/span>/)

  const frozen = await renderAccount({
    tab: 'rewards',
    referralRewardSummary: { ...rewardSummary, frozenBalance: '5.00' },
  })
  assert.equal((frozen.html.match(/冻结余额/g) || []).length, 1)
})

test('account tabs follow commission visibility and reward history', async () => {
  const commissionOnly = await renderAccount({
    commissionEnabled: true,
    referralRewardEnabled: false,
    referralRewardSummary: {
      ...rewardSummary,
      availableBalance: '0.00',
      totalEarned: '0.00',
      invitationCount: 0,
    },
  })
  assert.deepEqual(commissionOnly.state.tabs.value, ['profile', 'referrals', 'address', 'security'])

  const rewardHistory = await renderAccount({
    commissionEnabled: false,
    referralRewardEnabled: false,
  })
  assert.deepEqual(rewardHistory.state.tabs.value, ['profile', 'rewards', 'address', 'security'])
})

test('Invite link copies the registration URL instead of navigating', async () => {
  const { state } = await renderAccount({ tab: 'rewards' })
  const previousNavigator = Object.getOwnPropertyDescriptor(globalThis, 'navigator')
  let copied = ''
  Object.defineProperty(globalThis, 'navigator', {
    configurable: true,
    value: {
      clipboard: {
        writeText: async value => { copied = value },
      },
    },
  })
  try {
    await state.copyInviteLink()
    assert.equal(copied, '/?register=1&invite=BUY123')
    assert.equal(state.copyFeedback.value, '邀请链接已复制。')
  } finally {
    if (previousNavigator) Object.defineProperty(globalThis, 'navigator', previousNavigator)
    else delete globalThis.navigator
  }
})
