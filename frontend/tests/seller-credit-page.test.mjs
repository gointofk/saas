import assert from 'node:assert/strict'
import { after, before, test } from 'node:test'
import { fileURLToPath } from 'node:url'
import { createServer } from 'vite'
import { createSSRApp, h, Suspense } from 'vue'
import { renderToString } from '@vue/server-renderer'

let server, Component, adminCreditApi, ApiRequestError, translationKey, translateSeller

const recordPage = {
  items: [{
    id: 1,
    referrerId: 10,
    referrerName: 'Alice Referrer',
    referrerCode: 'ALICE01',
    referrerEmail: 'alice@example.test',
    referredCustomerId: 11,
    referredName: 'Bob Buyer',
    referredCode: 'BOB001',
    referredEmail: 'bob@example.test',
    rewardAmount: '12.50',
    status: 'issued',
    issuedAt: '2026-12-01T10:00:00Z',
    createdAt: '2026-12-01T10:00:00Z',
  }],
  page: 1,
  total: 1,
  totalPages: 1,
}

const ledgerPage = {
  items: [{
    id: 21,
    customerId: 11,
    customerName: 'Bob Buyer',
    customerCode: 'BOB001',
    customerEmail: 'bob@example.test',
    orderId: 31,
    orderNo: 'ORD-31',
    entryType: 'use',
    amount: '10.00',
    availableDelta: '0.00',
    frozenDelta: '-10.00',
    availableAfter: '2.50',
    frozenAfter: '0.00',
    note: 'Referral reward used for approved order',
    createdAt: '2026-12-02T11:30:00Z',
  }],
  page: 1,
  total: 1,
  totalPages: 1,
}

before(async () => {
  server = await createServer({
    root: fileURLToPath(new URL('..', import.meta.url)),
    optimizeDeps: { noDiscovery: true },
    server: { middlewareMode: true, hmr: false, ws: false },
    appType: 'custom',
  })
  ;({ default: Component } = await server.ssrLoadModule('/src/components/SellerCreditPage.vue'))
  ;({ adminCreditApi, ApiRequestError } = await server.ssrLoadModule('/src/lib/api.ts'))
  ;({ sellerTranslationKey: translationKey, translateSeller } = await server.ssrLoadModule('/src/lib/seller-locale.ts'))
})

after(async () => { await server?.close() })

async function renderPage(configure = () => {}) {
  const originalRecords = adminCreditApi.records
  const originalLedger = adminCreditApi.ledger
  adminCreditApi.records = async query => query?.page && query.page > 1
    ? { ...recordPage, page: query.page }
    : recordPage
  adminCreditApi.ledger = async query => query?.page && query.page > 1
    ? { ...ledgerPage, page: query.page }
    : ledgerPage
  try {
    let state
    const wrapper = {
      ...Component,
      async setup(props, context) {
        state = Component.setup(props, context)
        await Promise.all([state.loadRecords(), state.loadLedger()])
        configure(state)
        return state
      },
    }
    const app = createSSRApp({
      render: () => h(Suspense, null, {
        default: () => h(wrapper, {
          money: value => `$${Number(value || 0).toFixed(2)}`,
          formatDateTime: value => value ? String(value) : '—',
          language: 'zh-CN',
        }),
      }),
    })
    app.provide(translationKey, (text, values) => translateSeller(text, 'zh-CN', values))
    const html = await renderToString(app)
    return { html, state }
  } finally {
    adminCreditApi.records = originalRecords
    adminCreditApi.ledger = originalLedger
  }
}

test('seller credit page shows earning and usage tabs with complete filtered records', async () => {
  const { html } = await renderPage()
  assert.match(html, /获取记录/)
  assert.match(html, /使用流水/)
  assert.match(html, /Alice Referrer/)
  assert.match(html, /ALICE01 · alice@example\.test/)
  assert.match(html, /Bob Buyer/)
  assert.match(html, /BOB001 · bob@example\.test/)
  assert.match(html, /\$12\.50/)
  assert.match(html, /已发放/)
  assert.match(html, />操作<\/th>/)
  assert.match(html, />撤回奖励<\/button>/)

  const ledger = await renderPage(state => { state.activeTab.value = 'ledger' })
  assert.match(ledger.html, /ORD-31/)
  assert.match(ledger.html, /审核通过后抵扣/)
  assert.match(ledger.html, /\$10\.00/)
  assert.match(ledger.html, /冻结变动/)
  assert.match(ledger.html, /-\$10\.00/)
  assert.match(ledger.html, /可用余额 \$2\.50/)
  assert.match(ledger.html, /订单审核通过后使用抵扣金/)
})

