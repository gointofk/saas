<script setup lang="ts">
import { computed, onBeforeUnmount, onMounted, reactive, ref } from 'vue'
import {
  ApiRequestError,
  adminCreditApi,
  type AdminCreditLedgerPage,
  type AdminCreditRewardPage,
} from '../lib/api'
import { useSellerTranslation } from '../lib/seller-locale'
import CustomerDatePicker from './CustomerDatePicker.vue'
import SellerSearchField from './SellerSearchField.vue'

const props = defineProps<{
  money: (value: unknown) => string
  formatDateTime: (value: unknown) => string
  language: string
}>()

const t = useSellerTranslation()

type CreditTab = 'records' | 'ledger'
type DateFilter = 'all' | 'week' | 'lastweek' | 'month' | 'lastmonth' | 'custom'
type CreditFilters = { q: string; dateFilter: DateFilter; from: string; to: string }
type RecordFilters = CreditFilters & { status: string }
type LedgerFilters = CreditFilters & { entryType: string }
type DateRange = { from?: string; to?: string }

const DAY_MS = 86_400_000
const activeTab = ref<CreditTab>('records')
const recordFilters = reactive<RecordFilters>({ q: '', status: 'all', dateFilter: 'all', from: '', to: '' })
const ledgerFilters = reactive<LedgerFilters>({ q: '', entryType: 'all', dateFilter: 'all', from: '', to: '' })
const recordPage = ref(1)
const ledgerPage = ref(1)
const recordResult = ref<AdminCreditRewardPage>({ items: [], page: 1, total: 0, totalPages: 1 })
const ledgerResult = ref<AdminCreditLedgerPage>({ items: [], page: 1, total: 0, totalPages: 1 })
const recordsLoading = ref(true)
const ledgerLoading = ref(true)
const recordError = ref('')
const ledgerError = ref('')
const withdrawingId = ref<number | null>(null)
let recordSequence = 0
let ledgerSequence = 0
let recordSearchTimer: ReturnType<typeof setTimeout> | undefined
let ledgerSearchTimer: ReturnType<typeof setTimeout> | undefined

const dateFilterOptions: Array<{ value: Exclude<DateFilter, 'custom'>; label: string }> = [
  { value: 'all', label: '全部时间' },
  { value: 'week', label: '本周' },
  { value: 'lastweek', label: '上周' },
  { value: 'month', label: '本月' },
  { value: 'lastmonth', label: '上月' },
]

const rewardStatusOptions = [
  { value: 'all', label: '全部' },
  { value: 'issued', label: '已发放' },
  { value: 'blocked', label: '已阻止' },
  { value: 'withdrawn', label: '已撤回' },
]

const ledgerTypeOptions = [
  { value: 'all', label: '全部类型' },
  { value: 'issued', label: '抵扣金发放' },
  { value: 'freeze', label: '下单冻结' },
  { value: 'use', label: '审核通过后抵扣' },
  { value: 'release', label: '退回抵扣金' },
  { value: 'refreeze', label: '打回审核后重新冻结' },
  { value: 'clear', label: '商家清空抵扣金' },
  { value: 'withdraw', label: '撤回奖励' },
]

const hasRecordFilters = computed(() => Boolean(
  recordFilters.q.trim()
  || recordFilters.status !== 'all'
  || recordFilters.dateFilter !== 'all'
  || recordFilters.from
  || recordFilters.to
))

const hasLedgerFilters = computed(() => Boolean(
  ledgerFilters.q.trim()
  || ledgerFilters.entryType !== 'all'
  || ledgerFilters.dateFilter !== 'all'
  || ledgerFilters.from
  || ledgerFilters.to
))

