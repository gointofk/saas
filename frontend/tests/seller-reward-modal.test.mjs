import assert from 'node:assert/strict'
import { after, before, test } from 'node:test'
import { fileURLToPath } from 'node:url'
import { createServer } from 'vite'
import { createSSRApp, h, Suspense } from 'vue'
import { renderToString } from '@vue/server-renderer'

let server, Component, referralRewardApi, translationKey, translateSeller, ApiRequestError

const customer = {
  id: 9,
  name: 'Reward Buyer',
  email: 'buyer@example.test',
  userCode: 'BUY123',
}

const summaryBase = {
  customerId: 9,
  name: 'Reward Buyer',
  email: 'buyer@example.test',
  userCode: 'BUY123',
  inviteCode: 'BUY123',
  availableBalance: '25.00',
  frozenBalance: '5.00',
  blockedFromRewards: false,
  totalEarned: '30.00',
  totalUsed: '10.00',
  invitationCount: 3,
  referralRewardEnabled: true,
  referralRewardAmount: '10.00',
}

const records = {
  items: [{
    id: 1,
    referrerId: 9,
    referrerName: 'Reward Buyer',
    referredCustomerId: 10,
    referredName: 'Alice Example',
    referredCode: 'ALICE01',
    referredEmail: 'alice@example.test',
    referredLastVisitIp: '198.51.100.24',
    referredLastVisitAt: '2026-11-30T08:15:00Z',
    rewardAmount: '10.00',
    status: 'issued',
    issuedAt: '2026-12-01T10:00:00Z',
    createdAt: '2026-12-01T10:00:00Z',
  }],
  page: 1,
  total: 1,
  totalPages: 1,
}

const ledger = {
  items: [{
    id: 11,
    orderId: 100,
    orderNo: 'ORD-100',
    entryType: 'freeze',
    amount: '5.00',
    availableDelta: '-5.00',
    frozenDelta: '5.00',
    availableAfter: '25.00',
    frozenAfter: '5.00',
    note: 'Referral reward frozen for order',
    createdAt: '2026-12-02T10:00:00Z',
  }],
  page: 1,
  total: 1,
  totalPages: 1,
}

before(async () => {
  server = await createServer({ root: fileURLToPath(new URL('..', import.meta.url)), optimizeDeps: { noDiscovery: true }, server: { middlewareMode: true, hmr: false, ws: false }, appType: 'custom' })
  ;({ default: Component } = await server.ssrLoadModule('/src/components/SellerCustomerRewardModal.vue'))
  ;({ referralRewardApi, ApiRequestError } = await server.ssrLoadModule('/src/lib/api.ts'))
  ;({ sellerTranslationKey: translationKey, translateSeller } = await server.ssrLoadModule('/src/lib/seller-locale.ts'))
})

after(async () => { await server?.close() })

async function modal(summary = summaryBase, rewardPage = records, ledgerPage = ledger, action) {
  const originalSummary = referralRewardApi.adminSummary
  const originalRecords = referralRewardApi.adminRecords
  const originalLedger = referralRewardApi.adminLedger
  referralRewardApi.adminSummary = async () => summary
  referralRewardApi.adminRecords = async (_id, page) => page === 1 ? rewardPage : { ...rewardPage, page }
  referralRewardApi.adminLedger = async (_id, page) => page === 1 ? ledgerPage : { ...ledgerPage, page }
  try {
    let state
    const wrapper = {
      ...Component,
      async setup(props, context) {
        state = Component.setup(props, context)
        await state.loadAll()
        return state
      },
    }
    const props = {
      customer,
      money: value => `$${Number(value || 0).toFixed(2)}`,
      formatDateTime: value => value ? String(value) : '—',
    }
    const app = createSSRApp({
      render: () => h(Suspense, null, { default: () => h(wrapper, props) }),
    })
    app.provide(translationKey, (text, values) => translateSeller(text, 'zh-CN', values))
    const html = await renderToString(app)
    await action?.(state)
    return { html, state }
  } finally {
    referralRewardApi.adminSummary = originalSummary
    referralRewardApi.adminRecords = originalRecords
    referralRewardApi.adminLedger = originalLedger
  }
}

