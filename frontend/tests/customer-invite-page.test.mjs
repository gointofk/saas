import assert from 'node:assert/strict'
import { after, before, test } from 'node:test'
import { fileURLToPath } from 'node:url'
import { createServer } from 'vite'
import { createSSRApp } from 'vue'
import { renderToString } from '@vue/server-renderer'

let server, InvitePage, ReferralPromo, chineseCustomerText

const summary = {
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

before(async () => {
  server = await createServer({
    root: fileURLToPath(new URL('..', import.meta.url)),
    optimizeDeps: { noDiscovery: true },
    server: { middlewareMode: true, hmr: false, ws: false },
    appType: 'custom',
  })
  ;({ default: InvitePage } = await server.ssrLoadModule('/src/components/CustomerInvitePage.vue'))
  ;({ default: ReferralPromo } = await server.ssrLoadModule('/src/components/CustomerReferralPromo.vue'))
  ;({ chineseCustomerText } = await server.ssrLoadModule('/src/lib/customer-locale.ts'))
})

after(async () => { await server?.close() })

const money = value => `$${Number(value || 0).toFixed(2)}`
const translate = text => chineseCustomerText[text] || text

async function renderInvite(overrides = {}) {
  let state
  const props = {
    summary,
    rewardAmount: '10.00',
    inviteCode: 'BUY123',
    rewardEnabled: true,
    storeName: 'Test Store',
    authenticated: false,
    registrationEnabled: true,
    t: translate,
    money,
    ...overrides,
  }
  const wrapper = {
    ...InvitePage,
    setup(componentProps, context) {
      state = InvitePage.setup(componentProps, context)
      return state
    },
  }
  const html = await renderToString(createSSRApp(wrapper, props))
  return { html, state }
}

test('public invite activity page presents campaign details and explicit register/sign-in actions without personal data', async () => {
  const { html, state } = await renderInvite({ authenticated: false, registrationEnabled: true })
  assert.match(html, /class="invite-activity-page"/)
  assert.match(html, /class="invite-topbar"/)
  assert.match(html, /class="invite-brand-mark"/)
  assert.match(html, /class="invite-brand-monogram"[^>]*>TS</)
  assert.match(html, /class="invite-brand-name"[^>]*>Test Store</)
  assert.match(html, /class="invite-brand-caption"[^>]*>抵扣金</)
  assert.match(html, /邀请好友。/)
  assert.match(html, /\$10\.00/)
  assert.match(html, /每位好友成功注册即到账/)
  assert.match(html, /创建账户/)
  assert.match(html, />登录/)
  assert.match(html, /获取专属邀请链接/)
  assert.match(html, /三步领取抵扣金/)
  assert.match(html, /活动规则/)
  assert.match(html, /禁止机器人、重复注册或虚假注册/)
  assert.doesNotMatch(html, /可用抵扣金/)
  assert.doesNotMatch(html, /累计获得/)
  assert.doesNotMatch(html, /已邀请客户/)
  assert.doesNotMatch(html, /\$25\.00/)
  assert.doesNotMatch(html, /\$30\.00/)
  assert.doesNotMatch(html, /立即分享邀请/)
  assert.doesNotMatch(html, /复制链接/)
  assert.doesNotMatch(html, /复制邀请码/)
  assert.doesNotMatch(html, /复制邀请文案/)
  assert.doesNotMatch(html, /查看抵扣金记录/)
  assert.doesNotMatch(html, /进入商城/)
  assert.doesNotMatch(html, /佣金/)
  assert.doesNotMatch(html, /commission/i)
  assert.equal(state.isSignedIn.value, false)
  assert.equal(state.canShare.value, false)
  assert.equal(state.inviteLink.value, '')
})

test('public invite link surfaces the shared code and offers registration with that code', async () => {
  const previousWindow = globalThis.window
  globalThis.window = {
    location: { search: '?invite=ab12', origin: 'https://shop.example' },
    setTimeout,
    clearTimeout,
  }
  try {
    const { html, state } = await renderInvite({ authenticated: false, registrationEnabled: true })
    assert.match(html, /邀请码 <strong[^>]*>AB12<\/strong>/)
    assert.match(html, /您收到邀请码 AB12/)
    assert.match(html, /使用邀请码注册/)
    assert.doesNotMatch(html, /可用抵扣金/)
    assert.doesNotMatch(html, /复制链接/)
    assert.equal(state.sharedInviteCode.value, 'AB12')
    assert.equal(state.canShare.value, false)
  } finally {
    if (previousWindow === undefined) delete globalThis.window
    else globalThis.window = previousWindow
  }
})

test('signed-in invite activity page shows personal share tools without reward statistics', async () => {
  const { html, state } = await renderInvite({ authenticated: true, registrationEnabled: true })
  assert.match(html, /BUY123/)
  assert.match(html, /分享您的邀请/)
  assert.match(html, /复制链接/)
  assert.match(html, /复制邀请码/)
  assert.match(html, /复制邀请文案/)
  assert.match(html, /查看抵扣金记录/)
  assert.match(html, /进入商城/)
  assert.doesNotMatch(html, /创建账户/)
  assert.doesNotMatch(html, /可用抵扣金/)
  assert.doesNotMatch(html, /累计获得/)
  assert.doesNotMatch(html, /已邀请客户/)
  assert.doesNotMatch(html, /\$25\.00/)
  assert.doesNotMatch(html, /\$30\.00/)
  assert.doesNotMatch(html, /佣金/)
  assert.doesNotMatch(html, /commission/i)
  assert.equal(state.canShare.value, true)
})

test('signed-in invite activity page prepares the personal link and ready-to-send message', async () => {
  const previousWindow = globalThis.window
  globalThis.window = {
    location: { search: '', origin: 'https://shop.example' },
    setTimeout,
    clearTimeout,
  }
  try {
    const { html, state } = await renderInvite({ authenticated: true })
    assert.equal(state.inviteLink.value, 'https://shop.example/?register=1&invite=BUY123')
    assert.match(state.inviteMessage.value, /Test Store/)
    assert.match(state.inviteMessage.value, /BUY123/)
    assert.match(html, /https:\/\/shop\.example\/\?register=1&amp;invite=BUY123/)
  } finally {
    if (previousWindow === undefined) delete globalThis.window
    else globalThis.window = previousWindow
  }
})

test('closed public campaign keeps sign-in available but hides registration and personal actions', async () => {
  const { html, state } = await renderInvite({
    authenticated: false,
    registrationEnabled: true,
    rewardEnabled: false,
  })
  assert.match(html, /活动当前已关闭/)
  assert.match(html, /登录/)
  assert.doesNotMatch(html, /<button[^>]*>[^<]*创建账户/)
  assert.doesNotMatch(html, /<button[^>]*>[^<]*使用邀请码注册/)
  assert.doesNotMatch(html, /复制链接/)
  assert.doesNotMatch(html, /可用抵扣金/)
  assert.equal(state.campaignActive.value, false)
  assert.equal(state.canShare.value, false)
})

test('closed or blocked signed-in campaigns keep the page informative but disable sharing', async () => {
  const { html, state } = await renderInvite({
    authenticated: true,
    summary: {
      ...summary,
      referralRewardEnabled: false,
      blockedFromRewards: true,
      frozenBalance: '5.00',
    },
    rewardEnabled: false,
  })
  assert.match(html, /活动当前已关闭/)
  assert.match(html, /该客户已被禁止继续获得抵扣金/)
  assert.doesNotMatch(html, /冻结余额对应待审核订单/)
  assert.match(html, /进入商城/)
  assert.doesNotMatch(html, /立即分享邀请/)
  assert.match(html, /\bdisabled\b/)
  assert.match(html, /复制链接/)
  assert.doesNotMatch(html, /可用抵扣金/)
  assert.doesNotMatch(html, /\$25\.00/)
  assert.equal(state.canShare.value, false)
})

test('product catalog referral entry links to the dedicated invite activity page with one CTA', async () => {
  const html = await renderToString(createSSRApp(ReferralPromo, {
    summary,
    rewardAmount: '10.00',
    t: translate,
    money,
  }))
  assert.match(html, /href="\/invite"/)
  assert.match(html, /进入邀请活动/)
  assert.match(html, /可用抵扣金/)
  assert.match(html, /\$25\.00/)
  assert.doesNotMatch(html, /BUY123/)
  assert.doesNotMatch(html, /复制邀请码/)
  assert.doesNotMatch(html, /复制链接/)
  assert.doesNotMatch(html, /活动说明/)
  assert.equal((html.match(/href="\/invite"/g) || []).length, 1)
})
