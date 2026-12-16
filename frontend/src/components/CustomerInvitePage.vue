<script setup lang="ts">
import { computed, onBeforeUnmount, ref } from 'vue'
import type { ReferralRewardSummary } from '../types/customer'
import { normalizeInviteCode } from '../lib/registration-invite'

const props = withDefaults(defineProps<{
  summary: ReferralRewardSummary | null
  rewardAmount: number | string
  inviteCode: string
  rewardEnabled: boolean
  storeName: string
  storeLogoUrl?: string
  authenticated?: boolean
  registrationEnabled?: boolean
  language?: string
  t: (text: string) => string
  money: (value: unknown) => string
}>(), {
  storeLogoUrl: '',
  authenticated: false,
  registrationEnabled: false,
  language: 'en',
})

const emit = defineEmits<{
  navigate: [page: string, inviteCode?: string]
  'update:language': [language: string]
  changeLanguage: []
}>()

const copyFeedback = ref('')
const copyFeedbackError = ref(false)
let copyResetTimer: number | undefined

const formattedReward = computed(() => props.money(props.rewardAmount ?? 0))
const storeNameDisplay = computed(() => props.storeName.trim() || props.t('Invite activity'))
const storeMonogram = computed(() => {
  const name = props.storeName.trim()
  if (!name) return '✦'
  const parts = name.split(/[\s·|/_-]+/).filter(Boolean)
  if (parts.length > 1) {
    return parts.slice(0, 2).map(part => Array.from(part)[0]).join('').toUpperCase()
  }
  return Array.from(name).slice(0, 2).join('').toUpperCase()
})
const isSignedIn = computed(() => props.authenticated)
const sharedInviteCode = computed(() => {
  if (typeof window === 'undefined') return ''
  return normalizeInviteCode(new URLSearchParams(window.location?.search || '').get('invite'))
})
const campaignActive = computed(() => props.rewardEnabled && (!isSignedIn.value || props.summary?.referralRewardEnabled !== false))
const blocked = computed(() => isSignedIn.value && Boolean(props.summary?.blockedFromRewards))
const canShare = computed(() => isSignedIn.value && campaignActive.value && !blocked.value && Boolean(props.inviteCode))
const canRegisterFromInvite = computed(() => !isSignedIn.value && campaignActive.value && props.registrationEnabled)
const primaryRegistrationLabel = computed(() => sharedInviteCode.value ? props.t('Register with this code') : props.t('Create account'))
const statusLabel = computed(() => props.t(campaignActive.value ? 'Live now' : 'Campaign closed'))
const heroDetail = computed(() => isSignedIn.value
  ? props.t('Share your invite code. When a friend registers and verifies their email in this store, the store credit lands in your account.')
  : props.t('Create your account, share your personal invite code, and earn store credit whenever a friend registers and verifies their email.'))

const inviteLink = computed(() => {
  if (!isSignedIn.value || !props.inviteCode) return ''
  const origin = typeof window !== 'undefined' && window.location?.origin ? window.location.origin : ''
  return `${origin}/?register=1&invite=${encodeURIComponent(props.inviteCode)}`
})

const inviteMessage = computed(() => {
  if (!isSignedIn.value || !props.inviteCode || !inviteLink.value) return ''
  return props.t('Come join {0} and use my invite code {1} when you register. Register here: {2}')
    .replace('{0}', props.storeName || props.t('this store'))
    .replace('{1}', props.inviteCode)
    .replace('{2}', inviteLink.value)
})

const exampleReward = computed(() => {
  const amount = Number(props.rewardAmount || 0)
  return Number.isFinite(amount) && amount > 0 ? amount : 0
})
const exampleCashDue = computed(() => Math.max(0, 50 - exampleReward.value))

