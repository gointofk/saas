<script setup lang="ts">
import { computed, onBeforeUnmount, ref } from 'vue'
import type {
  CustomerAddress,
  CustomerProfile,
  CustomerReferral,
  CustomerReferralSummary,
  ReferralRewardRecord,
  ReferralRewardSummary,
} from '../types/customer'

type RewardPage = { items: ReferralRewardRecord[]; total: number; page: number; totalPages: number }

const props = defineProps<{
  tab: string
  commissionEnabled: boolean
  referralRewardEnabled: boolean
  customer: CustomerProfile
  profileName: string
  referrals: CustomerReferral[]
  referralSummary: CustomerReferralSummary
  referralRewardSummary: ReferralRewardSummary | null
  referralRewardRecords: RewardPage
  addresses: CustomerAddress[]
  oldPassword: string
  newPassword: string
  passwordConfirmation: string
  profileSaving: boolean
  addressSaving: boolean
  passwordChanging: boolean
  t: (text: string) => string
  money: (value: unknown) => string
  formatDateTime: (value: unknown) => string
}>()

const emit = defineEmits<{
  'update:tab': [tab: string]
  'update:profileName': [name: string]
  'update:oldPassword': [value: string]
  'update:newPassword': [value: string]
  'update:passwordConfirmation': [value: string]
  loadReferrals: []
  loadRewards: []
  saveProfile: []
  openAddressForm: [address?: CustomerAddress]
  makeDefaultAddress: [address: CustomerAddress]
  editAddress: [address: CustomerAddress]
  deleteAddress: [address: CustomerAddress]
  changePassword: []
  setRewardPage: [page: number]
}>()

const copyFeedback = ref('')
let copyResetTimer: number | undefined

const hasRewardHistory = computed(() => {
  const summary = props.referralRewardSummary
  return Boolean(summary && (
    Number(summary.availableBalance) > 0
    || Number(summary.frozenBalance) > 0
    || Number(summary.totalEarned) > 0
    || Number(summary.totalUsed) > 0
    || Number(summary.invitationCount) > 0
    || summary.blockedFromRewards
  ))
})
const showRewardModule = computed(() => props.referralRewardEnabled || hasRewardHistory.value)
const tabs = computed(() => {
  const result = ['profile']
  if (props.commissionEnabled) result.push('referrals')
  if (showRewardModule.value) result.push('rewards')
  result.push('address', 'security')
  return result
})
const currentTab = computed(() => tabs.value.includes(props.tab) ? props.tab : 'profile')
const inviteCode = computed(() => props.referralRewardSummary?.inviteCode || props.customer.userCode || '')
const inviteLink = computed(() => {
  if (!inviteCode.value) return ''
  const origin = typeof window !== 'undefined' && window.location?.origin ? window.location.origin : ''
  return `${origin}/?register=1&invite=${encodeURIComponent(inviteCode.value)}`
})

function tabLabel(tab: string) {
  if (tab === 'referrals') return props.t('Referrals')
  if (tab === 'rewards') return props.t('Store credit')
  return props.t(({ profile: 'Profile', address: 'Address Book', security: 'Account Security' } as Record<string, string>)[tab] || tab)
}

function selectTab(tab: string) {
  emit('update:tab', tab)
  if (tab === 'referrals') emit('loadReferrals')
  if (tab === 'rewards') emit('loadRewards')
}

function rewardStatusLabel(status: string) {
  return props.t(({ issued: 'Issued', blocked: 'Blocked', withdrawn: 'Withdrawn' } as Record<string, string>)[status] || status)
}

async function copyInviteLink() {
  if (!inviteLink.value) return
  let copied = false
  if (typeof navigator !== 'undefined' && navigator.clipboard?.writeText) {
    try {
      await navigator.clipboard.writeText(inviteLink.value)
      copied = true
    } catch {
      copied = false
    }
  }
  if (!copied && typeof document !== 'undefined') {
    const buffer = document.createElement('textarea')
    buffer.value = inviteLink.value
    buffer.setAttribute('readonly', '')
    buffer.style.position = 'fixed'
    buffer.style.opacity = '0'
    document.body.append(buffer)
    try {
      buffer.select()
      copied = document.execCommand('copy')
    } catch {
      copied = false
    } finally {
      buffer.remove()
    }
  }
  copyFeedback.value = props.t(copied ? 'Invite link copied.' : 'Copy is unavailable in this browser.')
  if (typeof window !== 'undefined') {
    window.clearTimeout(copyResetTimer)
    copyResetTimer = window.setTimeout(() => { copyFeedback.value = '' }, 3200)
  }
}

