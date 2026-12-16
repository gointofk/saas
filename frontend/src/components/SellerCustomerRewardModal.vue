<script setup lang="ts">
import { computed, onMounted, ref, watch } from 'vue'
import AppModal from './AppModal.vue'
import { ApiRequestError, referralRewardApi, type AdminReferralRewardPage, type CreditLedgerPage } from '../lib/api'
import { useSellerTranslation } from '../lib/seller-locale'
import type { ReferralRewardSummary } from '../types/customer'

type RewardCustomer = {
  id: number
  name?: string
  email?: string
  userCode?: string
}

const props = defineProps<{
  customer: RewardCustomer
  money: (value: unknown) => string
  formatDateTime: (value: unknown) => string
}>()

const emit = defineEmits<{
  close: []
  updated: []
}>()

const t = useSellerTranslation()
const summary = ref<ReferralRewardSummary | null>(null)
const rewardRecords = ref<AdminReferralRewardPage>({ items: [], total: 0, page: 1, totalPages: 1 })
const ledger = ref<CreditLedgerPage>({ items: [], total: 0, page: 1, totalPages: 1 })
const loading = ref(true)
const paging = ref(false)
const error = ref('')
const clearPanelOpen = ref(false)
const clearReason = ref('')
const clearError = ref('')
const clearing = ref(false)
let loadSequence = 0

const availableBalance = computed(() => Number(summary.value?.availableBalance || 0))
const frozenBalance = computed(() => Number(summary.value?.frozenBalance || 0))
const hasFrozenBalance = computed(() => frozenBalance.value > 0)
const canClear = computed(() => !loading.value && !clearing.value && !hasFrozenBalance.value
  && availableBalance.value > 0)
const clearDisabledReason = computed(() => {
  if (hasFrozenBalance.value) return t('存在待审核订单冻结的抵扣金，请先处理订单审核后再清空。')
  if (availableBalance.value <= 0) return t('该客户当前没有可清空的可用抵扣金。')
  return ''
})

function errorMessage(value: unknown) {
  if (value instanceof ApiRequestError) {
    if (value.code === 'REFERRAL_REWARD_BALANCE_FROZEN') {
      return t('存在待审核订单冻结的抵扣金，请先处理订单审核后再清空。')
    }
    if (value.code === 'INVALID_REFERRAL_REWARD_REASON') {
      return t('请填写 1～500 个字符的清空原因。')
    }
    if (value.code === 'REFERRAL_REWARD_ACCOUNT_CHANGED') {
      return t('抵扣金账户已变化，请刷新后重试。')
    }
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
    release: '退回奖励',
    refreeze: '打回审核后重新冻结',
    clear: '商家清空奖励',
    withdraw: '撤回奖励',
  } as Record<string, string>)[type] || type)
}

async function loadAll() {
  const sequence = ++loadSequence
  loading.value = true
  error.value = ''
  try {
    const [summaryResult, recordsResult, ledgerResult] = await Promise.all([
      referralRewardApi.adminSummary(props.customer.id),
      referralRewardApi.adminRecords(props.customer.id, 1),
      referralRewardApi.adminLedger(props.customer.id, 1),
    ])
    if (sequence !== loadSequence) return
    summary.value = summaryResult
    rewardRecords.value = recordsResult
    ledger.value = ledgerResult
    clearPanelOpen.value = false
    clearReason.value = ''
    clearError.value = ''
  } catch (value) {
    if (sequence === loadSequence) error.value = errorMessage(value)
  } finally {
    if (sequence === loadSequence) loading.value = false
  }
}

async function loadRewardRecords(page: number) {
  if (paging.value || page < 1 || page > rewardRecords.value.totalPages || page === rewardRecords.value.page) return
  paging.value = true
  error.value = ''
  try {
    const result = await referralRewardApi.adminRecords(props.customer.id, page)
    if (result.page === page) rewardRecords.value = result
  } catch (value) {
    error.value = errorMessage(value)
  } finally {
    paging.value = false
  }
}

async function loadLedger(page: number) {
  if (paging.value || page < 1 || page > ledger.value.totalPages || page === ledger.value.page) return
  paging.value = true
  error.value = ''
  try {
    const result = await referralRewardApi.adminLedger(props.customer.id, page)
    if (result.page === page) ledger.value = result
  } catch (value) {
    error.value = errorMessage(value)
  } finally {
    paging.value = false
  }
}

function openClearPanel() {
  if (!canClear.value) return
  clearPanelOpen.value = true
  clearReason.value = ''
  clearError.value = ''
}

function closeClearPanel() {
  if (clearing.value) return
  clearPanelOpen.value = false
  clearReason.value = ''
  clearError.value = ''
}