async function copyText(value: string, successMessage: string) {
  if (!value || !canShare.value) return
  let copied = false
  if (typeof navigator !== 'undefined' && navigator.clipboard?.writeText) {
    try {
      await navigator.clipboard.writeText(value)
      copied = true
    } catch {
      copied = false
    }
  }
  if (!copied && typeof document !== 'undefined') {
    const buffer = document.createElement('textarea')
    buffer.value = value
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
  copyFeedbackError.value = !copied
  copyFeedback.value = props.t(copied ? successMessage : 'Copy is unavailable in this browser.')
  if (typeof window !== 'undefined') {
    window.clearTimeout(copyResetTimer)
    copyResetTimer = window.setTimeout(() => { copyFeedback.value = '' }, 3200)
  }
}

function scrollToToolkit() {
  if (typeof document === 'undefined') return
  document.getElementById('invite-toolkit')?.scrollIntoView({ behavior: 'smooth', block: 'start' })
}

onBeforeUnmount(() => {
  if (typeof window !== 'undefined') window.clearTimeout(copyResetTimer)
})
</script>

<template>
  <main class="invite-activity-page">
    <section class="invite-masthead">
      <header class="invite-topbar">
        <div class="invite-brand-lockup">
          <span :class="['invite-brand-mark', { 'has-logo': Boolean(storeLogoUrl) }]" aria-hidden="true">
            <img v-if="storeLogoUrl" class="invite-brand-logo" :src="storeLogoUrl" alt="">
            <span v-else class="invite-brand-monogram">{{ storeMonogram }}</span>
          </span>
          <span class="invite-brand-copy">
            <span class="invite-brand-name">{{ storeNameDisplay }}</span>
            <span class="invite-brand-caption">{{ t('Store credit') }}</span>
          </span>
        </div>

        <div class="invite-topbar-actions">
          <label class="invite-language-picker">
            <svg viewBox="0 0 24 24" aria-hidden="true">
              <circle cx="12" cy="12" r="9"></circle>
              <path d="M3.5 12h17M12 3c2.6 2.5 4 5.5 4 9s-1.4 6.5-4 9c-2.6-2.5-4-5.5-4-9s1.4-6.5 4-9Z"></path>
            </svg>
            <span class="sr-only">{{ t('Language') }}</span>
            <select :value="language" @change="emit('update:language', ($event.target as HTMLSelectElement).value); emit('changeLanguage')">
              <option value="en">EN</option>
              <option value="zh-CN">中文</option>
            </select>
          </label>
          <button v-if="!isSignedIn" type="button" class="invite-store-link" @click="emit('navigate', 'login')">
            {{ t('Sign In') }}
            <span aria-hidden="true">→</span>
          </button>
          <button v-else type="button" class="invite-store-link" @click="emit('navigate', 'products')">
            {{ t('Visit store') }}
            <span aria-hidden="true">→</span>
          </button>
        </div>
      </header>

      <div class="invite-hero">
        <div class="invite-hero-copy">
          <div class="invite-hero-status">
            <span :class="['invite-status-pill', { closed: !campaignActive }]">
              <span class="invite-status-dot" aria-hidden="true"></span>
              {{ statusLabel }}
            </span>
            <span class="invite-hero-kicker">{{ t('Invite & Earn') }}</span>
            <span v-if="!isSignedIn && sharedInviteCode && campaignActive" class="invite-shared-code">
              {{ t('Invite code') }} <strong>{{ sharedInviteCode }}</strong>
            </span>
          </div>

          <h1 class="invite-hero-title">
            <span>{{ t('Invite friends.') }}</span>
            <span class="invite-hero-reward-line">
              {{ t('Earn') }} <strong>{{ formattedReward }}</strong>
            </span>
          </h1>
          <p class="invite-hero-lede">{{ t('in store credit for every successful registration.') }}</p>
          <p class="invite-hero-detail">{{ heroDetail }}</p>

          <div class="invite-hero-actions">
            <template v-if="isSignedIn">
              <button
                v-if="campaignActive && !blocked"
                type="button"
                class="invite-button invite-button-gold"
                :disabled="!canShare"
                @click="scrollToToolkit"
              >
                {{ t('Share my invite') }}
              </button>
              <button v-else type="button" class="invite-button invite-button-gold" @click="emit('navigate', 'products')">
                {{ t('Visit store') }}
              </button>
              <button type="button" class="invite-button invite-button-glass" @click="emit('navigate', 'rewards')">
                {{ t('View store credit history') }}
              </button>
            </template>
            <template v-else>
              <button
                v-if="canRegisterFromInvite"
                type="button"
                class="invite-button invite-button-gold"
                @click="emit('navigate', 'register', sharedInviteCode)"
              >
                {{ primaryRegistrationLabel }}
              </button>
              <button
                type="button"
                :class="['invite-button', canRegisterFromInvite ? 'invite-button-glass' : 'invite-button-gold']"
                @click="emit('navigate', 'login')"
              >
                {{ t('Sign In') }}
              </button>
            </template>
          </div>

          <ul class="invite-hero-points">
            <li>{{ t('Store credit credited after registration') }}</li>
            <li>{{ t('Use on future orders') }}</li>
            <li>{{ t('Same store only') }}</li>
          </ul>
        </div>

        <div class="invite-hero-visual" aria-hidden="true">
          <div class="invite-pass-halo"></div>
          <div class="invite-pass-back"></div>
          <span class="invite-pass-coin invite-pass-coin-one"></span>
          <span class="invite-pass-coin invite-pass-coin-two"></span>
          <div class="invite-pass">
            <div class="invite-pass-head">
              <span>{{ t('Your store credit pass') }}</span>
              <span class="invite-pass-spark">✦</span>
            </div>
            <strong>{{ formattedReward }}</strong>
            <p>{{ t('Store credit') }}</p>
            <div class="invite-pass-rule"></div>
            <div class="invite-pass-code">
              <span>{{ isSignedIn ? t('Your invite code') : t('Invite & Earn') }}</span>
              <strong :class="{ 'is-public': !isSignedIn }">{{ isSignedIn ? (inviteCode || '—') : t('Share. Register. Earn.') }}</strong>
            </div>
            <div class="invite-pass-foot">
              <span class="invite-pass-store">{{ storeNameDisplay }}</span>
              <span>{{ t('One friend = {0}').replace('{0}', formattedReward) }}</span>
            </div>
          </div>
        </div>
      </div>
    </section>

    <div class="invite-body">
      <div v-if="!campaignActive || blocked" class="invite-alert-stack">
        <p v-if="!campaignActive" class="invite-alert" role="status">{{ t('This promotion is currently closed. Existing store credit remains available for orders.') }}</p>
        <p v-if="blocked" class="invite-alert invite-alert-warning" role="alert">{{ t('Store credit is blocked for this customer.') }}</p>
      </div>

      <section v-if="isSignedIn" id="invite-toolkit" class="invite-share-section">
        <div class="invite-section-heading">
          <p class="invite-eyebrow">{{ t('Your referral link') }}</p>
          <h2>{{ t('Share your invitation') }}</h2>
          <p class="invite-section-lede">{{ t('Copy your personal link or code and send it to a friend.') }}</p>
        </div>

        <div class="invite-share-grid">
          <article class="invite-share-card invite-share-card-primary">
            <span class="invite-card-label">{{ t('Invite link') }}</span>
            <p class="invite-link-preview">{{ inviteLink || '—' }}</p>
            <div class="invite-share-actions">
              <button
                type="button"
                class="invite-button invite-button-gold"
                :disabled="!canShare"
                @click="copyText(inviteLink, 'Invite link copied.')"
              >
                <svg viewBox="0 0 24 24" aria-hidden="true">
                  <path d="M10 13.8a4 4 0 0 0 5.7 0l3-3a4 4 0 0 0-5.7-5.7l-1.3 1.3"></path>
                  <path d="M14 10.2a4 4 0 0 0-5.7 0l-3 3a4 4 0 0 0 5.7 5.7l1.3-1.3"></path>
                </svg>
                {{ t('Copy link') }}
              </button>
              <button
                type="button"
                class="invite-button invite-button-glass"
                :disabled="!canShare"
                @click="copyText(inviteCode, 'Invite code copied.')"
              >
                <svg viewBox="0 0 24 24" aria-hidden="true">
                  <rect x="8" y="8" width="11" height="11" rx="2"></rect>
                  <path d="M16 8V6a2 2 0 0 0-2-2H6a2 2 0 0 0-2 2v8a2 2 0 0 0 2 2h2"></path>
                </svg>
                {{ t('Copy code') }}
              </button>
            </div>
            <div class="invite-code-chip">
              <span>{{ t('Your invite code') }}</span>
              <strong>{{ inviteCode || '—' }}</strong>
            </div>
          </article>

          <article class="invite-share-card invite-share-card-message">
            <span class="invite-card-label">{{ t('Ready-to-send message') }}</span>
            <p class="invite-message-preview">{{ inviteMessage || '—' }}</p>
            <div class="invite-message-footer">
              <button
                type="button"
                class="invite-button invite-button-primary"
                :disabled="!canShare"
                @click="copyText(inviteMessage, 'Invite message copied.')"
              >
                <svg viewBox="0 0 24 24" aria-hidden="true">
                  <path d="M4 6.5h16v10H9l-5 3.5z"></path>
                </svg>
                {{ t('Copy invite message') }}
              </button>
              <button type="button" class="invite-text-action" @click="emit('navigate', 'rewards')">
                {{ t('View store credit history') }}
                <span aria-hidden="true">→</span>
              </button>
            </div>
          </article>
        </div>

        <p v-if="copyFeedback" :class="['invite-copy-feedback', { 'is-error': copyFeedbackError }]" role="status">{{ copyFeedback }}</p>
      </section>

      <section v-else class="invite-public-section">
        <div class="invite-public-panel">
          <div class="invite-public-copy">
            <p class="invite-eyebrow">
              {{ sharedInviteCode && campaignActive
                ? t('You were invited with code {0}').replace('{0}', sharedInviteCode)
                : t('Your referral link') }}
            </p>
            <h2>{{ t('Get your personal invite link') }}</h2>
            <p>
              {{ sharedInviteCode && campaignActive
                ? t('Create an account with this invite code, then share your own link to start earning.')
                : t('Create an account, share your personal invite link, and earn store credit whenever a friend registers.') }}
            </p>
            <div class="invite-public-actions">
              <button
                v-if="canRegisterFromInvite"
                type="button"
                class="invite-button invite-button-gold"
                @click="emit('navigate', 'register', sharedInviteCode)"
              >
                {{ primaryRegistrationLabel }}
              </button>
              <button
                type="button"
                :class="['invite-button', canRegisterFromInvite ? 'invite-button-glass' : 'invite-button-gold']"
                @click="emit('navigate', 'login')"
              >
                {{ t('Sign In') }}
              </button>
            </div>
            <p v-if="!registrationEnabled" class="invite-public-hint">{{ t('Registration is currently closed. Sign in if you already have an account.') }}</p>
          </div>

          <ul class="invite-public-benefits">
            <li>
              <span aria-hidden="true">01</span>
              <div>
                <strong>{{ t('Personal invite link') }}</strong>
                <p>{{ t('Share in one tap') }}</p>
              </div>
            </li>
            <li>
              <span aria-hidden="true">02</span>
              <div>
                <strong>{{ t('Automatic store credit') }}</strong>
                <p>{{ t('Store credit credited after registration') }}</p>
              </div>
            </li>
            <li>
              <span aria-hidden="true">03</span>
              <div>
                <strong>{{ t('Store credit history') }}</strong>
                <p>{{ t('Available after sign in') }}</p>
              </div>
            </li>
          </ul>
        </div>
      </section>

      <section class="invite-process-section">
        <span class="invite-process-orbit invite-process-orbit-one" aria-hidden="true"></span>
        <span class="invite-process-orbit invite-process-orbit-two" aria-hidden="true"></span>

        <div class="invite-process-head">
          <div class="invite-section-heading">
            <p class="invite-eyebrow">{{ t('How it works') }}</p>
            <h2>{{ t('Three steps to your store credit') }}</h2>
          </div>
          <div class="invite-process-reward">
            <span class="invite-process-reward-coin" aria-hidden="true">
              <svg viewBox="0 0 32 32" focusable="false">
                <circle cx="16" cy="16" r="12" />
                <path d="M16 9v14M20 12.2c-1-.8-2.2-1.2-3.6-1.2-2.2 0-3.9 1.2-3.9 3.2 0 1.9 1.4 2.8 3.9 3.2 2.4.4 4 1.2 4 3.2 0 1.9-1.7 3.2-4 3.2-1.5 0-2.9-.5-3.8-1.4" />
              </svg>
            </span>
            <div>
              <span>{{ t('Store credit credited after registration') }}</span>
              <strong>{{ formattedReward }}</strong>
            </div>
          </div>
        </div>

        <ol class="invite-step-grid">
          <li class="invite-step-card">
            <div class="invite-step-card-head">
              <span class="invite-step-index">01</span>
              <span class="invite-step-pulse" aria-hidden="true"></span>
            </div>
            <div class="invite-step-visual invite-step-visual-share" aria-hidden="true">
              <svg viewBox="0 0 180 120" focusable="false">
                <rect class="invite-art-panel" x="8" y="8" width="164" height="104" rx="26" />
                <circle class="invite-art-avatar-bg" cx="50" cy="54" r="20" />
                <circle class="invite-art-avatar-head" cx="50" cy="47" r="6.5" />
                <path class="invite-art-avatar-body" d="M37.5 69c2.3-7.2 6.8-10.8 12.5-10.8S60.2 61.8 62.5 69Z" />
                <path class="invite-art-flow" d="M76 58h24" />
                <path class="invite-art-arrow" d="m95 51 7 7-7 7" />
                <rect class="invite-art-card" x="112" y="35" width="48" height="46" rx="13" />
                <path class="invite-art-link" d="M127 60a6 6 0 0 0 8.5 0l3.2-3.2a6 6 0 0 0-8.5-8.5l-1.2 1.2" />
                <path class="invite-art-link" d="M134.5 56a6 6 0 0 0-8.5 0l-3.2 3.2a6 6 0 0 0 8.5 8.5l1.2-1.2" />
                <circle class="invite-art-spark" cx="27" cy="29" r="3" />
                <circle class="invite-art-spark invite-art-spark-delay" cx="157" cy="24" r="2.5" />
              </svg>
            </div>
            <div class="invite-step-copy">
              <h3>{{ isSignedIn ? t('Share your invite code or link with a friend.') : t('Create an account and get a personal invite link.') }}</h3>
              <p>{{ isSignedIn ? t('Send it by chat, email, or social media.') : t('Sign in or register, then share your link with a friend.') }}</p>
            </div>
          </li>
          <li class="invite-step-card">
            <div class="invite-step-card-head">
              <span class="invite-step-index">02</span>
              <span class="invite-step-pulse invite-step-pulse-delay" aria-hidden="true"></span>
            </div>
            <div class="invite-step-visual invite-step-visual-register" aria-hidden="true">
              <svg viewBox="0 0 180 120" focusable="false">
                <rect class="invite-art-panel" x="8" y="8" width="164" height="104" rx="26" />
                <rect class="invite-art-card" x="34" y="20" width="96" height="80" rx="15" />
                <circle class="invite-art-avatar-bg" cx="57" cy="49" r="13" />
                <circle class="invite-art-avatar-head" cx="57" cy="45" r="4.5" />
                <path class="invite-art-avatar-body" d="M48.5 59c1.6-4.7 4.5-7 8.5-7s6.9 2.3 8.5 7Z" />
                <path class="invite-art-field" d="M80 43h32" />
                <path class="invite-art-field invite-art-field-short" d="M80 55h23" />
                <path class="invite-art-field invite-art-field-short" d="M80 67h28" />
                <path class="invite-art-field" d="M51 81h32" />
                <circle class="invite-art-check-bg" cx="128" cy="79" r="19" />
                <path class="invite-art-check" d="m118.5 79 6.2 6.2 12-14" />
                <circle class="invite-art-spark" cx="151" cy="32" r="3" />
              </svg>
            </div>
            <div class="invite-step-copy">
              <h3>{{ t('Your friend registers with your code.') }}</h3>
              <p>{{ t('The link fills it in automatically, or they can paste it manually.') }}</p>
            </div>
          </li>
          <li class="invite-step-card">
            <div class="invite-step-card-head">
              <span class="invite-step-index">03</span>
              <span class="invite-step-pulse invite-step-pulse-delay-two" aria-hidden="true"></span>
            </div>
            <div class="invite-step-visual invite-step-visual-reward" aria-hidden="true">
              <svg viewBox="0 0 180 120" focusable="false">
                <rect class="invite-art-panel" x="8" y="8" width="164" height="104" rx="26" />
                <rect class="invite-art-wallet" x="30" y="37" width="108" height="66" rx="17" />
                <path class="invite-art-wallet-flap" d="M34 49c0-7 5.3-12 12-12h76c6.7 0 12 5 12 12v8H34Z" />
                <rect class="invite-art-wallet-pocket" x="96" y="60" width="38" height="22" rx="9" />
                <circle class="invite-art-coin-bg" cx="128" cy="35" r="22" />
                <path class="invite-art-coin-mark" d="M128 24v22M134 28c-1.8-1.6-4-2.4-6.4-2.4-3.8 0-6.6 2-6.6 5.2 0 3.2 2.4 4.5 6.6 5.2 4 .8 6.7 2 6.7 5.2 0 3.2-2.9 5.2-6.7 5.2-2.6 0-4.9-.8-6.3-2.3" />
                <circle class="invite-art-spark" cx="24" cy="28" r="3" />
                <circle class="invite-art-spark invite-art-spark-delay" cx="157" cy="64" r="2.5" />
              </svg>
              <span class="invite-step-amount">{{ formattedReward }}</span>
            </div>
            <div class="invite-step-copy">
              <h3>{{ t('You receive {0} in store credit.').replace('{0}', formattedReward) }}</h3>
              <p>{{ t('Use it on a future order in this store.') }}</p>
            </div>
          </li>
        </ol>

        <p class="invite-process-note">
          <span class="invite-process-note-icon" aria-hidden="true">✦</span>
          {{ t('Friends can open your link and the code fills in automatically. Or they can register manually and paste the code here.') }}
        </p>
      </section>

      <section class="invite-details-grid">
        <article class="invite-detail-card invite-redeem-card">
          <p class="invite-eyebrow">{{ t('Example order') }}</p>
          <h2>{{ t('Store credit is ready for your next order') }}</h2>
          <p>{{ t('Your store credit can cover part or all of an order in this store.') }}</p>

          <div class="invite-checkout-demo" aria-hidden="true">
            <div class="invite-checkout-row">
              <span>{{ t('Order total') }}</span>
              <strong>{{ money(50) }}</strong>
            </div>
            <div class="invite-checkout-row reward">
              <span>{{ t('Store credit applied') }}</span>
              <strong>-{{ money(exampleReward) }}</strong>
            </div>
            <div class="invite-checkout-total">
              <span>{{ t('You pay') }}</span>
              <strong>{{ money(exampleCashDue) }}</strong>
            </div>
          </div>

          <p class="invite-example-note">{{ t('At checkout, tick Use store credit to reduce the amount due.') }}</p>
        </article>

        <article class="invite-detail-card invite-rules-card">
          <p class="invite-eyebrow">{{ t('Program rules') }}</p>
          <h2>{{ t('Clear rules, fair store credit.') }}</h2>
          <p>{{ t('Store credit is for genuine referrals in this store.') }}</p>

          <ul class="invite-rule-list">
            <li>
              <span class="invite-rule-icon" aria-hidden="true">◎</span>
              <div>
                <strong>{{ t('Same store only') }}</strong>
                <p>{{ t('Store credit can be used for eligible orders in this store and cannot be withdrawn or transferred.') }}</p>
              </div>
            </li>
            <li>
              <span class="invite-rule-icon" aria-hidden="true">✓</span>
              <div>
                <strong>{{ t('Manual review still applies') }}</strong>
                <p>{{ t('Orders using store credit still go through standard store review.') }}</p>
              </div>
            </li>
            <li class="warning">
              <span class="invite-rule-icon" aria-hidden="true">!</span>
              <div>
                <strong>{{ t('Anti-abuse notice') }}</strong>
                <p>{{ t('No bots or fake registrations. Detected abuse will clear store credit and block new earnings.') }}</p>
              </div>
            </li>
          </ul>
        </article>
      </section>
    </div>
  </main>
</template>

<style scoped>
.invite-activity-page {
  --invite-forest: #0d3f36;
  --invite-forest-deep: #072923;
  --invite-gold: #e0ae4e;
  --invite-gold-soft: #ffdf98;
  --invite-ivory: #f5f1e8;
  --invite-surface: #fffdf8;
  --invite-ink: #17332d;
  --invite-muted: #68756f;
  --invite-line: rgba(23, 51, 45, .14);
  display: block;
  width: 100%;
  min-height: 100vh;
  margin: 0;
  padding: 0;
  background:
    radial-gradient(circle at 96% 28%, rgba(255, 213, 118, .18), transparent 22%),
    radial-gradient(circle at 0% 66%, rgba(73, 172, 143, .1), transparent 30%),
    linear-gradient(180deg, #f5f1e8 0%, #fbf7ef 46%, #f2ede2 100%);
  color: var(--invite-ink);
  color-scheme: light;
  font-family: -apple-system, BlinkMacSystemFont, "Segoe UI", sans-serif;
  isolation: isolate;
  -webkit-font-smoothing: antialiased;
  text-rendering: optimizeLegibility;
}

.invite-activity-page *,
.invite-activity-page *::before,
.invite-activity-page *::after {
  box-sizing: border-box;
}

.invite-masthead {
  position: relative;
  overflow: hidden;
  padding: 0 max(24px, calc((100% - 1220px) / 2));
  background:
    radial-gradient(circle at 84% 18%, rgba(255, 213, 118, .28), transparent 30%),
    radial-gradient(circle at 4% 92%, rgba(105, 222, 192, .16), transparent 34%),
    linear-gradient(135deg, #133f37 0%, #0b342d 54%, #06241f 100%);
  color: #f8fcfa;
}

.invite-masthead::before {
  position: absolute;
  top: -250px;
  right: -180px;
  width: 620px;
  height: 620px;
  border: 1px solid rgba(255, 255, 255, .1);
  border-radius: 50%;
  box-shadow:
    0 0 0 70px rgba(255, 255, 255, .025),
    0 0 0 150px rgba(255, 255, 255, .018);
  content: "";
  pointer-events: none;
  animation: invite-breathe 10s ease-in-out infinite;
}

.invite-masthead::after {
  position: absolute;
  bottom: -280px;
  left: -180px;
  width: 520px;
  height: 520px;
  border: 1px solid rgba(255, 213, 118, .12);
  border-radius: 50%;
  content: "";
  pointer-events: none;
  animation: invite-breathe 12s ease-in-out -4s infinite;
}

.invite-topbar {
  position: relative;
  z-index: 2;
  display: flex;
  min-height: 88px;
  align-items: center;
  justify-content: space-between;
  gap: 22px;
  border-bottom: 1px solid rgba(255, 255, 255, .12);
}

.invite-brand-lockup {
  display: flex;
  min-width: 0;
  align-items: center;
  gap: 14px;
}

.invite-brand-mark {
  position: relative;
  display: grid;
  width: 50px;
  height: 50px;
  flex: 0 0 50px;
  place-items: center;
  overflow: hidden;
  border: 1px solid rgba(255, 255, 255, .34);
  border-radius: 15px;
  background: linear-gradient(145deg, #ffe7a6 0%, #e7b657 58%, #c78e2f 100%);
  color: #0b312b;
  box-shadow: 0 12px 28px rgba(0, 0, 0, .24), inset 0 1px 0 rgba(255, 255, 255, .68);
  font-family: Georgia, "Times New Roman", serif;
  font-size: 16px;
  font-weight: 800;
  letter-spacing: .06em;
  text-transform: uppercase;
}

.invite-brand-mark::after {
  position: absolute;
  inset: 5px;
  border: 1px solid rgba(11, 49, 43, .2);
  border-radius: 10px;
  content: "";
  pointer-events: none;
}

.invite-brand-mark.has-logo {
  width: auto;
  min-width: 76px;
  max-width: 146px;
  padding: 7px 12px;
  border-color: rgba(255, 255, 255, .4);
  background: #fffaf0;
}

.invite-brand-mark.has-logo::after {
  display: none;
}

.invite-brand-logo {
  display: block;
  width: 100%;
  max-height: 34px;
  object-fit: contain;
}

.invite-brand-copy {
  display: grid;
  min-width: 0;
  gap: 4px;
}

.invite-brand-name {
  max-width: min(44vw, 460px);
  overflow: hidden;
  color: #fff;
  font-family: Georgia, "Times New Roman", serif;
  font-size: clamp(22px, 2.3vw, 30px);
  font-weight: 700;
  letter-spacing: .025em;
  line-height: 1.05;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.invite-brand-caption {
  display: inline-flex;
  align-items: center;
  gap: 8px;
  color: #e3c47c;
  font-size: 10px;
  font-weight: 800;
  letter-spacing: .18em;
  line-height: 1.2;
  text-transform: uppercase;
}

.invite-brand-caption::before {
  width: 18px;
  height: 1px;
  flex: 0 0 auto;
  background: currentColor;
  content: "";
}

.invite-topbar-actions {
  display: flex;
  align-items: center;
  justify-content: flex-end;
  gap: 16px;
}

.invite-language-picker {
  display: inline-flex;
  min-height: 38px;
  align-items: center;
  gap: 7px;
  padding: 0 10px 0 12px;
  border: 1px solid rgba(255, 255, 255, .2);
  border-radius: 999px;
  background: rgba(255, 255, 255, .07);
  color: #fff;
  backdrop-filter: blur(10px);
}

.invite-language-picker svg {
  width: 15px;
  height: 15px;
  flex: 0 0 auto;
  fill: none;
  stroke: currentColor;
  stroke-linecap: round;
  stroke-linejoin: round;
  stroke-width: 1.6;
  opacity: .78;
}

.invite-language-picker select {
  min-height: 34px;
  padding: 0 2px;
  border: 0;
  background: transparent;
  color: #fff;
  font: inherit;
  font-size: 11px;
  font-weight: 800;
  cursor: pointer;
}

.invite-language-picker select option {
  background: #fff;
  color: #17332d;
}

.invite-store-link {
  display: inline-flex;
  align-items: center;
  gap: 7px;
  padding: 5px 0;
  border: 0;
  border-bottom: 1px solid rgba(255, 255, 255, .4);
  border-radius: 0;
  background: transparent;
  color: #fff;
  font: inherit;
  font-size: 12px;
  font-weight: 750;
  cursor: pointer;
  transition: border-color .16s ease, color .16s ease;
}

.invite-store-link span {
  transition: transform .16s ease;
}

.invite-store-link:hover {
  border-color: #ffd576;
  color: #ffd576;
}

.invite-store-link:hover span {
  transform: translateX(3px);
}

.invite-hero {
  position: relative;
  z-index: 1;
  display: grid;
  grid-template-columns: minmax(0, 1.14fr) minmax(300px, .86fr);
  align-items: center;
  gap: clamp(36px, 6vw, 88px);
  padding: clamp(44px, 6vw, 82px) 0 clamp(54px, 7vw, 96px);
}

.invite-hero-copy,
.invite-hero-visual {
  position: relative;
  z-index: 1;
}

.invite-hero-status {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  gap: 12px;
  margin-bottom: 20px;
}

.invite-status-pill {
  display: inline-flex;
  align-items: center;
  gap: 7px;
  padding: 6px 11px;
  border: 1px solid rgba(255, 213, 118, .36);
  border-radius: 999px;
  background: rgba(255, 213, 118, .12);
  color: #ffe3a3;
  font-size: 10px;
  font-weight: 800;
  letter-spacing: .1em;
  text-transform: uppercase;
}

.invite-status-pill.closed {
  border-color: rgba(255, 255, 255, .2);
  background: rgba(255, 255, 255, .08);
  color: rgba(248, 252, 250, .82);
}

.invite-status-dot {
  width: 6px;
  height: 6px;
  border-radius: 50%;
  background: #ffd576;
  box-shadow: 0 0 0 4px rgba(255, 213, 118, .16);
  animation: invite-status-pulse 2.2s ease-in-out infinite;
}

.invite-status-pill.closed .invite-status-dot {
  background: rgba(248, 252, 250, .55);
  box-shadow: none;
  animation: none;
}

.invite-shared-code {
  display: inline-flex;
  align-items: center;
  gap: 6px;
  padding: 6px 11px;
  border: 1px solid rgba(255, 255, 255, .22);
  border-radius: 999px;
  background: rgba(255, 255, 255, .08);
  color: rgba(248, 252, 250, .86);
  font-size: 10px;
  font-weight: 750;
}

.invite-shared-code strong {
  color: #ffd576;
  font-family: ui-monospace, SFMono-Regular, Menlo, monospace;
  letter-spacing: .08em;
}

.invite-hero-kicker {
  color: #c7f4e5;
  font-size: 11px;
  font-weight: 800;
  letter-spacing: .16em;
  text-transform: uppercase;
}

.invite-hero-title {
  display: grid;
  gap: 2px;
  margin: 0;
  color: #fff;
  font-family: Georgia, "Times New Roman", serif;
  font-size: clamp(48px, 6.4vw, 88px);
  font-weight: 600;
  letter-spacing: -.055em;
  line-height: .96;
}

.invite-hero-reward-line {
  color: #f5d894;
  font-size: .78em;
  font-weight: 500;
  letter-spacing: -.04em;
}

.invite-hero-reward-line strong {
  display: inline-block;
  color: #ffd56f;
  font-size: 1.16em;
  font-weight: 700;
  text-shadow: 0 0 32px rgba(255, 213, 118, .3);
  animation: invite-reward-pop 3.6s ease-in-out infinite;
}

.invite-hero-lede {
  max-width: 620px;
  margin: 22px 0 0;
  color: #fff;
  font-size: clamp(18px, 1.9vw, 23px);
  font-weight: 600;
  line-height: 1.35;
}

.invite-hero-detail {
  max-width: 620px;
  margin: 12px 0 0;
  color: rgba(240, 250, 247, .74);
  font-size: 14px;
  line-height: 1.75;
}

.invite-hero-actions {
  display: flex;
  flex-wrap: wrap;
  gap: 11px;
  margin-top: 30px;
}

.invite-button {
  display: inline-flex;
  min-height: 46px;
  align-items: center;
  justify-content: center;
  gap: 8px;
  padding: 0 20px;
  border: 1px solid transparent;
  border-radius: 11px;
  font: inherit;
  font-size: 12px;
  font-weight: 800;
  letter-spacing: .025em;
  line-height: 1.2;
  text-decoration: none;
  cursor: pointer;
  transition: transform .16s ease, background-color .16s ease, border-color .16s ease, color .16s ease;
}

.invite-button svg {
  width: 16px;
  height: 16px;
  flex: 0 0 auto;
  fill: none;
  stroke: currentColor;
  stroke-linecap: round;
  stroke-linejoin: round;
  stroke-width: 1.7;
}

.invite-button:hover:not(:disabled) {
  transform: translateY(-1px);
}

.invite-button:disabled {
  cursor: not-allowed;
  opacity: .48;
}

.invite-button-gold {
  border-color: #ffd576;
  background: #ffd576;
  color: #15372f;
  box-shadow: 0 12px 26px rgba(0, 0, 0, .16);
}

.invite-button-gold:hover:not(:disabled) {
  border-color: #ffe4a8;
  background: #ffe4a8;
  color: #15372f;
}

.invite-hero-actions .invite-button-gold:not(:disabled),
.invite-public-actions .invite-button-gold:not(:disabled) {
  position: relative;
  overflow: hidden;
  box-shadow: 0 12px 28px rgba(0, 0, 0, .18), 0 0 0 4px rgba(255, 213, 118, .12);
  animation: invite-cta-breathe 3.2s ease-in-out infinite;
}

.invite-hero-actions .invite-button-gold:not(:disabled)::after,
.invite-public-actions .invite-button-gold:not(:disabled)::after {
  position: absolute;
  top: -50%;
  left: -80%;
  width: 45%;
  height: 200%;
  background: linear-gradient(90deg, transparent, rgba(255, 255, 255, .72), transparent);
  transform: skewX(-20deg);
  animation: invite-button-sheen 3.8s ease-in-out infinite;
  content: "";
  pointer-events: none;
}

.invite-button-glass {
  border-color: rgba(255, 255, 255, .26);
  background: rgba(255, 255, 255, .08);
  color: #fff;
}

.invite-button-glass:hover:not(:disabled) {
  border-color: rgba(255, 255, 255, .48);
  background: rgba(255, 255, 255, .14);
  color: #fff;
}

.invite-button-primary {
  border-color: var(--invite-forest);
  background: var(--invite-forest);
  color: #fff;
}

.invite-button-primary:hover:not(:disabled) {
  border-color: var(--invite-forest-deep);
  background: var(--invite-forest-deep);
  color: #fff;
}

.invite-hero-points {
  display: flex;
  flex-wrap: wrap;
  gap: 9px 18px;
  margin: 24px 0 0;
  padding: 0;
  color: rgba(240, 250, 247, .78);
  font-size: 11px;
  list-style: none;
}

.invite-hero-points li {
  display: inline-flex;
  align-items: center;
  gap: 7px;
}

.invite-hero-points li::before {
  width: 5px;
  height: 5px;
  border-radius: 50%;
  background: #ffd576;
  content: "";
}

.invite-hero-visual {
  display: grid;
  min-height: 400px;
  place-items: center;
}

.invite-pass-halo {
  position: absolute;
  width: 340px;
  height: 340px;
  border-radius: 50%;
  background: radial-gradient(circle, rgba(255, 213, 118, .22), transparent 68%);
  animation: invite-halo-pulse 5.5s ease-in-out infinite;
  pointer-events: none;
}

.invite-pass-back,
.invite-pass {
  position: absolute;
  top: 50%;
  left: 50%;
  width: min(100%, 332px);
  border-radius: 26px;
}

.invite-pass-back {
  height: 352px;
  border: 1px solid rgba(255, 255, 255, .15);
  background: rgba(255, 255, 255, .06);
  transform: translate(-50%, -50%) rotate(7deg) translate(16px, -12px);
}

.invite-pass-coin {
  position: absolute;
  z-index: 2;
  width: 34px;
  height: 34px;
  border: 2px solid rgba(255, 255, 255, .55);
  border-radius: 50%;
  background: radial-gradient(circle at 32% 28%, #fff0b1 0%, #ffd569 48%, #d39629 100%);
  box-shadow: 0 10px 22px rgba(0, 0, 0, .24), inset 0 0 0 5px rgba(255, 255, 255, .16);
  pointer-events: none;
}

.invite-pass-coin::after {
  position: absolute;
  inset: 9px;
  border: 1.5px solid rgba(15, 61, 51, .35);
  border-radius: 50%;
  content: "";
}

.invite-pass-coin-one {
  top: 12%;
  left: 3%;
  animation: invite-coin-float 5.4s ease-in-out infinite;
}

.invite-pass-coin-two {
  right: 2%;
  bottom: 13%;
  width: 26px;
  height: 26px;
  animation: invite-coin-float 6.2s ease-in-out -2s infinite;
}

.invite-pass-coin-two::after {
  inset: 7px;
}

.invite-pass {
  z-index: 1;
  display: grid;
  overflow: hidden;
  padding: 28px 28px 24px;
  background:
    radial-gradient(circle at 88% 8%, rgba(255, 255, 255, .52), transparent 25%),
    linear-gradient(145deg, #ffecb7 0%, #efc06b 52%, #d49b36 100%);
  color: #15352e;
  box-shadow: 0 34px 70px rgba(0, 0, 0, .32), inset 0 1px 0 rgba(255, 255, 255, .68);
  transform: translate(-50%, -50%) rotate(-2.5deg);
  animation: invite-pass-float 6.4s ease-in-out infinite;
}

.invite-pass::before {
  position: absolute;
  inset: 10px;
  z-index: 0;
  border: 1px solid rgba(21, 53, 46, .16);
  border-radius: 18px;
  content: "";
  pointer-events: none;
}

.invite-pass::after {
  position: absolute;
  top: -45%;
  left: -40%;
  z-index: 0;
  width: 24%;
  height: 190%;
  background: linear-gradient(90deg, transparent, rgba(255, 255, 255, .62), transparent);
  transform: skewX(-18deg);
  animation: invite-pass-sheen 5.8s ease-in-out infinite;
  content: "";
  pointer-events: none;
}

.invite-pass > * {
  position: relative;
  z-index: 1;
}

.invite-pass-head {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 12px;
  font-size: 10px;
  font-weight: 800;
  letter-spacing: .16em;
  text-transform: uppercase;
}

.invite-pass-spark {
  font-size: 20px;
  line-height: 1;
  animation: invite-spark-twinkle 2.8s ease-in-out infinite;
}

.invite-pass > strong {
  margin-top: 20px;
  font-family: Georgia, "Times New Roman", serif;
  font-size: 68px;
  letter-spacing: -.06em;
  line-height: .95;
}

.invite-pass > p {
  margin: 4px 0 20px;
  font-size: 13px;
  font-weight: 750;
}

.invite-pass-rule {
  border-top: 1px dashed rgba(21, 53, 46, .34);
}

.invite-pass-code {
  display: grid;
  gap: 5px;
  margin-top: 18px;
  padding: 12px 14px;
  border: 1px solid rgba(21, 53, 46, .12);
  border-radius: 12px;
  background: rgba(255, 255, 255, .34);
  text-align: center;
}

.invite-pass-code span {
  font-size: 9px;
  font-weight: 800;
  letter-spacing: .14em;
  text-transform: uppercase;
  opacity: .7;
}

.invite-pass-code strong {
  overflow: hidden;
  font-family: ui-monospace, SFMono-Regular, Menlo, monospace;
  font-size: 19px;
  font-weight: 800;
  letter-spacing: .14em;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.invite-pass-code strong.is-public {
  font-family: inherit;
  font-size: 11px;
  letter-spacing: .08em;
}

.invite-pass-foot {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 12px;
  margin-top: 18px;
  font-size: 9px;
  font-weight: 800;
  letter-spacing: .08em;
  text-transform: uppercase;
}

.invite-pass-store {
  min-width: 0;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.invite-body {
  display: grid;
  gap: clamp(56px, 8vw, 96px);
  width: min(1220px, calc(100% - 48px));
  margin: 0 auto;
  padding: clamp(40px, 6vw, 76px) 0 88px;
}

.invite-alert-stack {
  display: grid;
  gap: 8px;
}

.invite-alert {
  margin: 0;
  padding: 13px 16px;
  border: 1px solid var(--invite-line);
  border-radius: 12px;
  background: var(--invite-surface);
  color: var(--invite-ink);
  font-size: 12px;
  line-height: 1.6;
}

.invite-alert-warning {
  border-color: rgba(154, 103, 0, .28);
  background: #fff6e1;
  color: #7d5200;
}

.invite-section-heading {
  display: grid;
  gap: 10px;
  margin-bottom: 28px;
}

.invite-eyebrow {
  display: flex;
  align-items: center;
  gap: 9px;
  margin: 0;
  color: #9b6f1d;
  font-size: 11px;
  font-weight: 800;
  letter-spacing: .16em;
  text-transform: uppercase;
}

.invite-eyebrow::before {
  width: 22px;
  height: 2px;
  flex: 0 0 auto;
  border-radius: 999px;
  background: currentColor;
  content: "";
}

.invite-section-heading h2,
.invite-detail-card h2 {
  margin: 0;
  color: var(--invite-ink);
  font-family: Georgia, "Times New Roman", serif;
  font-size: clamp(30px, 3.6vw, 46px);
  font-weight: 600;
  letter-spacing: -.035em;
  line-height: 1.08;
}

.invite-section-lede {
  max-width: 640px;
  margin: 0;
  color: var(--invite-muted);
  font-size: 13px;
  line-height: 1.7;
}

.invite-share-section,
.invite-process-section {
  scroll-margin-top: 24px;
}

.invite-public-section {
  scroll-margin-top: 24px;
}

.invite-public-panel {
  position: relative;
  display: grid;
  grid-template-columns: minmax(0, 1.1fr) minmax(260px, .9fr);
  align-items: center;
  gap: clamp(28px, 4.5vw, 58px);
  overflow: hidden;
  padding: clamp(28px, 4.5vw, 52px);
  border-radius: 24px;
  background:
    radial-gradient(circle at 94% 6%, rgba(255, 213, 118, .2), transparent 30%),
    linear-gradient(135deg, #123f37 0%, #082b26 100%);
  color: #fff;
  box-shadow: 0 26px 64px rgba(8, 45, 39, .18);
}

.invite-public-panel::before {
  position: absolute;
  top: -45%;
  right: -12%;
  width: 360px;
  height: 360px;
  border-radius: 50%;
  background: radial-gradient(circle, rgba(255, 213, 118, .18), transparent 68%);
  animation: invite-halo-pulse 6s ease-in-out infinite;
  content: "";
  pointer-events: none;
}

.invite-public-panel > * {
  position: relative;
  z-index: 1;
}

.invite-public-copy .invite-eyebrow {
  color: #e3c47c;
}

.invite-public-copy h2 {
  margin: 10px 0 0;
  color: #fff;
  font-family: Georgia, "Times New Roman", serif;
  font-size: clamp(30px, 3.6vw, 46px);
  font-weight: 600;
  letter-spacing: -.035em;
  line-height: 1.08;
}

.invite-public-copy > p:not(.invite-eyebrow):not(.invite-public-hint) {
  max-width: 610px;
  margin: 14px 0 0;
  color: rgba(240, 250, 247, .76);
  font-size: 14px;
  line-height: 1.75;
}

.invite-public-actions {
  display: flex;
  flex-wrap: wrap;
  gap: 11px;
  margin-top: 26px;
}

.invite-public-hint {
  margin: 14px 0 0;
  color: #ffdf98;
  font-size: 12px;
  line-height: 1.6;
}

.invite-public-benefits {
  display: grid;
  gap: 12px;
  margin: 0;
  padding: 0;
  list-style: none;
}

.invite-public-benefits li {
  display: grid;
  grid-template-columns: 36px minmax(0, 1fr);
  align-items: start;
  gap: 13px;
  padding: 14px;
  border: 1px solid rgba(255, 255, 255, .13);
  border-radius: 14px;
  background: rgba(255, 255, 255, .065);
}

.invite-public-benefits li > span {
  display: grid;
  width: 34px;
  height: 34px;
  place-items: center;
  border-radius: 10px;
  background: rgba(255, 213, 118, .14);
  color: #ffdf98;
  font-family: Georgia, "Times New Roman", serif;
  font-size: 12px;
  font-weight: 700;
}

.invite-public-benefits strong {
  display: block;
  color: #fff;
  font-size: 13px;
  line-height: 1.4;
}

.invite-public-benefits p {
  margin: 3px 0 0;
  color: rgba(240, 250, 247, .68);
  font-size: 11px;
  line-height: 1.55;
}

.invite-share-grid {
  display: grid;
  grid-template-columns: minmax(0, 1.06fr) minmax(0, .94fr);
  gap: 20px;
}

.invite-share-card {
  display: grid;
  min-width: 0;
  align-content: start;
  gap: 14px;
  padding: clamp(24px, 3.2vw, 34px);
  border: 1px solid var(--invite-line);
  border-radius: 22px;
  background: var(--invite-surface);
}

.invite-share-card-primary {
  border-color: transparent;
  background:
    radial-gradient(circle at 96% 4%, rgba(255, 213, 118, .2), transparent 32%),
    linear-gradient(145deg, #123f37 0%, #0a302a 72%);
  color: #fff;
  box-shadow: 0 24px 60px rgba(8, 45, 39, .18);
}

.invite-card-label {
  color: var(--invite-muted);
  font-size: 10px;
  font-weight: 800;
  letter-spacing: .14em;
  text-transform: uppercase;
}

.invite-share-card-primary .invite-card-label {
  color: rgba(248, 252, 250, .66);
}

.invite-link-preview {
  min-height: 48px;
  margin: 0;
  padding: 13px 14px;
  border: 1px solid rgba(255, 255, 255, .14);
  border-radius: 12px;
  background: rgba(255, 255, 255, .08);
  color: #ffe2a0;
  font-family: ui-monospace, SFMono-Regular, Menlo, monospace;
  font-size: 11px;
  line-height: 1.55;
  overflow-wrap: anywhere;
}

.invite-share-actions {
  display: flex;
  flex-wrap: wrap;
  gap: 10px;
}

.invite-code-chip {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 14px;
  margin-top: 4px;
  padding: 12px 14px;
  border: 1px dashed rgba(255, 255, 255, .24);
  border-radius: 12px;
}

.invite-code-chip span {
  color: rgba(248, 252, 250, .64);
  font-size: 10px;
  font-weight: 750;
  letter-spacing: .08em;
  text-transform: uppercase;
}

.invite-code-chip strong {
  color: #ffdf98;
  font-family: ui-monospace, SFMono-Regular, Menlo, monospace;
  font-size: 18px;
  letter-spacing: .14em;
}

.invite-message-preview {
  display: flex;
  min-height: 132px;
  flex: 1;
  margin: 0;
  padding: 16px 17px;
  border: 1px solid var(--invite-line);
  border-radius: 13px;
  background: #f6f2e9;
  color: var(--invite-ink);
  font-size: 12px;
  line-height: 1.7;
  white-space: pre-wrap;
}

.invite-message-footer {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  justify-content: space-between;
  gap: 12px;
  margin-top: 2px;
}

.invite-text-action {
  display: inline-flex;
  align-items: center;
  gap: 6px;
  padding: 5px 0;
  border: 0;
  border-bottom: 1px solid rgba(23, 51, 45, .25);
  border-radius: 0;
  background: transparent;
  color: var(--invite-forest);
  font: inherit;
  font-size: 12px;
  font-weight: 800;
  cursor: pointer;
  transition: border-color .16s ease, color .16s ease;
}

.invite-text-action span {
  transition: transform .16s ease;
}

.invite-text-action:hover {
  border-color: var(--invite-gold);
  color: #8f6415;
}

.invite-text-action:hover span {
  transform: translateX(3px);
}

.invite-copy-feedback {
  margin: 14px 2px 0;
  color: #1f6f54;
  font-size: 12px;
  font-weight: 750;
}

.invite-copy-feedback.is-error {
  color: #a23b2a;
}

.invite-process-section {
  position: relative;
  overflow: hidden;
  padding: clamp(34px, 5vw, 58px);
  border-radius: 30px;
  background:
    radial-gradient(circle at 92% 4%, rgba(255, 213, 118, .24), transparent 28%),
    radial-gradient(circle at 6% 100%, rgba(105, 222, 192, .14), transparent 34%),
    linear-gradient(140deg, #123f37 0%, #0a332c 55%, #06251f 100%);
  color: #f8fcfa;
  box-shadow: 0 30px 76px rgba(7, 42, 36, .24);
  isolation: isolate;
}

.invite-process-section::before {
  position: absolute;
  inset: 0;
  background-image:
    linear-gradient(rgba(255, 255, 255, .035) 1px, transparent 1px),
    linear-gradient(90deg, rgba(255, 255, 255, .035) 1px, transparent 1px);
  background-size: 36px 36px;
  -webkit-mask-image: linear-gradient(180deg, #000, transparent 82%);
  mask-image: linear-gradient(180deg, #000, transparent 82%);
  content: "";
  pointer-events: none;
}

.invite-process-orbit {
  position: absolute;
  border: 1px solid rgba(255, 213, 118, .13);
  border-radius: 50%;
  pointer-events: none;
}

.invite-process-orbit-one {
  top: -260px;
  right: -150px;
  width: 520px;
  height: 520px;
  box-shadow: 0 0 0 70px rgba(255, 255, 255, .018), 0 0 0 150px rgba(255, 255, 255, .012);
  animation: invite-orbit-breathe 12s ease-in-out infinite;
}

.invite-process-orbit-two {
  bottom: -220px;
  left: -130px;
  width: 380px;
  height: 380px;
  border-color: rgba(105, 222, 192, .1);
  animation: invite-orbit-breathe 14s ease-in-out -4s infinite;
}

.invite-process-head {
  position: relative;
  z-index: 1;
  display: flex;
  align-items: flex-end;
  justify-content: space-between;
  gap: 24px;
  margin-bottom: 34px;
}

.invite-process-head .invite-section-heading {
  margin-bottom: 0;
}

.invite-process-head .invite-eyebrow {
  color: #e4c77f;
}

.invite-process-head .invite-section-heading h2 {
  color: #fff;
}

.invite-process-reward {
  display: flex;
  flex: 0 0 auto;
  align-items: center;
  gap: 12px;
  padding: 12px 16px;
  border: 1px solid rgba(255, 213, 118, .3);
  border-radius: 16px;
  background: rgba(255, 255, 255, .065);
  box-shadow: inset 0 1px 0 rgba(255, 255, 255, .08), 0 14px 30px rgba(0, 0, 0, .16);
  backdrop-filter: blur(8px);
}

.invite-process-reward-coin {
  display: grid;
  width: 46px;
  height: 46px;
  flex: 0 0 46px;
  place-items: center;
  border-radius: 50%;
  background: linear-gradient(145deg, #ffecaa 0%, #e8b54e 62%, #c68e29 100%);
  color: #0d3f36;
  box-shadow: 0 0 0 5px rgba(255, 213, 118, .12), 0 10px 22px rgba(0, 0, 0, .24), inset 0 1px 0 rgba(255, 255, 255, .7);
  animation: invite-coin-bob 3.4s ease-in-out infinite;
}

.invite-process-reward-coin svg {
  width: 28px;
  height: 28px;
  fill: none;
  stroke: currentColor;
  stroke-linecap: round;
  stroke-linejoin: round;
  stroke-width: 1.7;
}

.invite-process-reward div {
  display: grid;
  gap: 2px;
}

.invite-process-reward div span {
  color: rgba(248, 252, 250, .66);
  font-size: 9px;
  font-weight: 800;
  letter-spacing: .08em;
  text-transform: uppercase;
}

.invite-process-reward strong {
  color: #ffd576;
  font-family: Georgia, "Times New Roman", serif;
  font-size: 25px;
  line-height: 1;
}

.invite-step-grid {
  position: relative;
  z-index: 1;
  display: grid;
  grid-template-columns: repeat(3, minmax(0, 1fr));
  gap: clamp(24px, 3vw, 36px);
  margin: 0;
  padding: 0;
  list-style: none;
}

.invite-step-card {
  position: relative;
  display: grid;
  grid-template-rows: auto auto 1fr;
  gap: 16px;
  padding: 22px;
  border: 1px solid rgba(255, 255, 255, .42);
  border-radius: 22px;
  background: linear-gradient(180deg, #fffdf8 0%, #f7f1e5 100%);
  color: var(--invite-ink);
  box-shadow: 0 18px 40px rgba(0, 0, 0, .2), inset 0 1px 0 rgba(255, 255, 255, .84);
  transition: transform .2s ease, box-shadow .2s ease, border-color .2s ease;
}

.invite-step-card:hover {
  border-color: rgba(255, 213, 118, .86);
  box-shadow: 0 26px 52px rgba(0, 0, 0, .26);
  transform: translateY(-4px);
}

.invite-step-card:not(:last-child)::after {
  position: absolute;
  top: 50%;
  left: calc(100% + clamp(12px, 1.5vw, 18px) - 7px);
  z-index: 2;
  width: 14px;
  height: 14px;
  border-top: 3px solid #e2b24d;
  border-right: 3px solid #e2b24d;
  transform: translateY(-50%) rotate(45deg);
  content: "";
  pointer-events: none;
}

.invite-step-card-head {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 12px;
}

.invite-step-index {
  display: inline-grid;
  width: 46px;
  height: 46px;
  place-items: center;
  border-radius: 14px;
  background: linear-gradient(145deg, #155446, #0b3a31);
  color: #ffe18e;
  font-family: Georgia, "Times New Roman", serif;
  font-size: 18px;
  font-weight: 700;
  box-shadow: 0 10px 20px rgba(10, 48, 40, .2), inset 0 1px 0 rgba(255, 255, 255, .16);
}

.invite-step-pulse {
  width: 8px;
  height: 8px;
  border-radius: 50%;
  background: #d5a13b;
  box-shadow: 0 0 0 5px rgba(213, 161, 59, .16);
  animation: invite-step-pulse 2.4s ease-in-out infinite;
}

.invite-step-pulse-delay { animation-delay: .8s; }
.invite-step-pulse-delay-two { animation-delay: 1.6s; }

.invite-step-visual {
  position: relative;
  display: grid;
  min-height: 158px;
  place-items: center;
  overflow: hidden;
  border: 1px solid rgba(13, 63, 54, .08);
  border-radius: 18px;
  background:
    radial-gradient(circle at 82% 8%, rgba(255, 213, 118, .35), transparent 34%),
    linear-gradient(145deg, #f4ecd9 0%, #e8f1e9 100%);
}

.invite-step-visual-share {
  background:
    radial-gradient(circle at 82% 8%, rgba(255, 213, 118, .38), transparent 34%),
    linear-gradient(145deg, #f8efd9 0%, #ebf2e9 100%);
}

.invite-step-visual-register {
  background:
    radial-gradient(circle at 14% 8%, rgba(105, 222, 192, .22), transparent 34%),
    linear-gradient(145deg, #f0f6f2 0%, #fbf5e8 100%);
}

.invite-step-visual-reward {
  background:
    radial-gradient(circle at 76% 8%, rgba(255, 213, 118, .48), transparent 36%),
    linear-gradient(145deg, #fff7e2 0%, #eaf4ed 100%);
}

.invite-step-visual::before {
  position: absolute;
  inset: 11px;
  border: 1px dashed rgba(13, 63, 54, .12);
  border-radius: 13px;
  content: "";
  pointer-events: none;
}

.invite-step-visual svg {
  position: relative;
  z-index: 1;
  width: min(100%, 192px);
  height: auto;
  filter: drop-shadow(0 8px 16px rgba(13, 63, 54, .09));
}

.invite-art-panel {
  fill: rgba(255, 255, 255, .5);
  stroke: rgba(13, 63, 54, .07);
  stroke-width: 1.5;
}

.invite-art-card {
  fill: #fffdf8;
  stroke: rgba(13, 63, 54, .28);
  stroke-width: 2;
}

.invite-art-avatar-bg { fill: #0e4439; }
.invite-art-avatar-head,
.invite-art-avatar-body { fill: #ffdc88; }
.invite-art-check-bg { fill: #e5b34d; stroke: #fffdf8; stroke-width: 3; }

.invite-art-field {
  fill: none;
  stroke: rgba(14, 68, 57, .34);
  stroke-linecap: round;
  stroke-width: 4;
}

.invite-art-field-short { stroke: rgba(14, 68, 57, .2); }

.invite-art-flow {
  fill: none;
  stroke: #c79231;
  stroke-dasharray: 4 6;
  stroke-linecap: round;
  stroke-width: 2.5;
  animation: invite-dash-flow 1.8s linear infinite;
}

.invite-art-arrow {
  fill: none;
  stroke: #c79231;
  stroke-linecap: round;
  stroke-linejoin: round;
  stroke-width: 2.5;
}

.invite-art-link {
  fill: none;
  stroke: #0e4439;
  stroke-linecap: round;
  stroke-linejoin: round;
  stroke-width: 2.7;
}

.invite-art-check {
  fill: none;
  stroke: #0b342d;
  stroke-dasharray: 30;
  stroke-linecap: round;
  stroke-linejoin: round;
  stroke-width: 3.5;
  animation: invite-check-draw 3.4s ease-in-out infinite;
}

.invite-art-wallet {
  fill: #0f4b3e;
  stroke: #0a352d;
  stroke-width: 2;
}

.invite-art-wallet-flap { fill: #e2ae4a; }
.invite-art-wallet-pocket { fill: #0a372f; stroke: #ffd576; stroke-width: 2; }
.invite-art-coin-bg { fill: #ffdf86; stroke: #fff7dc; stroke-width: 3; }

.invite-art-coin-mark {
  fill: none;
  stroke: #0d3f36;
  stroke-linecap: round;
  stroke-linejoin: round;
  stroke-width: 3;
}

.invite-art-spark {
  fill: #dca43c;
  transform-box: fill-box;
  transform-origin: center;
  animation: invite-art-spark 2.8s ease-in-out infinite;
}

.invite-art-spark-delay { animation-delay: 1.2s; }

.invite-step-amount {
  position: absolute;
  right: 12px;
  bottom: 12px;
  z-index: 2;
  padding: 7px 12px;
  border: 1px solid rgba(255, 255, 255, .22);
  border-radius: 999px;
  background: linear-gradient(135deg, #0f5042, #166b56);
  color: #fff0a1;
  font-family: Georgia, "Times New Roman", serif;
  font-size: 18px;
  font-weight: 700;
  box-shadow: 0 8px 18px rgba(8, 50, 42, .28), inset 0 1px 0 rgba(255, 255, 255, .16);
  animation: invite-reward-chip 3.6s ease-in-out infinite;
}

.invite-step-copy h3 {
  margin: 0;
  color: #15372f;
  font-size: 17px;
  font-weight: 700;
  line-height: 1.38;
}

.invite-step-copy p {
  margin: 7px 0 0;
  color: #62746d;
  font-size: 12.5px;
  line-height: 1.65;
}

.invite-process-note {
  position: relative;
  z-index: 1;
  display: flex;
  align-items: flex-start;
  gap: 10px;
  margin: 28px 0 0;
  padding: 15px 18px;
  border: 1px solid rgba(255, 213, 118, .2);
  border-radius: 14px;
  background: rgba(255, 255, 255, .06);
  color: rgba(240, 250, 247, .76);
  font-size: 12px;
  line-height: 1.65;
}

.invite-process-note-icon {
  flex: 0 0 auto;
  color: #ffd576;
  font-size: 14px;
  line-height: 1.35;
  animation: invite-spark-twinkle 2.8s ease-in-out infinite;
}

.invite-details-grid {
  display: grid;
  grid-template-columns: minmax(0, .95fr) minmax(0, 1.05fr);
  gap: 20px;
}

.invite-detail-card {
  display: grid;
  min-width: 0;
  align-content: start;
  gap: 12px;
  padding: clamp(26px, 4vw, 42px);
  border: 1px solid var(--invite-line);
  border-radius: 22px;
  background: var(--invite-surface);
  box-shadow: 0 16px 38px rgba(23, 51, 45, .06);
}

.invite-redeem-card {
  border-color: rgba(196, 152, 75, .28);
  background:
    radial-gradient(circle at 92% 4%, rgba(255, 213, 118, .24), transparent 32%),
    var(--invite-surface);
}

.invite-detail-card > p:not(.invite-eyebrow) {
  margin: 0;
  color: var(--invite-muted);
  font-size: 13px;
  line-height: 1.7;
}

.invite-detail-card h2 {
  font-size: clamp(27px, 3.2vw, 38px);
}

.invite-checkout-demo {
  display: grid;
  gap: 9px;
  margin: 10px 0 4px;
  padding: 18px;
  border: 1px solid var(--invite-line);
  border-radius: 14px;
  background: linear-gradient(145deg, #f7f1e4 0%, #fffaf0 100%);
  box-shadow: inset 0 1px 0 #fff;
}

.invite-checkout-row,
.invite-checkout-total {
  display: flex;
  align-items: baseline;
  justify-content: space-between;
  gap: 12px;
  color: var(--invite-muted);
  font-size: 12px;
}

.invite-checkout-row strong {
  color: var(--invite-ink);
  font-variant-numeric: tabular-nums;
}

.invite-checkout-row.reward strong {
  color: #1f6f54;
}

.invite-checkout-row.reward {
  padding: 8px 10px;
  border-radius: 9px;
  background: rgba(31, 111, 84, .08);
}

.invite-checkout-total {
  margin-top: 4px;
  padding-top: 12px;
  border-top: 1px solid rgba(23, 51, 45, .16);
  color: var(--invite-ink);
  font-weight: 750;
}

.invite-checkout-total strong {
  font-family: Georgia, "Times New Roman", serif;
  font-size: 26px;
  font-variant-numeric: tabular-nums;
}

.invite-example-note {
  padding: 12px 14px;
  border-radius: 11px;
  background: #f6f2e9;
  font-size: 12px !important;
  line-height: 1.6 !important;
}

.invite-rule-list {
  display: grid;
  gap: 0;
  margin: 8px 0 0;
  padding: 0;
  list-style: none;
}

.invite-rule-list li {
  display: grid;
  grid-template-columns: 36px minmax(0, 1fr);
  gap: 13px;
  align-items: start;
  padding: 15px 0;
  border-bottom: 1px solid var(--invite-line);
}

.invite-rule-list li:first-child {
  padding-top: 4px;
}

.invite-rule-list li:last-child {
  border-bottom: 0;
  padding-bottom: 0;
}

.invite-rule-list li.warning {
  margin-top: 4px;
  padding: 14px;
  border: 1px solid rgba(154, 103, 0, .24);
  border-radius: 13px;
  background: #fff6e4;
}

.invite-rule-list li.warning:last-child {
  padding-bottom: 14px;
}

.invite-rule-icon {
  display: grid;
  width: 34px;
  height: 34px;
  place-items: center;
  border: 1px solid var(--invite-line);
  border-radius: 10px;
  background: #f6f2e9;
  color: var(--invite-forest);
  font-size: 15px;
  font-weight: 800;
}

.invite-rule-list li.warning .invite-rule-icon {
  border-color: rgba(154, 103, 0, .2);
  background: #fffdf7;
  color: #8a5a06;
}

.invite-rule-list strong {
  display: block;
  color: var(--invite-ink);
  font-size: 13px;
  line-height: 1.4;
}

.invite-rule-list p {
  margin: 4px 0 0;
  color: var(--invite-muted);
  font-size: 12px;
  line-height: 1.6;
}

.invite-button:focus-visible,
.invite-store-link:focus-visible,
.invite-text-action:focus-visible,
.invite-language-picker select:focus-visible {
  outline: 2px solid var(--invite-gold);
  outline-offset: 3px;
}

@keyframes invite-breathe {
  0%, 100% { opacity: .62; transform: scale(.97); }
  50% { opacity: 1; transform: scale(1.04); }
}

@keyframes invite-status-pulse {
  0%, 100% { transform: scale(1); box-shadow: 0 0 0 4px rgba(255, 213, 118, .16); }
  50% { transform: scale(1.15); box-shadow: 0 0 0 7px rgba(255, 213, 118, .06); }
}

@keyframes invite-reward-pop {
  0%, 100% { transform: scale(1); text-shadow: 0 0 24px rgba(255, 213, 118, .24); }
  50% { transform: scale(1.035); text-shadow: 0 0 40px rgba(255, 213, 118, .46); }
}

@keyframes invite-cta-breathe {
  0%, 100% { box-shadow: 0 12px 28px rgba(0, 0, 0, .18), 0 0 0 4px rgba(255, 213, 118, .12); }
  50% { box-shadow: 0 14px 32px rgba(0, 0, 0, .24), 0 0 0 8px rgba(255, 213, 118, .22); }
}

@keyframes invite-button-sheen {
  0%, 58% { left: -80%; opacity: 0; }
  68% { opacity: .85; }
  100% { left: 130%; opacity: 0; }
}

@keyframes invite-halo-pulse {
  0%, 100% { opacity: .66; transform: scale(.92); }
  50% { opacity: 1; transform: scale(1.08); }
}

@keyframes invite-pass-float {
  0%, 100% { transform: translate(-50%, calc(-50% - 5px)) rotate(-2.5deg); }
  50% { transform: translate(-50%, calc(-50% + 7px)) rotate(-1.2deg); }
}

@keyframes invite-pass-sheen {
  0%, 58% { left: -40%; opacity: 0; }
  68% { opacity: .9; }
  100% { left: 130%; opacity: 0; }
}

@keyframes invite-spark-twinkle {
  0%, 100% { opacity: .4; transform: scale(.82) rotate(0deg); }
  50% { opacity: 1; transform: scale(1.16) rotate(12deg); }
}

@keyframes invite-coin-float {
  0%, 100% { transform: translateY(0) rotate(-8deg); }
  50% { transform: translateY(-8px) rotate(8deg); }
}

@keyframes invite-orbit-breathe {
  0%, 100% { opacity: .55; transform: scale(.97); }
  50% { opacity: .95; transform: scale(1.04); }
}

@keyframes invite-coin-bob {
  0%, 100% { transform: translateY(0) rotate(-5deg); }
  50% { transform: translateY(-4px) rotate(5deg); }
}

@keyframes invite-step-pulse {
  0%, 100% { opacity: .55; transform: scale(.85); box-shadow: 0 0 0 4px rgba(213, 161, 59, .12); }
  50% { opacity: 1; transform: scale(1.12); box-shadow: 0 0 0 7px rgba(213, 161, 59, .06); }
}

@keyframes invite-dash-flow {
  to { stroke-dashoffset: -20; }
}

@keyframes invite-check-draw {
  0%, 18% { stroke-dashoffset: 30; }
  38%, 86% { stroke-dashoffset: 0; }
  100% { stroke-dashoffset: -30; }
}

@keyframes invite-art-spark {
  0%, 100% { opacity: .32; transform: scale(.75); }
  50% { opacity: 1; transform: scale(1.2); }
}

@keyframes invite-reward-chip {
  0%, 100% { transform: scale(1); box-shadow: 0 8px 18px rgba(8, 50, 42, .28), inset 0 1px 0 rgba(255, 255, 255, .16); }
  50% { transform: scale(1.045); box-shadow: 0 12px 24px rgba(8, 50, 42, .34), inset 0 1px 0 rgba(255, 255, 255, .2); }
}

@media (max-width: 1024px) {
  .invite-hero {
    grid-template-columns: minmax(0, 1fr);
    gap: 42px;
  }

  .invite-hero-visual {
    min-height: 360px;
  }

  .invite-share-grid,
  .invite-details-grid,
  .invite-public-panel {
    grid-template-columns: minmax(0, 1fr);
  }

  .invite-process-head {
    align-items: flex-start;
    flex-direction: column;
  }
}

@media (max-width: 820px) {
  .invite-process-section {
    padding: 30px 22px;
    border-radius: 24px;
  }

  .invite-process-head {
    margin-bottom: 26px;
  }

  .invite-step-grid {
    grid-template-columns: minmax(0, 1fr);
    gap: 30px;
  }

  .invite-step-card {
    grid-template-columns: 140px minmax(0, 1fr);
    grid-template-rows: auto 1fr;
    align-items: center;
    gap: 10px 18px;
    padding: 18px;
  }

  .invite-step-card-head {
    grid-column: 1 / -1;
  }

  .invite-step-visual {
    min-height: 118px;
  }

  .invite-step-visual svg {
    width: min(100%, 150px);
  }

  .invite-step-card:not(:last-child)::after {
    top: calc(100% + 8px);
    left: 50%;
    transform: translateX(-50%) rotate(135deg);
  }

  .invite-step-copy h3 {
    font-size: 16px;
  }
}

@media (max-width: 640px) {
  .invite-masthead {
    padding: 0 16px;
  }

  .invite-topbar {
    min-height: 74px;
    flex-wrap: wrap;
    gap: 10px 14px;
    padding: 14px 0;
  }

  .invite-brand-mark {
    width: 42px;
    height: 42px;
    flex-basis: 42px;
    border-radius: 12px;
    font-size: 14px;
  }

  .invite-brand-mark.has-logo {
    min-width: 64px;
    max-width: 112px;
    padding: 6px 9px;
  }

  .invite-brand-lockup {
    gap: 10px;
  }

  .invite-brand-name {
    max-width: 43vw;
    font-size: 21px;
  }

  .invite-brand-caption {
    display: none;
  }

  .invite-topbar-actions {
    gap: 12px;
  }

  .invite-language-picker {
    min-height: 36px;
    padding: 0 8px 0 10px;
  }

  .invite-store-link {
    font-size: 11px;
  }

  .invite-hero {
    gap: 34px;
    padding: 36px 0 48px;
  }

  .invite-hero-title {
    font-size: clamp(43px, 13vw, 60px);
  }

  .invite-hero-lede {
    margin-top: 18px;
    font-size: 18px;
  }

  .invite-hero-visual {
    min-height: 320px;
  }

  .invite-pass-back,
  .invite-pass {
    width: min(100%, 300px);
  }

  .invite-pass-back {
    height: 318px;
  }

  .invite-pass {
    padding: 24px 22px 21px;
    border-radius: 22px;
  }

  .invite-pass > strong {
    font-size: 58px;
  }

  .invite-body {
    gap: 52px;
    width: calc(100% - 32px);
    padding: 36px 0 58px;
  }

  .invite-share-card,
  .invite-detail-card {
    padding: 22px 18px;
    border-radius: 18px;
  }

  .invite-share-actions,
  .invite-hero-actions,
  .invite-public-actions,
  .invite-message-footer {
    align-items: stretch;
    flex-direction: column;
  }

  .invite-share-actions .invite-button,
  .invite-hero-actions .invite-button,
  .invite-public-actions .invite-button,
  .invite-message-footer .invite-button {
    width: 100%;
  }

  .invite-public-panel {
    padding: 26px 18px;
    border-radius: 18px;
  }

  .invite-text-action {
    align-self: flex-start;
  }

  .invite-code-chip {
    align-items: flex-start;
    flex-direction: column;
    gap: 4px;
  }

  .invite-process-note {
    margin-top: 26px;
    padding: 13px 14px;
  }

  .invite-process-reward {
    width: 100%;
    justify-content: flex-start;
  }

  .invite-step-card {
    grid-template-columns: minmax(0, 1fr);
    grid-template-rows: auto auto 1fr;
    gap: 14px;
    padding: 16px;
  }

  .invite-step-card-head {
    grid-column: auto;
  }

  .invite-step-visual {
    min-height: 150px;
  }

  .invite-step-visual svg {
    width: min(100%, 190px);
  }

  .invite-step-amount {
    right: 10px;
    bottom: 10px;
    font-size: 16px;
  }

  .invite-rule-list li.warning {
    padding: 13px;
  }
}

@media (prefers-reduced-motion: reduce) {
  .invite-button,
  .invite-store-link,
  .invite-store-link span,
  .invite-text-action,
  .invite-text-action span,
  .invite-step-card {
    transition: none;
  }

  .invite-button:hover:not(:disabled) {
    transform: none;
  }

  .invite-store-link:hover span,
  .invite-text-action:hover span {
    transform: none;
  }

  .invite-masthead::before,
  .invite-masthead::after,
  .invite-status-dot,
  .invite-hero-reward-line strong,
  .invite-hero-actions .invite-button-gold:not(:disabled),
  .invite-hero-actions .invite-button-gold:not(:disabled)::after,
  .invite-public-actions .invite-button-gold:not(:disabled),
  .invite-public-actions .invite-button-gold:not(:disabled)::after,
  .invite-pass-halo,
  .invite-pass::after,
  .invite-pass,
  .invite-pass-spark,
  .invite-pass-coin,
  .invite-process-orbit,
  .invite-process-reward-coin,
  .invite-step-pulse,
  .invite-step-amount,
  .invite-art-flow,
  .invite-art-check,
  .invite-art-spark,
  .invite-process-note-icon,
  .invite-public-panel::before {
    animation: none;
  }

  .invite-pass::after,
  .invite-hero-actions .invite-button-gold:not(:disabled)::after,
  .invite-public-actions .invite-button-gold:not(:disabled)::after {
    opacity: 0;
  }

  .invite-step-card:hover {
    transform: none;
  }
}
</style>