onBeforeUnmount(() => {
  if (typeof window !== 'undefined') window.clearTimeout(copyResetTimer)
})
</script>

<template>
  <main class="container account-page">
    <h1 class="page-title">{{ t('My Account') }}</h1>
    <nav class="horizontal-tab-menu" :aria-label="t('Account sections')">
      <button v-for="item in tabs" :key="item" class="tab-item" :class="{ active: currentTab === item }" :aria-current="currentTab === item ? 'page' : undefined" type="button" @click="selectTab(item)">
        {{ tabLabel(item) }}
      </button>
    </nav>

    <div class="main-content">
      <section v-if="currentTab === 'profile'" class="panel active profile-tab-panel">
        <div class="content-card">
          <h2 class="card-title">{{ t('Personal Profile') }}</h2>
          <label class="form-group">{{ t('User Code') }}<input autocomplete="off" :value="customer.userCode" disabled></label>
          <label class="form-group">{{ t('Full Name') }}<input autocomplete="off" :value="profileName" @input="emit('update:profileName', ($event.target as HTMLInputElement).value)"></label>
          <label class="form-group">{{ t('Registered Email') }}<input autocomplete="off" :value="customer.email" disabled></label>
          <button class="btn-primary" type="button" :disabled="profileSaving" :aria-busy="profileSaving" @click="emit('saveProfile')">{{ t(profileSaving ? 'Saving…' : 'Save Changes') }}</button>
        </div>
      </section>

      <section v-else-if="currentTab === 'referrals'" class="panel active">
        <div class="content-card">
          <h2 class="card-title">{{ t('My Referrals') }}</h2>
          <div class="referral-summary">
            <div class="referral-stat"><span>{{ t('Total commission orders') }}</span><strong>{{ referralSummary.orderCount ?? 0 }}</strong></div>
            <div class="referral-stat"><span>{{ t('To collect') }}</span><strong>{{ referralSummary.pendingPaymentOrderCount ?? 0 }}</strong></div>
            <div class="referral-stat"><span>{{ t('Collected') }}</span><strong>{{ referralSummary.paidOrderCount ?? 0 }}</strong></div>
            <div class="referral-stat"><span>{{ t('Total commission') }}</span><strong>{{ money(referralSummary.commissionAmount) }}</strong></div>
            <div class="referral-stat"><span>{{ t('Commission to collect') }}</span><strong>{{ money(referralSummary.payableCommissionAmount) }}</strong></div>
            <div class="referral-stat"><span>{{ t('Commission collected') }}</span><strong>{{ money(referralSummary.settledCommissionAmount) }}</strong></div>
          </div>
          <div class="referral-table-wrap">
            <table class="referral-table">
              <thead><tr><th>{{ t('User') }}</th><th>{{ t('Commission collected') }}</th><th>{{ t('Pending commission') }}</th></tr></thead>
              <tbody>
                <tr v-for="item in referrals" :key="item.id">
                  <td>{{ item.name }}</td>
                  <td>{{ money(item.settledCommissionAmount) }}</td><td>{{ money(item.pendingCommission) }}</td>
                </tr>
                <tr v-if="!referrals.length"><td class="referral-empty-row" colspan="3">{{ t('No direct referrals or commission history yet.') }}</td></tr>
              </tbody>
            </table>
          </div>
          <p class="referral-muted">{{ t('Orders approved by the merchant are eligible for commission settlement. The commission base is the product subtotal after the discount and excludes shipping and other charges.') }}</p>
        </div>
      </section>

      <section v-else-if="currentTab === 'rewards'" class="panel active">
        <div v-if="showRewardModule" class="content-card reward-account-card">
          <div class="reward-account-heading">
            <div>
              <h2 class="card-title">{{ t('Store credit') }}</h2>
              <p v-if="referralRewardSummary?.referralRewardEnabled" class="referral-muted">{{ t('Earn {0} in store credit for every friend who registers').replace('{0}', money(referralRewardSummary.referralRewardAmount)) }}</p>
            </div>
            <div class="reward-invite-action">
              <button class="reward-invite-link" type="button" :disabled="!inviteLink" :aria-label="t('Invite link')" :title="t('Invite link')" @click="copyInviteLink">
                <svg aria-hidden="true" viewBox="0 0 24 24">
                  <path d="M10.6 13.4a4 4 0 0 0 5.7 0l2.5-2.5a4 4 0 0 0-5.7-5.7l-1.4 1.4"></path>
                  <path d="M13.4 10.6a4 4 0 0 0-5.7 0l-2.5 2.5a4 4 0 0 0 5.7 5.7l1.4-1.4"></path>
                </svg>
                <span>{{ t('Invite link') }}</span>
              </button>
              <span v-if="copyFeedback" class="reward-copy-feedback" role="status">{{ copyFeedback }}</span>
            </div>
          </div>
          <p v-if="!referralRewardEnabled && hasRewardHistory" class="reward-notice" role="status">{{ t('This promotion is currently closed. Existing store credit remains available for orders.') }}</p>
          <p v-if="referralRewardSummary?.blockedFromRewards" class="reward-warning" role="status">{{ t('This customer is blocked from receiving new store credit.') }}</p>

          <div class="referral-summary reward-summary">
            <div class="referral-stat"><span>{{ t('Available balance') }}</span><strong>{{ money(referralRewardSummary?.availableBalance) }}</strong></div>
            <div v-if="Number(referralRewardSummary?.frozenBalance || 0) > 0" class="referral-stat"><span>{{ t('Frozen balance') }}</span><strong>{{ money(referralRewardSummary?.frozenBalance) }}</strong></div>
            <div class="referral-stat"><span>{{ t('Total earned') }}</span><strong>{{ money(referralRewardSummary?.totalEarned) }}</strong></div>
            <div class="referral-stat"><span>{{ t('Invited customers') }}</span><strong>{{ referralRewardSummary?.invitationCount ?? 0 }}</strong></div>
          </div>

          <h3 class="reward-subheading">{{ t('Store credit history') }}</h3>
          <div class="referral-table-wrap">
            <table class="referral-table">
              <thead><tr><th>{{ t('Invited customer') }}</th><th>{{ t('Store credit') }}</th><th>{{ t('Status') }}</th><th>{{ t('Issued at') }}</th></tr></thead>
              <tbody>
                <tr v-for="item in referralRewardRecords.items" :key="item.id">
                  <td>{{ item.referredName }}<small>{{ item.referredCode }} · {{ item.referredEmail }}</small></td>
                  <td>{{ money(item.rewardAmount) }}</td>
                  <td>{{ rewardStatusLabel(item.status) }}</td>
                  <td>{{ formatDateTime(item.issuedAt || item.createdAt) }}</td>
                </tr>
                <tr v-if="!referralRewardRecords.items.length"><td class="referral-empty-row" colspan="4">{{ t('No store credit records yet.') }}</td></tr>
              </tbody>
            </table>
          </div>
          <div v-if="referralRewardRecords.totalPages > 1" class="reward-pagination">
            <button type="button" :disabled="referralRewardRecords.page <= 1" @click="emit('setRewardPage', referralRewardRecords.page - 1)">{{ t('Previous') }}</button>
            <span>{{ t('Page') }} {{ referralRewardRecords.page }} / {{ referralRewardRecords.totalPages }}</span>
            <button type="button" :disabled="referralRewardRecords.page >= referralRewardRecords.totalPages" @click="emit('setRewardPage', referralRewardRecords.page + 1)">{{ t('Next') }}</button>
          </div>
        </div>
      </section>

      <section v-else-if="currentTab === 'address'" class="panel active">
        <div class="content-card">
          <div class="address-book-heading">
            <h2 class="card-title">{{ t('Address Book') }}</h2>
            <button class="addr-add-btn" type="button" :disabled="addressSaving" @click="emit('openAddressForm')">{{ t('+ Add New Shipping Address') }}</button>
          </div>
          <div id="addrList" class="address-list">
            <article v-for="address in addresses" :key="address.id" class="addr-card">
              <div class="addr-info">
                <div class="addr-card-heading">
                  <div class="addr-recipient">
                    <h3>{{ address.name || '—' }}</h3>
                    <span v-if="address.isDefault" class="default-tag">{{ t('Default') }}</span>
                  </div>
                  <span class="addr-phone">{{ address.phone || '—' }}</span>
                </div>
                <div class="addr-location">
                  <p class="addr-street">{{ address.street || '—' }}<template v-if="address.apt">, {{ address.apt }}</template></p>
                  <p>{{ [address.city, address.region, address.postalCode].filter(Boolean).join(', ') || '—' }}</p>
                </div>
              </div>
              <div class="addr-action">
                <button v-if="!address.isDefault" type="button" :disabled="addressSaving" @click="emit('makeDefaultAddress', address)">{{ t('Make default') }}</button>
                <button type="button" :disabled="addressSaving" @click="emit('editAddress', address)">{{ t('Edit') }}</button>
                <button class="addr-delete-action" type="button" :disabled="addressSaving" @click="emit('deleteAddress', address)">{{ t('Delete') }}</button>
              </div>
            </article>
            <p v-if="!addresses.length" class="empty-state">{{ t('No saved shipping addresses.') }}</p>
          </div>
        </div>
      </section>

      <section v-else-if="currentTab === 'security'" class="panel active">
        <div class="content-card">
          <h2 class="card-title">{{ t('Change Password') }}</h2>
          <label class="form-group">{{ t('Current Password') }}<input autocomplete="off" :value="oldPassword" type="password" @input="emit('update:oldPassword', ($event.target as HTMLInputElement).value)"></label>
          <label class="form-group">{{ t('New Password') }}<input autocomplete="off" :value="newPassword" type="password" @input="emit('update:newPassword', ($event.target as HTMLInputElement).value)"></label>
          <label class="form-group">{{ t('Confirm New Password') }}<input autocomplete="off" :value="passwordConfirmation" type="password" @input="emit('update:passwordConfirmation', ($event.target as HTMLInputElement).value)"></label>
          <button class="btn-primary" type="button" :disabled="passwordChanging" :aria-busy="passwordChanging" @click="emit('changePassword')">{{ t(passwordChanging ? 'Updating…' : 'Update Password') }}</button>
        </div>
      </section>
    </div>
  </main>