test('customer reward modal shows balances, records, ledger, and blocks clearing while rewards are frozen', async () => {
  const { html, state } = await modal()
  assert.match(html, /Reward Buyer/)
  assert.match(html, /\$25\.00/)
  assert.match(html, /\$5\.00/)
  assert.match(html, /\$30\.00/)
  assert.match(html, /\$10\.00/)
  assert.match(html, /Alice Example/)
  assert.match(html, /用户最新IP/)
  assert.match(html, /用户最新访问时间/)
  assert.match(html, /198\.51\.100\.24/)
  assert.match(html, /2026-11-30T08:15:00Z/)
  assert.match(html, /ORD-100/)
  assert.match(html, /冻结余额对应待审核订单，暂不可清空。/)
  assert.match(html, /disabled[^>]*>清空抵扣金/)
  assert.equal(state.canClear.value, false)
})

test('customer reward modal renders withdrawn rewards and withdraw ledger entries', async () => {
  const withdrawnRecords = {
    ...records,
    items: [{ ...records.items[0], status: 'withdrawn' }],
  }
  const withdrawnLedger = {
    ...ledger,
    items: [{ ...ledger.items[0], entryType: 'withdraw', note: 'Referral registration reward withdrawn' }],
  }

  const { html } = await modal(summaryBase, withdrawnRecords, withdrawnLedger)

  assert.match(html, /已撤回/)
  assert.match(html, /撤回奖励/)
})

test('customer reward modal explains blocked accounts and clears available rewards with a validated reason', async () => {
  let currentSummary = { ...summaryBase, frozenBalance: '0.00', availableBalance: '25.00' }
  const originalSummary = referralRewardApi.adminSummary
  const originalRecords = referralRewardApi.adminRecords
  const originalLedger = referralRewardApi.adminLedger
  const originalClear = referralRewardApi.clear
  let clearedWith = ''
  referralRewardApi.adminSummary = async () => currentSummary
  referralRewardApi.adminRecords = async () => records
  referralRewardApi.adminLedger = async () => ledger
  referralRewardApi.clear = async (_id, reason) => {
    clearedWith = reason
    currentSummary = { ...currentSummary, availableBalance: '0.00', blockedFromRewards: true }
    return currentSummary
  }
  try {
    let state
    const wrapper = {
      ...Component,
      async setup(props, context) {
        state = Component.setup(props, context)
        await state.loadAll()
        return state
      },
    }
    const props = {
      customer,
      money: value => `$${Number(value || 0).toFixed(2)}`,
      formatDateTime: value => value ? String(value) : '—',
    }
    const app = createSSRApp({ render: () => h(Suspense, null, { default: () => h(wrapper, props) }) })
    app.provide(translationKey, (text, values) => translateSeller(text, 'zh-CN', values))
    await renderToString(app)

    assert.equal(state.canClear.value, true)
    state.openClearPanel()
    state.clearReason.value = '   '
    await state.clearRewards()
    assert.match(state.clearError.value, /1～500/)
    assert.equal(clearedWith, '')

    state.clearReason.value = 'x'.repeat(501)
    await state.clearRewards()
    assert.match(state.clearError.value, /1～500/)
    assert.equal(clearedWith, '')

    state.clearReason.value = 'Abuse detected'
    referralRewardApi.clear = async () => { throw new ApiRequestError('Frozen', 409, 'REFERRAL_REWARD_BALANCE_FROZEN', {}) }
    await state.clearRewards()
    assert.match(state.clearError.value, /冻结/)
    assert.equal(state.clearPanelOpen.value, true)
    assert.equal(state.clearing.value, false)

    referralRewardApi.clear = async (_id, reason) => {
      clearedWith = reason
      currentSummary = { ...currentSummary, availableBalance: '0.00', blockedFromRewards: true }
      return currentSummary
    }
    await state.clearRewards()
    assert.equal(clearedWith, 'Abuse detected')
    assert.equal(state.summary.value.availableBalance, '0.00')
    assert.equal(state.summary.value.blockedFromRewards, true)
    assert.equal(state.clearPanelOpen.value, false)
  } finally {
    referralRewardApi.adminSummary = originalSummary
    referralRewardApi.adminRecords = originalRecords
    referralRewardApi.adminLedger = originalLedger
    referralRewardApi.clear = originalClear
  }
})

test('customer reward modal pages records and ledger independently', async () => {
  await modal(
    { ...summaryBase, frozenBalance: '0.00' },
    { ...records, total: 11, totalPages: 2 },
    { ...ledger, total: 12, totalPages: 2 },
    async state => {
      await state.loadRewardRecords(2)
      assert.equal(state.rewardRecords.value.page, 2)
      await state.loadLedger(2)
      assert.equal(state.ledger.value.page, 2)
    },
  )
})