async function clearRewards() {
  if (!canClear.value || clearing.value) return
  const reason = clearReason.value.trim()
  if (!reason || reason.length > 500) {
    clearError.value = t('请填写 1～500 个字符的清空原因。')
    return
  }
  const customerName = summary.value?.name || props.customer.name || props.customer.userCode || '—'
  if (typeof window !== 'undefined' && !window.confirm(t('确定清空 {0} 的全部可用抵扣金，并禁止其继续获得抵扣金吗？此操作不可撤销，但不会取消已有订单。', [customerName]))) return
  clearing.value = true
  clearError.value = ''
  try {
    summary.value = await referralRewardApi.clear(props.customer.id, reason)
    clearPanelOpen.value = false
    clearReason.value = ''
    emit('updated')
    await loadAll()
  } catch (value) {
    clearError.value = errorMessage(value)
  } finally {
    clearing.value = false
  }
}

watch(() => props.customer.id, () => { void loadAll() })
onMounted(() => { void loadAll() })
</script>

<template>
  <AppModal
    :label="`${t('抵扣金')} · ${customer.name || customer.userCode || customer.email || ''}`"
    content-class="seller-modal seller-customer-reward-modal"
    @close="!clearing && emit('close')"
  >
    <div class="panel-header">
      <div>
        <p class="eyebrow">{{ t('客户抵扣金') }}</p>
        <h2 class="modal-title">{{ summary?.name || customer.name || '—' }}</h2>
        <p class="reward-customer-meta">{{ summary?.email || customer.email || '—' }} · {{ t('用户码') }} {{ summary?.userCode || customer.userCode || '—' }}</p>
      </div>
      <button class="close-button" type="button" :aria-label="t('关闭')" :disabled="clearing" @click="emit('close')">×</button>
    </div>

    <p v-if="error" class="reward-error" role="alert">{{ t(error) }}</p>
    <p v-if="loading" class="muted" role="status">{{ t('正在加载抵扣金账户…') }}</p>

    <template v-else-if="summary">
      <p v-if="summary.blockedFromRewards" class="reward-blocked-note" role="status">{{ t('该客户已禁止继续获得抵扣金，当前余额仅可使用或由商家清空。') }}</p>
      <p v-if="hasFrozenBalance" class="reward-frozen-note" role="status">{{ t('冻结余额对应待审核订单，暂不可清空。') }}</p>

      <div class="reward-summary-grid">
        <article><span>{{ t('可用余额') }}</span><strong>{{ money(summary.availableBalance) }}</strong></article>
        <article><span>{{ t('冻结余额') }}</span><strong>{{ money(summary.frozenBalance) }}</strong></article>
        <article><span>{{ t('累计获得') }}</span><strong>{{ money(summary.totalEarned) }}</strong></article>
        <article><span>{{ t('已使用') }}</span><strong>{{ money(summary.totalUsed) }}</strong></article>
        <article><span>{{ t('邀请人数') }}</span><strong>{{ summary.invitationCount || 0 }}</strong></article>
      </div>

      <section class="reward-clear-section">
        <div>
          <strong>{{ t('清空抵扣金并禁止继续获得') }}</strong>
          <p>{{ t('清空后可用余额归零，并阻止该客户通过后续邀请继续获得抵扣金；已有订单不受影响。') }}</p>
          <p v-if="clearDisabledReason" class="reward-clear-reason">{{ clearDisabledReason }}</p>
        </div>
        <button v-if="!clearPanelOpen" class="btn btn-outline danger-link" type="button" :disabled="!canClear" @click="openClearPanel">{{ t('清空抵扣金') }}</button>
        <template v-else>
          <label class="form-group reward-clear-reason-field">
            {{ t('清空原因（必填）') }}
            <textarea v-model="clearReason" maxlength="500" :disabled="clearing" :placeholder="t('例如：发现异常批量注册或刷抵扣金行为')"></textarea>
            <small>{{ clearReason.trim().length }}/500</small>
          </label>
          <p v-if="clearError" class="reward-error" role="alert">{{ clearError }}</p>
          <div class="modal-actions">
            <button class="modal-cancel" type="button" :disabled="clearing" @click="closeClearPanel">{{ t('取消') }}</button>
            <button class="modal-save danger-button" type="button" :disabled="clearing || !clearReason.trim()" :aria-busy="clearing" @click="clearRewards">{{ clearing ? t('清空中…') : t('确认清空') }}</button>
          </div>
        </template>
      </section>

      <h3 class="reward-section-title">{{ t('抵扣金记录') }}</h3>
      <div class="table-wrap">
        <table class="admin-table reward-record-table">
          <thead>
            <tr>
              <th>{{ t('被邀请客户') }}</th>
              <th>{{ t('用户最新IP') }}</th>
              <th>{{ t('用户最新访问时间') }}</th>
              <th>{{ t('邀请码') }}</th>
              <th>{{ t('抵扣金金额') }}</th>
              <th>{{ t('状态') }}</th>
              <th>{{ t('发放时间') }}</th>
            </tr>
          </thead>
          <tbody>
            <tr v-for="record in rewardRecords.items" :key="record.id">
              <td>{{ record.referredName }}<small>{{ record.referredEmail }}</small></td>
              <td>{{ record.referredLastVisitIp || '—' }}</td>
              <td>{{ formatDateTime(record.referredLastVisitAt) }}</td>
              <td>{{ record.referredCode }}</td>
              <td>{{ money(record.rewardAmount) }}</td>
              <td>{{ rewardStatusLabel(record.status) }}</td>
              <td>{{ formatDateTime(record.issuedAt || record.createdAt) }}</td>
            </tr>
          </tbody>
        </table>
        <div v-if="!rewardRecords.items.length" class="table-empty">{{ t('暂无抵扣金记录') }}</div>
      </div>
      <div v-if="rewardRecords.totalPages > 1" class="admin-pagination reward-pagination">
        <span>{{ t('共 {0} 条 · 第 {1} / {2} 页', [rewardRecords.total, rewardRecords.page, rewardRecords.totalPages]) }}</span>
        <div>
          <button type="button" :disabled="paging || rewardRecords.page <= 1" @click="loadRewardRecords(rewardRecords.page - 1)">{{ t('上一页') }}</button>
          <button type="button" :disabled="paging || rewardRecords.page >= rewardRecords.totalPages" @click="loadRewardRecords(rewardRecords.page + 1)">{{ t('下一页') }}</button>
        </div>
      </div>

      <h3 class="reward-section-title">{{ t('抵扣金流水') }}</h3>
      <div class="table-wrap">
        <table class="admin-table reward-ledger-table">
          <thead>
            <tr>
              <th>{{ t('类型') }}</th>
              <th>{{ t('订单号') }}</th>
              <th>{{ t('金额') }}</th>
              <th>{{ t('可用余额') }}</th>
              <th>{{ t('冻结余额') }}</th>
              <th>{{ t('时间') }}</th>
              <th>{{ t('备注') }}</th>
            </tr>
          </thead>
          <tbody>
            <tr v-for="entry in ledger.items" :key="entry.id">
              <td>{{ ledgerTypeLabel(entry.entryType) }}</td>
              <td>{{ entry.orderNo || '—' }}</td>
              <td>{{ money(entry.amount) }}</td>
              <td>{{ money(entry.availableAfter) }}</td>
              <td>{{ money(entry.frozenAfter) }}</td>
              <td>{{ formatDateTime(entry.createdAt) }}</td>
              <td>{{ entry.note ? t(entry.note) : '—' }}</td>
            </tr>
          </tbody>
        </table>
        <div v-if="!ledger.items.length" class="table-empty">{{ t('暂无抵扣金流水') }}</div>
      </div>
      <div v-if="ledger.totalPages > 1" class="admin-pagination reward-pagination">
        <span>{{ t('共 {0} 条 · 第 {1} / {2} 页', [ledger.total, ledger.page, ledger.totalPages]) }}</span>
        <div>
          <button type="button" :disabled="paging || ledger.page <= 1" @click="loadLedger(ledger.page - 1)">{{ t('上一页') }}</button>
          <button type="button" :disabled="paging || ledger.page >= ledger.totalPages" @click="loadLedger(ledger.page + 1)">{{ t('下一页') }}</button>
        </div>
      </div>
    </template>

    <div class="modal-actions">
      <button class="modal-cancel" type="button" :disabled="clearing" @click="emit('close')">{{ t('关闭') }}</button>
    </div>
  </AppModal>