test('seller credit filters send trimmed keywords, statuses, entry types, ranges, and page numbers', async () => {
  const originalRecords = adminCreditApi.records
  const originalLedger = adminCreditApi.ledger
  const recordQueries = []
  const ledgerQueries = []
  adminCreditApi.records = async query => {
    recordQueries.push(query)
    return { ...recordPage, page: query.page, total: 21, totalPages: 3 }
  }
  adminCreditApi.ledger = async query => {
    ledgerQueries.push(query)
    return { ...ledgerPage, page: query.page, total: 12, totalPages: 2 }
  }
  try {
    let state
    const wrapper = {
      ...Component,
      async setup(props, context) {
        state = Component.setup(props, context)
        return state
      },
    }
    const app = createSSRApp({
      render: () => h(Suspense, null, {
        default: () => h(wrapper, {
          money: value => `$${Number(value || 0).toFixed(2)}`,
          formatDateTime: value => String(value),
          language: 'zh-CN',
        }),
      }),
    })
    app.provide(translationKey, (text, values) => translateSeller(text, 'zh-CN', values))
    await renderToString(app)

    Object.assign(state.recordFilters, {
      q: '  Bob Buyer  ',
      status: 'blocked',
      dateFilter: 'custom',
      from: '2026-12-01',
      to: '2026-12-02',
    })
    await state.loadRecords(2)
    assert.equal(recordQueries.at(-1).q, 'Bob Buyer')
    assert.equal(recordQueries.at(-1).status, 'blocked')
    assert.equal(recordQueries.at(-1).page, 2)
    assert.equal(new Date(recordQueries.at(-1).to).getTime() - new Date(recordQueries.at(-1).from).getTime(), 2 * 86_400_000)
    assert.equal(state.recordResult.value.page, 2)

    Object.assign(state.ledgerFilters, {
      q: '  ORD-31  ',
      entryType: 'use',
      dateFilter: 'month',
    })
    await state.loadLedger(2)
    assert.equal(ledgerQueries.at(-1).q, 'ORD-31')
    assert.equal(ledgerQueries.at(-1).entryType, 'use')
    assert.equal(ledgerQueries.at(-1).page, 2)
    assert.match(ledgerQueries.at(-1).from, /^\d{4}-\d{2}-\d{2}T/)
    assert.match(ledgerQueries.at(-1).to, /^\d{4}-\d{2}-\d{2}T/)

    await state.resetRecordFilters()
    assert.equal(recordQueries.at(-1).q, undefined)
    assert.equal(recordQueries.at(-1).status, undefined)
    assert.equal(recordQueries.at(-1).page, 1)
    assert.equal(state.recordFilters.q, '')
    assert.equal(state.recordFilters.status, 'all')
  } finally {
    adminCreditApi.records = originalRecords
    adminCreditApi.ledger = originalLedger
  }
})

test('seller credit page validates date ranges before loading and surfaces API failures', async () => {
  const originalRecords = adminCreditApi.records
  let calls = 0
  adminCreditApi.records = async () => {
    calls++
    throw new Error('network unavailable')
  }
  try {
    let state
    const wrapper = {
      ...Component,
      setup(props, context) {
        state = Component.setup(props, context)
        return state
      },
    }
    const app = createSSRApp({
      render: () => h(Suspense, null, {
        default: () => h(wrapper, {
          money: value => `$${Number(value || 0).toFixed(2)}`,
          formatDateTime: value => String(value),
          language: 'zh-CN',
        }),
      }),
    })
    app.provide(translationKey, (text, values) => translateSeller(text, 'zh-CN', values))
    await renderToString(app)

    Object.assign(state.recordFilters, {
      dateFilter: 'custom',
      from: '2026-12-03',
      to: '2026-12-01',
    })
    await state.loadRecords()
    assert.equal(calls, 0)
    assert.match(state.recordError.value, /开始日期不能晚于结束日期/)

    state.recordFilters.dateFilter = 'all'
    await state.loadRecords()
    assert.equal(calls, 1)
    assert.equal(state.recordError.value, 'network unavailable')
    assert.equal(state.recordsLoading.value, false)
  } finally {
    adminCreditApi.records = originalRecords
  }
})