function quickRange(filter: DateFilter): [Date | null, Date | null] {
  const now = new Date()
  const startOfDay = (date: Date) => new Date(date.getFullYear(), date.getMonth(), date.getDate())
  const startOfWeek = (date: Date) => {
    const start = startOfDay(date)
    start.setDate(start.getDate() - ((start.getDay() + 6) % 7))
    return start
  }
  if (filter === 'week') {
    const start = startOfWeek(now)
    return [start, new Date(start.getTime() + 7 * DAY_MS)]
  }
  if (filter === 'lastweek') {
    const end = startOfWeek(now)
    return [new Date(end.getTime() - 7 * DAY_MS), end]
  }
  if (filter === 'month') {
    return [new Date(now.getFullYear(), now.getMonth(), 1), new Date(now.getFullYear(), now.getMonth() + 1, 1)]
  }
  if (filter === 'lastmonth') {
    return [new Date(now.getFullYear(), now.getMonth() - 1, 1), new Date(now.getFullYear(), now.getMonth(), 1)]
  }
  return [null, null]
}

function validDateInput(value: string) {
  if (!value) return true
  if (!/^\d{4}-\d{2}-\d{2}$/.test(value)) return false
  const parsed = new Date(`${value}T00:00:00.000Z`)
  return Number.isFinite(parsed.getTime()) && parsed.toISOString().slice(0, 10) === value
}

function validateDateRange(filters: CreditFilters) {
  if (filters.dateFilter !== 'custom') return ''
  if (!validDateInput(filters.from) || !validDateInput(filters.to)) {
    return t('请输入 YYYY-MM-DD 格式的有效日期。')
  }
  if (filters.from && filters.to && filters.from > filters.to) {
    return t('开始日期不能晚于结束日期。')
  }
  return ''
}

function dateRange(filters: CreditFilters): DateRange {
  if (filters.dateFilter === 'custom') {
    const from = filters.from ? new Date(`${filters.from}T00:00:00`) : null
    const end = filters.to ? new Date(`${filters.to}T00:00:00`) : null
    return {
      from: from?.toISOString(),
      to: end ? new Date(end.getTime() + DAY_MS).toISOString() : undefined,
    }
  }
  const [from, to] = quickRange(filters.dateFilter)
  return { from: from?.toISOString(), to: to?.toISOString() }
}

function errorMessage(value: unknown) {
  if (value instanceof ApiRequestError) {
    if (value.code === 'INVALID_DATE_RANGE') return t('开始日期不能晚于结束日期。')
    if (value.code === 'INVALID_CREDIT_STATUS') return t('抵扣金状态筛选无效。')
    if (value.code === 'INVALID_CREDIT_ENTRY_TYPE') return t('抵扣金流水类型筛选无效。')
    if (value.code === 'REFERRAL_REWARD_NOT_WITHDRAWABLE') return t('只有已发放的奖励可以撤回。')
    if (value.code === 'REFERRAL_REWARD_BALANCE_INSUFFICIENT') return t('客户可用抵扣金不足，无法撤回该奖励。')
    if (value.code === 'REFERRAL_REWARD_CHANGED') return t('奖励记录已变化，请刷新后重试。')
  }
  return value instanceof Error ? value.message : t('请求失败，请重试。')
}

function rewardStatusLabel(status: string) {
  return t(({ issued: '已发放', blocked: '已阻止', withdrawn: '已撤回' } as Record<string, string>)[status] || status)
}

function ledgerTypeLabel(type: string) {
  return t(({
    issued: '抵扣金发放',
    freeze: '下单冻结',
    use: '审核通过后抵扣',
    release: '退回抵扣金',
    refreeze: '打回审核后重新冻结',
    clear: '商家清空抵扣金',
    withdraw: '撤回奖励',
  } as Record<string, string>)[type] || type)
}

function signedMoney(value: unknown) {
  const amount = Number(value || 0)
  if (!Number.isFinite(amount) || amount === 0) return props.money(0)
  return `${amount > 0 ? '+' : '-'}${props.money(Math.abs(amount))}`
}