</template>

<style scoped>
.reward-customer-meta { margin: 6px 0 0; color: #667085; font-size: 12px; }
.reward-summary-grid { display: grid; grid-template-columns: repeat(5, minmax(0, 1fr)); gap: 10px; margin: 16px 0; }
.reward-summary-grid article { display: grid; gap: 5px; padding: 12px; border: 1px solid #e4ebe7; border-radius: 10px; background: #f8fbf9; }
.reward-summary-grid span { color: #667085; font-size: 11px; }
.reward-summary-grid strong { color: #174d42; font-size: 16px; font-variant-numeric: tabular-nums; }
.reward-clear-section { display: grid; gap: 12px; margin: 16px 0; padding: 14px; border: 1px solid #f0d8b8; border-radius: 10px; background: #fffaf3; }
.reward-clear-section > div:first-child { display: grid; gap: 5px; }
.reward-clear-section p { margin: 0; color: #7a5a2b; font-size: 12px; line-height: 1.55; }
.reward-clear-reason { color: #9b4a17 !important; }
.reward-clear-section .btn { justify-self: start; }
.reward-clear-reason-field { margin: 0; }
.reward-clear-reason-field small { color: #8a7a66; }
.reward-section-title { margin: 20px 0 10px; color: #173f37; font-size: 14px; }
.reward-error { padding: 10px 12px; border-radius: 8px; background: #fff2f2; color: #a82e38; font-size: 12px; }
.reward-blocked-note,
.reward-frozen-note { margin: 0 0 12px; padding: 10px 12px; border-radius: 8px; background: #fff7e8; color: #7a4a00; font-size: 12px; line-height: 1.55; }
.reward-record-table small { display: block; margin-top: 3px; color: #718078; font-size: 11px; }
.reward-pagination { margin: 10px 0 4px; }
.danger-button { background: #b42318; border-color: #b42318; }
@media (max-width: 720px) {
  .reward-summary-grid { grid-template-columns: repeat(2, minmax(0, 1fr)); }
}
</style>