test('seller credit page withdraws an issued reward after confirmation and refreshes both lists', async () => {
  const originalRecords = adminCreditApi.records
  const originalLedger = adminCreditApi.ledger
  const originalWithdraw = adminCreditApi.withdraw
  const originalWindow = globalThis.window
  let currentRecords = recordPage
  let resolveWithdraw
  let withdrawCalls = 0
  const actions = []
  const confirmations = []
  adminCreditApi.records = async query => {
    actions.push(`records:${query?.page || 1}`)
    return currentRecords
  }
  adminCreditApi.ledger = async query => {
    actions.push(`ledger:${query?.page || 1}`)
    return ledgerPage
  }
  adminCreditApi.withdraw = async id => {
    withdrawCalls += 1
    actions.push(`withdraw:${id}`)
    return new Promise(resolve => {
      resolveWithdraw = () => {
        currentRecords = {
          ...recordPage,
          items: [{ ...recordPage.items[0], status: 'withdrawn' }],
        }
        resolve(currentRecords.items[0])
      }
    })
  }
  globalThis.window = {
    confirm: message => {
      confirmations.push(message)
      return true
    },
  }
  try {
    const { html, state } = await renderPage()
    assert.match(html, /撤回奖励/)

    const pending = state.withdrawReward(recordPage.items[0])
    assert.equal(state.withdrawingId.value, 1)
    assert.equal(confirmations.length, 1)
    assert.match(confirmations[0], /确定撤回 Alice Referrer 的奖励 \$12\.50/)
    await state.withdrawReward(recordPage.items[0])
    assert.equal(withdrawCalls, 1)

    resolveWithdraw()
    await pending
    assert.equal(state.withdrawingId.value, null)
    assert.deepEqual(actions, ['withdraw:1', 'records:1', 'ledger:1'])
    assert.equal(state.recordResult.value.items[0].status, 'withdrawn')
  } finally {
    adminCreditApi.records = originalRecords
    adminCreditApi.ledger = originalLedger
    adminCreditApi.withdraw = originalWithdraw
    if (originalWindow === undefined) delete globalThis.window
    else globalThis.window = originalWindow
  }
})

test('seller credit page maps withdraw API errors to clear messages', async () => {
  const originalWithdraw = adminCreditApi.withdraw
  const originalWindow = globalThis.window
  adminCreditApi.withdraw = async () => {
    throw new ApiRequestError('Insufficient balance', 409, 'REFERRAL_REWARD_BALANCE_INSUFFICIENT', {})
  }
  globalThis.window = { confirm: () => true }
  try {
    const { state } = await renderPage()
    await state.withdrawReward(recordPage.items[0])
    assert.equal(state.withdrawingId.value, null)
    assert.match(state.recordError.value, /客户可用抵扣金不足，无法撤回该奖励/)
  } finally {
    adminCreditApi.withdraw = originalWithdraw
    if (originalWindow === undefined) delete globalThis.window
    else globalThis.window = originalWindow
  }
})

test('seller credit page falls back to a valid page when a withdrawal empties the last page', async () => {
  const originalRecords = adminCreditApi.records
  const pages = []
  adminCreditApi.records = async query => {
    const page = query?.page || 1
    pages.push(page)
    if (page === 2) return { items: [], page: 2, total: 0, totalPages: 1 }
    return recordPage
  }
  try {
    const { state } = await renderPage()
    pages.length = 0
    await state.loadRecords(2)
    assert.deepEqual(pages, [2, 1])
    assert.equal(state.recordPage.value, 1)
    assert.equal(state.recordResult.value.page, 1)
    assert.equal(state.recordsLoading.value, false)
  } finally {
    adminCreditApi.records = originalRecords
  }
})