function deltaClass(value: unknown) {
  const amount = Number(value || 0)
  return amount > 0 ? 'positive' : amount < 0 ? 'negative' : ''
}

async function loadRecords(page = recordPage.value) {
  const validation = validateDateRange(recordFilters)
  if (validation) {
    recordError.value = validation
    recordsLoading.value = false
    return
  }
  const sequence = ++recordSequence
  recordsLoading.value = true
  recordError.value = ''
  try {
    const result = await adminCreditApi.records({
      q: recordFilters.q.trim() || undefined,
      status: recordFilters.status === 'all' ? undefined : recordFilters.status,
      ...dateRange(recordFilters),
      page,
    })
    if (sequence !== recordSequence) return
    recordResult.value = result
    recordPage.value = result.page
    const lastPage = Math.max(1, result.totalPages)
    if (result.page > lastPage) {
      recordPage.value = lastPage
      await loadRecords(lastPage)
      return
    }
  } catch (value) {
    if (sequence === recordSequence) recordError.value = errorMessage(value)
  } finally {
    if (sequence === recordSequence) recordsLoading.value = false
  }
}

async function loadLedger(page = ledgerPage.value) {
  const validation = validateDateRange(ledgerFilters)
  if (validation) {
    ledgerError.value = validation
    ledgerLoading.value = false
    return
  }
  const sequence = ++ledgerSequence
  ledgerLoading.value = true
  ledgerError.value = ''
  try {
    const result = await adminCreditApi.ledger({
      q: ledgerFilters.q.trim() || undefined,
      entryType: ledgerFilters.entryType === 'all' ? undefined : ledgerFilters.entryType,
      ...dateRange(ledgerFilters),
      page,
    })
    if (sequence !== ledgerSequence) return
    ledgerResult.value = result
    ledgerPage.value = result.page
  } catch (value) {
    if (sequence === ledgerSequence) ledgerError.value = errorMessage(value)
  } finally {
    if (sequence === ledgerSequence) ledgerLoading.value = false
  }
}

async function withdrawReward(record: AdminCreditRewardPage['items'][number]) {
  if (withdrawingId.value !== null || record.status !== 'issued') return
  const customerName = record.referrerName || record.referrerCode || record.referrerEmail || '—'
  if (typeof window !== 'undefined' && !window.confirm(t(
    '确定撤回 {0} 的奖励 {1} 吗？撤回后将从该客户可用抵扣金中扣除，奖励状态变为已撤回。',
    [customerName, props.money(record.rewardAmount)],
  ))) return
  withdrawingId.value = record.id
  recordError.value = ''
  try {
    await adminCreditApi.withdraw(record.id)
    await Promise.all([loadRecords(recordPage.value), loadLedger(1)])
  } catch (value) {
    recordError.value = errorMessage(value)
  } finally {
    withdrawingId.value = null
  }
}

function scheduleRecordSearch() {
  if (recordSearchTimer !== undefined) clearTimeout(recordSearchTimer)
  recordSearchTimer = setTimeout(() => {
    recordPage.value = 1
    void loadRecords()
  }, 250)
}

function scheduleLedgerSearch() {
  if (ledgerSearchTimer !== undefined) clearTimeout(ledgerSearchTimer)
  ledgerSearchTimer = setTimeout(() => {
    ledgerPage.value = 1
    void loadLedger()
  }, 250)
}

function applyRecordSearch() {
  if (recordSearchTimer !== undefined) clearTimeout(recordSearchTimer)
  recordPage.value = 1
  void loadRecords()
}

function applyLedgerSearch() {
  if (ledgerSearchTimer !== undefined) clearTimeout(ledgerSearchTimer)
  ledgerPage.value = 1
  void loadLedger()
}

function setRecordStatus(status: string) {
  recordFilters.status = status
  recordPage.value = 1
  void loadRecords()
}