</template>

<style scoped>
.reward-account-heading { display: flex; align-items: flex-start; justify-content: space-between; gap: 16px; margin-bottom: 14px; }
.reward-account-heading > div { min-width: 0; }
.reward-account-heading .card-title { margin-bottom: 6px; }
.reward-invite-action { display: grid; flex: 0 0 auto; justify-items: end; gap: 6px; }
.reward-invite-link { display: inline-flex; flex: 0 0 auto; align-items: center; justify-content: center; gap: 6px; min-height: 36px; padding: 0 13px; border: 1px solid var(--color-primary); border-radius: 999px; background: var(--color-soft); color: var(--color-primary); font: inherit; font-size: 12px; font-weight: 700; line-height: 1; text-decoration: none; white-space: nowrap; cursor: pointer; transition: background-color .16s ease, border-color .16s ease, color .16s ease; }
.reward-account-heading .reward-invite-link:hover { border-color: var(--color-primary-strong); background: var(--color-primary); color: var(--color-surface); }
.reward-invite-link:focus-visible { outline: 3px solid var(--color-primary); outline-offset: 2px; }
.reward-invite-link:disabled { cursor: not-allowed; opacity: .5; }
.reward-invite-link svg { flex: 0 0 auto; width: 15px; height: 15px; fill: none; stroke: currentColor; stroke-width: 1.8; stroke-linecap: round; stroke-linejoin: round; }
.reward-copy-feedback { color: var(--color-muted); font-size: 11px; line-height: 1.3; text-align: right; }
.reward-pagination button { min-height: 36px; padding: 0 12px; border: 1px solid #cfdad4; border-radius: 8px; background: #fff; color: #174d42; font: inherit; font-size: 12px; font-weight: 700; cursor: pointer; }
.reward-notice,
.reward-warning { margin: 0 0 14px; padding: 10px 12px; border-radius: 9px; background: #eef8f4; color: #2c5d52; font-size: 12px; line-height: 1.55; }
.reward-warning { background: #fff5df; color: #7a4a00; }
.reward-subheading { margin: 22px 0 10px; color: #173f37; font-size: 15px; }
.reward-pagination { display: flex; align-items: center; justify-content: flex-end; gap: 10px; margin: 12px 0 18px; color: #52665c; font-size: 12px; }
.reward-pagination button:disabled { cursor: not-allowed; opacity: .45; }
.referral-table td small { display: block; margin-top: 3px; color: #788980; font-size: 11px; }
</style>