function setRecordDateFilter(filter: Exclude<DateFilter, 'custom'>) {
  recordFilters.dateFilter = filter
  recordFilters.from = ''
  recordFilters.to = ''
  recordPage.value = 1
  void loadRecords()
}

function setLedgerDateFilter(filter: Exclude<DateFilter, 'custom'>) {
  ledgerFilters.dateFilter = filter
  ledgerFilters.from = ''
  ledgerFilters.to = ''
  ledgerPage.value = 1
  void loadLedger()
}

function applyCustomRecordRange() {
  recordFilters.dateFilter = 'custom'
  recordPage.value = 1
  void loadRecords()
}

function applyCustomLedgerRange() {
  ledgerFilters.dateFilter = 'custom'
  ledgerPage.value = 1
  void loadLedger()
}

function resetRecordFilters() {
  if (recordSearchTimer !== undefined) clearTimeout(recordSearchTimer)
  recordFilters.q = ''
  recordFilters.status = 'all'
  recordFilters.dateFilter = 'all'
  recordFilters.from = ''
  recordFilters.to = ''
  recordPage.value = 1
  void loadRecords()
}

function resetLedgerFilters() {
  if (ledgerSearchTimer !== undefined) clearTimeout(ledgerSearchTimer)
  ledgerFilters.q = ''
  ledgerFilters.entryType = 'all'
  ledgerFilters.dateFilter = 'all'
  ledgerFilters.from = ''
  ledgerFilters.to = ''
  ledgerPage.value = 1
  void loadLedger()
}

onMounted(() => {
  void loadRecords()
  void loadLedger()
})

onBeforeUnmount(() => {
  if (recordSearchTimer !== undefined) clearTimeout(recordSearchTimer)
  if (ledgerSearchTimer !== undefined) clearTimeout(ledgerSearchTimer)
})
</script>

<template>
  <div class="credit-page">
    <div class="credit-tabs" role="tablist" :aria-label="t('抵扣金')">
      <button
        id="credit-records-tab"
        class="credit-tab"
        :class="{ active: activeTab === 'records' }"
        type="button"
        role="tab"
        :aria-selected="activeTab === 'records'"
        aria-controls="credit-records-panel"
        @click="activeTab = 'records'"
      >
        <svg class="credit-tab-icon" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.7" stroke-linecap="round" stroke-linejoin="round" aria-hidden="true">
          <path d="M12 4.5v15M4.5 12h15" />
          <circle cx="12" cy="12" r="8.5" />
        </svg>
        <span>{{ t('获取记录') }}</span>
        <span class="credit-tab-count">{{ recordResult.total }}</span>
      </button>
      <button
        id="credit-ledger-tab"
        class="credit-tab"
        :class="{ active: activeTab === 'ledger' }"
        type="button"
        role="tab"
        :aria-selected="activeTab === 'ledger'"
        aria-controls="credit-ledger-panel"
        @click="activeTab = 'ledger'"
      >
        <svg class="credit-tab-icon" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.7" stroke-linecap="round" stroke-linejoin="round" aria-hidden="true">
          <path d="M7 6.5h10M7 12h10M7 17.5h6" />
          <path d="M4.5 6.5h.01M4.5 12h.01M4.5 17.5h.01" />
        </svg>
        <span>{{ t('使用流水') }}</span>
        <span class="credit-tab-count">{{ ledgerResult.total }}</span>
      </button>
    </div>

    <div
      v-if="activeTab === 'records'"
      id="credit-records-panel"
      class="credit-tab-panel"
      role="tabpanel"
      aria-labelledby="credit-records-tab"
    >
      <div class="filter-card seller-filter-card credit-filter-card">
        <div class="filter-row credit-query-row">
          <div class="filter-group">
            <span class="fg-label">{{ t('状态') }}</span>
            <div class="seg">
              <button
                v-for="option in rewardStatusOptions"
                :key="option.value"
                type="button"
                :class="{ active: recordFilters.status === option.value }"
                @click="setRecordStatus(option.value)"
              >{{ t(option.label) }}</button>
            </div>
          </div>
          <SellerSearchField class="seller-search credit-search" :loading="recordsLoading" @refresh="applyRecordSearch">
            <input
              v-model="recordFilters.q"
              autocomplete="off"
              :placeholder="t('搜索邀请人 / 被邀请客户 / 客户码 / 邮箱…')"
              @input="scheduleRecordSearch"
              @keyup.enter="applyRecordSearch"
            >
          </SellerSearchField>
          <button class="credit-reset-button" type="button" :disabled="!hasRecordFilters" @click="resetRecordFilters">{{ t('重置筛选') }}</button>
        </div>
        <div class="filter-row credit-date-row">
          <div class="filter-group">
            <span class="fg-label">{{ t('日期') }}</span>
            <div class="seg">
              <button
                v-for="option in dateFilterOptions"
                :key="option.value"
                type="button"
                :class="{ active: recordFilters.dateFilter === option.value }"
                @click="setRecordDateFilter(option.value)"
              >{{ t(option.label) }}</button>
            </div>
          </div>
          <div class="filter-group credit-date-range">
            <span class="fg-label">{{ t('区间') }}</span>
            <CustomerDatePicker
              v-model="recordFilters.from"
              class="seller-date-control"
              :locale="language"
              :label="t('开始日期')"
              :disabled="recordsLoading"
              :t="t"
              @apply="applyCustomRecordRange"
            />
            <span>{{ t('至') }}</span>
            <CustomerDatePicker
              v-model="recordFilters.to"
              class="seller-date-control calendar-align-end"
              :locale="language"
              :label="t('结束日期')"
              :disabled="recordsLoading"
              :t="t"
              @apply="applyCustomRecordRange"
            />
          </div>
        </div>
      </div>

      <p v-if="recordError" class="credit-error" role="alert">
        {{ recordError }}
        <button class="link-button" type="button" :disabled="recordsLoading" @click="loadRecords()">{{ t('重试') }}</button>
      </p>

      <div class="card credit-card">
        <div class="card-body table-wrap">
          <table class="admin-table credit-table credit-record-table">
            <thead>
              <tr>
                <th>{{ t('发放时间') }}</th>
                <th>{{ t('邀请人') }}</th>
                <th>{{ t('被邀请客户') }}</th>
                <th>{{ t('抵扣金金额') }}</th>
                <th>{{ t('状态') }}</th>
                <th>{{ t('操作') }}</th>
              </tr>
            </thead>
            <tbody>
              <tr v-for="record in recordResult.items" :key="record.id">
                <td>{{ formatDateTime(record.issuedAt || record.createdAt) }}</td>
                <td>
                  <span class="credit-person-cell">
                    <strong>{{ record.referrerName }}</strong>
                    <small>{{ record.referrerCode }} · {{ record.referrerEmail }}</small>
                  </span>
                </td>
                <td>
                  <span class="credit-person-cell">
                    <strong>{{ record.referredName }}</strong>
                    <small>{{ record.referredCode }} · {{ record.referredEmail }}</small>
                  </span>
                </td>
                <td><strong class="credit-amount">{{ money(record.rewardAmount) }}</strong></td>
                <td>
                  <span :class="['status-badge', record.status === 'issued' ? 'status-paid' : 'status-cancelled']">
                    {{ rewardStatusLabel(record.status) }}
                  </span>
                </td>
                <td>
                  <button
                    v-if="record.status === 'issued'"
                    class="link-button danger-link"
                    type="button"
                    :disabled="withdrawingId !== null"
                    :aria-busy="withdrawingId === record.id"
                    @click="withdrawReward(record)"
                  >{{ withdrawingId === record.id ? t('撤回中…') : t('撤回奖励') }}</button>
                  <span v-else>—</span>
                </td>
              </tr>
            </tbody>
          </table>
          <div v-if="recordsLoading" class="table-empty" role="status">{{ t('正在加载获取记录…') }}</div>
          <div v-else-if="!recordError && !recordResult.items.length" class="table-empty">{{ t('暂无获取记录') }}</div>
        </div>
        <div v-if="!recordsLoading && !recordError && recordResult.total > 0" class="admin-pagination">
          <span>{{ t('共 {0} 条 · 第 {1} / {2} 页', [recordResult.total, recordResult.page, recordResult.totalPages]) }}</span>
          <div>
            <button type="button" :disabled="recordsLoading || recordResult.page <= 1" @click="loadRecords(recordResult.page - 1)">{{ t('上一页') }}</button>
            <button type="button" :disabled="recordsLoading || recordResult.page >= recordResult.totalPages" @click="loadRecords(recordResult.page + 1)">{{ t('下一页') }}</button>
          </div>
        </div>
      </div>
    </div>

    <div
      v-else
      id="credit-ledger-panel"
      class="credit-tab-panel"
      role="tabpanel"
      aria-labelledby="credit-ledger-tab"
    >
      <div class="filter-card seller-filter-card credit-filter-card">
        <div class="filter-row credit-query-row">
          <label class="credit-select-field">
            <span class="fg-label">{{ t('流水类型') }}</span>
            <select v-model="ledgerFilters.entryType" :disabled="ledgerLoading" @change="applyLedgerSearch">
              <option v-for="option in ledgerTypeOptions" :key="option.value" :value="option.value">{{ t(option.label) }}</option>
            </select>
          </label>
          <SellerSearchField class="seller-search credit-search" :loading="ledgerLoading" @refresh="applyLedgerSearch">
            <input
              v-model="ledgerFilters.q"
              autocomplete="off"
              :placeholder="t('搜索客户 / 客户码 / 订单号 / 备注…')"
              @input="scheduleLedgerSearch"
              @keyup.enter="applyLedgerSearch"
            >
          </SellerSearchField>
          <button class="credit-reset-button" type="button" :disabled="!hasLedgerFilters" @click="resetLedgerFilters">{{ t('重置筛选') }}</button>
        </div>
        <div class="filter-row credit-date-row">
          <div class="filter-group">
            <span class="fg-label">{{ t('日期') }}</span>
            <div class="seg">
              <button
                v-for="option in dateFilterOptions"
                :key="option.value"
                type="button"
                :class="{ active: ledgerFilters.dateFilter === option.value }"
                @click="setLedgerDateFilter(option.value)"
              >{{ t(option.label) }}</button>
            </div>
          </div>
          <div class="filter-group credit-date-range">
            <span class="fg-label">{{ t('区间') }}</span>
            <CustomerDatePicker
              v-model="ledgerFilters.from"
              class="seller-date-control"
              :locale="language"
              :label="t('开始日期')"
              :disabled="ledgerLoading"
              :t="t"
              @apply="applyCustomLedgerRange"
            />
            <span>{{ t('至') }}</span>
            <CustomerDatePicker
              v-model="ledgerFilters.to"
              class="seller-date-control calendar-align-end"
              :locale="language"
              :label="t('结束日期')"
              :disabled="ledgerLoading"
              :t="t"
              @apply="applyCustomLedgerRange"
            />
          </div>
        </div>
      </div>

      <p v-if="ledgerError" class="credit-error" role="alert">
        {{ ledgerError }}
        <button class="link-button" type="button" :disabled="ledgerLoading" @click="loadLedger()">{{ t('重试') }}</button>
      </p>

      <div class="card credit-card">
        <div class="card-body table-wrap">
          <table class="admin-table credit-table credit-ledger-table">
            <thead>
              <tr>
                <th>{{ t('时间') }}</th>
                <th>{{ t('客户') }}</th>
                <th>{{ t('流水类型') }}</th>
                <th>{{ t('订单号') }}</th>
                <th>{{ t('发生金额') }}</th>
                <th>{{ t('变动后余额') }}</th>
                <th>{{ t('备注') }}</th>
              </tr>
            </thead>
            <tbody>
              <tr v-for="entry in ledgerResult.items" :key="entry.id">
                <td>{{ formatDateTime(entry.createdAt) }}</td>
                <td>
                  <span class="credit-person-cell">
                    <strong>{{ entry.customerName }}</strong>
                    <small>{{ entry.customerCode }} · {{ entry.customerEmail }}</small>
                  </span>
                </td>
                <td><span class="credit-type-badge">{{ ledgerTypeLabel(entry.entryType) }}</span></td>
                <td>{{ entry.orderNo || '—' }}</td>
                <td>
                  <strong class="credit-amount">{{ money(entry.amount) }}</strong>
                  <span class="credit-delta">
                    {{ t('可用变动') }}
                    <b :class="deltaClass(entry.availableDelta)">{{ signedMoney(entry.availableDelta) }}</b>
                    · {{ t('冻结变动') }}
                    <b :class="deltaClass(entry.frozenDelta)">{{ signedMoney(entry.frozenDelta) }}</b>
                  </span>
                </td>
                <td>
                  <span class="credit-balance-cell">
                    <span>{{ t('可用余额') }} {{ money(entry.availableAfter) }}</span>
                    <small>{{ t('冻结余额') }} {{ money(entry.frozenAfter) }}</small>
                  </span>
                </td>
                <td>{{ entry.note ? t(entry.note) : '—' }}</td>
              </tr>
            </tbody>
          </table>
          <div v-if="ledgerLoading" class="table-empty" role="status">{{ t('正在加载使用流水…') }}</div>
          <div v-else-if="!ledgerError && !ledgerResult.items.length" class="table-empty">{{ t('暂无抵扣金流水') }}</div>
        </div>
        <div v-if="!ledgerLoading && !ledgerError && ledgerResult.total > 0" class="admin-pagination">
          <span>{{ t('共 {0} 条 · 第 {1} / {2} 页', [ledgerResult.total, ledgerResult.page, ledgerResult.totalPages]) }}</span>
          <div>
            <button type="button" :disabled="ledgerLoading || ledgerResult.page <= 1" @click="loadLedger(ledgerResult.page - 1)">{{ t('上一页') }}</button>
            <button type="button" :disabled="ledgerLoading || ledgerResult.page >= ledgerResult.totalPages" @click="loadLedger(ledgerResult.page + 1)">{{ t('下一页') }}</button>
          </div>
        </div>
      </div>
    </div>
  </div>
</template>

<style scoped>
.credit-page { display: grid; gap: 16px; }
.credit-tabs { display: flex; align-items: center; gap: 6px; width: fit-content; max-width: 100%; padding: 4px; border: 1px solid #e5e5ea; border-radius: 14px; background: #f5f5f7; }
.credit-tab { display: inline-flex; align-items: center; gap: 8px; min-height: 42px; padding: 0 14px; border: 1px solid transparent; border-radius: 10px; background: transparent; color: #6e6e73; font: inherit; font-size: 13px; font-weight: 550; cursor: pointer; transition: background .16s ease, color .16s ease, box-shadow .16s ease; }
.credit-tab:hover { color: #1d1d1f; background: rgba(255, 255, 255, .68); }
.credit-tab.active { border-color: #e5e5ea; background: #fff; color: #1d1d1f; box-shadow: 0 1px 3px rgba(0, 0, 0, .07); }
.credit-tab-icon { width: 17px; height: 17px; flex: 0 0 17px; }
.credit-tab-count { display: inline-flex; align-items: center; justify-content: center; min-width: 22px; height: 20px; padding: 0 6px; border-radius: 999px; background: rgba(29, 29, 31, .07); color: #424245; font-size: 10px; font-variant-numeric: tabular-nums; }
.credit-tab.active .credit-tab-count { background: #eef4ff; color: #06c; }
.credit-tab-panel { display: grid; gap: 14px; }
.credit-filter-card { display: grid; gap: 13px; margin: 0; padding: 16px 18px; }
.credit-query-row, .credit-date-row { display: flex; flex-wrap: wrap; align-items: center; gap: 14px; }
.credit-query-row .filter-group, .credit-date-row .filter-group { display: flex; flex: 0 0 auto; align-items: center; gap: 9px; }
.credit-search { flex: 1 1 280px; min-width: 220px; max-width: 440px; }
.credit-search :deep(input) { width: 100%; min-width: 0; height: 36px; padding: 0 11px; border: 1px solid #d9d9de; border-radius: 9px; background: #fff; color: #1d1d1f; font: inherit; font-size: 12px; }
.credit-search :deep(input:focus) { outline: 2px solid rgba(0, 102, 204, .18); border-color: #06c; }
.credit-select-field { display: flex; flex: 0 0 auto; align-items: center; gap: 9px; }
.credit-select-field select { min-width: 148px; height: 36px; padding: 0 28px 0 10px; border: 1px solid #d9d9de; border-radius: 9px; background: #fff; color: #1d1d1f; font: inherit; font-size: 12px; }
.credit-reset-button { margin-left: auto; padding: 6px 2px; border: 0; background: transparent; color: #06c; font: inherit; font-size: 12px; cursor: pointer; }
.credit-reset-button:hover:not(:disabled) { text-decoration: underline; }
.credit-reset-button:disabled { color: #b0b0b5; cursor: default; }
.credit-date-range { flex-wrap: wrap; }
.credit-date-range :deep(.seller-date-control) { width: 138px; }
.credit-error { display: flex; align-items: center; gap: 10px; margin: 0; padding: 10px 12px; border: 1px solid #f2c8c5; border-radius: 10px; background: #fff5f4; color: #9b2c24; font-size: 12px; }
.credit-card { overflow: hidden; }
.credit-table { min-width: 900px; }
.credit-record-table { min-width: 1040px; }
.credit-ledger-table { min-width: 1120px; }
.credit-person-cell { display: grid; gap: 3px; }
.credit-person-cell strong { color: #1d1d1f; font-weight: 550; }
.credit-person-cell small { color: #6e6e73; font-size: 11px; line-height: 1.4; }
.credit-amount { color: #174d42; font-weight: 650; font-variant-numeric: tabular-nums; }
.credit-delta { display: block; margin-top: 4px; color: #6e6e73; font-size: 10px; line-height: 1.45; white-space: nowrap; }
.credit-delta b { font-weight: 600; font-variant-numeric: tabular-nums; }
.credit-delta b.positive { color: #248a3d; }
.credit-delta b.negative { color: #b42318; }
.credit-type-badge { display: inline-flex; align-items: center; min-height: 24px; padding: 0 9px; border-radius: 999px; background: #f5f5f7; color: #424245; font-size: 11px; white-space: nowrap; }
.credit-balance-cell { display: grid; gap: 4px; color: #323236; font-size: 12px; font-variant-numeric: tabular-nums; white-space: nowrap; }
.credit-balance-cell small { color: #6e6e73; font-size: 11px; }
@media (max-width: 720px) {
  .credit-tabs { width: 100%; }
  .credit-tab { flex: 1 1 0; justify-content: center; padding: 0 10px; }
  .credit-query-row, .credit-date-row { align-items: stretch; flex-direction: column; }
  .credit-query-row .filter-group, .credit-date-row .filter-group, .credit-select-field { align-items: flex-start; flex-direction: column; }
  .credit-search { flex-basis: auto; width: 100%; max-width: none; }
  .credit-reset-button { align-self: flex-start; margin-left: 0; }
}
</style>
