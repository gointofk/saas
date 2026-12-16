<script setup lang="ts">
import { computed } from 'vue'
import type { ReferralRewardSummary } from '../types/customer'

const props = defineProps<{
  summary: ReferralRewardSummary | null
  rewardAmount: number | string
  t: (text: string, values?: readonly unknown[]) => string
  money: (value: unknown) => string
}>()

const emit = defineEmits<{
  navigate: [page: string]
}>()

const formattedReward = computed(() => props.money(props.rewardAmount))
</script>

<template>
  <aside class="referral-promo-card" :aria-label="t('Invite and earn')">
    <span class="referral-promo-sunburst" aria-hidden="true"></span>
    <span class="referral-promo-glow" aria-hidden="true"></span>
    <span class="referral-promo-spark referral-promo-spark-one" aria-hidden="true"></span>
    <span class="referral-promo-spark referral-promo-spark-two" aria-hidden="true"></span>
    <div class="referral-promo-lead">
      <div class="referral-promo-megaphone" aria-hidden="true">
        <span class="referral-promo-megaphone-ping"></span>
        <span class="referral-promo-megaphone-ping referral-promo-megaphone-ping-delay"></span>
        <svg viewBox="0 0 64 64" focusable="false">
          <defs>
            <linearGradient id="referral-promo-megaphone-gold" x1="8" y1="12" x2="48" y2="52" gradientUnits="userSpaceOnUse">
              <stop stop-color="#fff7bc" />
              <stop offset=".52" stop-color="#ffd84d" />
              <stop offset="1" stop-color="#efa10f" />
            </linearGradient>
          </defs>
          <path class="referral-promo-megaphone-body" d="M10 25h7.5L42 14v36L17.5 39H10a4 4 0 0 1-4-4v-6a4 4 0 0 1 4-4Z" />
          <path class="referral-promo-megaphone-rim" d="M42 13h4.5v38H42z" />
          <path class="referral-promo-megaphone-handle" d="m19.5 39.5 3.5 12.5h7l-4-13.5Z" />
          <path class="referral-promo-megaphone-wave" d="M48.5 24.5c2.9 4 2.9 11 0 15" />
          <path class="referral-promo-megaphone-wave referral-promo-megaphone-wave-outer" d="M54.5 20c5.1 7 5.1 17 0 24" />
        </svg>
      </div>
      <div class="referral-promo-copy">
        <span class="referral-promo-kicker">
          <span class="referral-promo-kicker-dot" aria-hidden="true"></span>
          {{ t('Invite & Earn') }}
        </span>
        <h2>
          <span>{{ t('Invite friends.') }}</span>
          <span class="referral-promo-highlight">{{ t('Earn') }} <strong>{{ formattedReward }}</strong></span>
        </h2>
        <p>{{ t('in store credit for every successful registration.') }}</p>
      </div>
    </div>

    <div class="referral-promo-actions">
      <div v-if="summary" class="referral-promo-balance">
        <span>{{ t('Available store credit') }}</span>
        <strong>{{ money(summary.availableBalance) }}</strong>
      </div>
      <a class="referral-promo-primary" href="/invite" @click.prevent="emit('navigate', 'invite')">
        {{ t('Open invite activity') }}
        <span class="referral-promo-arrow" aria-hidden="true">→</span>
      </a>
    </div>
  </aside>
</template>

<style scoped>
.referral-promo-card {
  position: relative;
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 28px;
  overflow: hidden;
  padding: 26px 30px;
  border: 1.5px solid rgba(255, 248, 204, .9);
  border-radius: 22px;
  background:
    radial-gradient(circle at 90% 0%, rgba(255, 255, 255, .8), transparent 30%),
    radial-gradient(circle at 4% 110%, rgba(11, 85, 70, .22), transparent 42%),
    linear-gradient(112deg, #ffe263 0%, #ffc83a 50%, #f6a71f 100%);
  color: #123c33;
  box-shadow:
    0 0 0 1px rgba(171, 103, 0, .26),
    0 24px 60px rgba(233, 151, 15, .36),
    0 0 64px rgba(255, 210, 80, .2),
    inset 0 1px 0 rgba(255, 255, 255, .76);
  isolation: isolate;
  animation: referral-promo-card-pulse 5.6s ease-in-out infinite;
}
.referral-promo-card::before {
  position: absolute;
  top: -60%;
  left: -35%;
  z-index: 0;
  width: 20%;
  height: 220%;
  background: linear-gradient(90deg, transparent, rgba(255, 255, 255, .72), transparent);
  transform: skewX(-18deg);
  animation: referral-promo-sheen 4.8s cubic-bezier(.4, 0, .2, 1) infinite;
  content: "";
  pointer-events: none;
}
.referral-promo-sunburst {
  position: absolute;
  top: 50%;
  left: -40px;
  z-index: 0;
  width: 220px;
  height: 220px;
  border-radius: 50%;
  background: repeating-conic-gradient(from 0deg, rgba(255, 255, 255, .25) 0deg 7deg, transparent 7deg 18deg);
  -webkit-mask-image: radial-gradient(circle, #000 0 40%, transparent 70%);
  mask-image: radial-gradient(circle, #000 0 40%, transparent 70%);
  transform: translateY(-50%) rotate(0deg);
  animation: referral-promo-rays 34s linear infinite;
  pointer-events: none;
}
.referral-promo-glow {
  position: absolute;
  top: 50%;
  right: 12%;
  z-index: 0;
  width: 280px;
  height: 220px;
  border-radius: 50%;
  background: radial-gradient(circle, rgba(255, 255, 255, .38), transparent 68%);
  filter: blur(8px);
  transform: translateY(-50%);
  animation: referral-promo-glow 6s ease-in-out infinite;
  pointer-events: none;
}
.referral-promo-spark {
  position: absolute;
  z-index: 1;
  width: 10px;
  height: 10px;
  border-radius: 2px;
  background: #fff9dd;
  box-shadow: 0 0 12px rgba(255, 255, 255, .85);
  transform: rotate(45deg);
  pointer-events: none;
}
.referral-promo-spark-one { top: 18px; right: 29%; animation: referral-promo-sparkle 3.2s ease-in-out infinite; }
.referral-promo-spark-two { bottom: 17px; left: 39%; width: 7px; height: 7px; animation: referral-promo-sparkle 3.8s ease-in-out 1.1s infinite; }
.referral-promo-lead { position: relative; z-index: 1; display: flex; min-width: 0; align-items: center; gap: 18px; }
.referral-promo-megaphone {
  position: relative;
  display: grid;
  width: 78px;
  height: 78px;
  flex: 0 0 78px;
  place-items: center;
  border: 1px solid rgba(255, 244, 188, .35);
  border-radius: 50%;
  background: radial-gradient(circle at 32% 24%, #1d7962 0%, #0b493c 55%, #062d26 100%);
  color: #ffe06a;
  box-shadow:
    0 14px 34px rgba(7, 51, 43, .38),
    0 0 0 6px rgba(255, 248, 214, .38),
    inset 0 1px 0 rgba(255, 255, 255, .25);
  animation: referral-promo-megaphone-sway 4.2s ease-in-out infinite;
}
.referral-promo-megaphone-ping {
  position: absolute;
  inset: -4px;
  border: 2px solid rgba(255, 244, 183, .78);
  border-radius: 50%;
  animation: referral-promo-ping 2.8s cubic-bezier(.2, .7, .3, 1) infinite;
  pointer-events: none;
}
.referral-promo-megaphone-ping-delay { animation-delay: 1.4s; }
.referral-promo-megaphone svg { width: 47px; height: 47px; filter: drop-shadow(0 6px 10px rgba(0, 0, 0, .18)); }
.referral-promo-megaphone-body { fill: url(#referral-promo-megaphone-gold); }
.referral-promo-megaphone-rim { fill: #f2a51d; }
.referral-promo-megaphone-handle { fill: #e9a725; }
.referral-promo-megaphone-wave { fill: none; stroke: #ffe783; stroke-linecap: round; stroke-width: 3; }
.referral-promo-copy { display: grid; min-width: 0; gap: 7px; }
.referral-promo-kicker {
  display: inline-flex;
  width: fit-content;
  align-items: center;
  gap: 7px;
  padding: 5px 11px;
  border: 1px solid rgba(255, 255, 255, .25);
  border-radius: 999px;
  background: linear-gradient(135deg, #114e41, #0a362e);
  color: #fff1a8;
  font-size: 10px;
  font-weight: 800;
  letter-spacing: .13em;
  text-transform: uppercase;
  box-shadow: 0 5px 14px rgba(9, 47, 40, .24);
}
.referral-promo-kicker-dot {
  width: 6px;
  height: 6px;
  border-radius: 50%;
  background: #ffe16a;
  box-shadow: 0 0 0 3px rgba(255, 225, 106, .2);
  animation: referral-promo-dot 1.8s ease-in-out infinite;
}
.referral-promo-copy h2 {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  gap: 6px 10px;
  margin: 0;
  color: #0d372f;
  font-size: clamp(23px, 2.4vw, 31px);
  font-weight: 800;
  letter-spacing: -.035em;
  line-height: 1.08;
}
.referral-promo-highlight { display: inline-flex; align-items: center; gap: 6px; white-space: nowrap; }
.referral-promo-copy h2 strong {
  display: inline-flex;
  align-items: center;
  padding: 4px 12px 5px;
  border: 1px solid rgba(255, 255, 255, .25);
  border-radius: 999px;
  background: linear-gradient(135deg, #0f5042 0%, #166b56 100%);
  color: #fff0a1;
  font-family: Georgia, "Times New Roman", serif;
  font-size: 1.15em;
  font-weight: 700;
  letter-spacing: -.04em;
  line-height: 1;
  box-shadow: 0 8px 18px rgba(8, 50, 42, .28), inset 0 1px 0 rgba(255, 255, 255, .18);
  animation: referral-promo-reward 3.6s ease-in-out infinite;
}
.referral-promo-copy p { margin: 0; color: rgba(13, 55, 47, .8); font-size: 13px; font-weight: 600; line-height: 1.45; }
.referral-promo-actions { position: relative; z-index: 1; display: flex; flex: 0 0 auto; align-items: center; gap: 12px; }
.referral-promo-balance {
  display: grid;
  min-width: 124px;
  gap: 2px;
  padding: 10px 14px;
  border: 1px solid rgba(18, 63, 54, .18);
  border-radius: 13px;
  background: rgba(255, 255, 255, .72);
  box-shadow: inset 0 1px 0 rgba(255, 255, 255, .8), 0 6px 16px rgba(100, 62, 4, .1);
  backdrop-filter: blur(6px);
}
.referral-promo-balance span { color: rgba(18, 56, 48, .72); font-size: 9px; font-weight: 800; letter-spacing: .04em; text-transform: uppercase; }
.referral-promo-balance strong { color: #0b4a3d; font-size: 21px; font-variant-numeric: tabular-nums; line-height: 1.15; }
.referral-promo-card a.referral-promo-primary {
  display: inline-flex;
  min-height: 50px;
  align-items: center;
  justify-content: center;
  gap: 9px;
  padding: 0 22px;
  border: 1px solid rgba(255, 255, 255, .18);
  border-radius: 12px;
  background: linear-gradient(135deg, #0e4c3e 0%, #08362e 100%);
  color: #fff8e7;
  font: inherit;
  font-size: 13px;
  font-weight: 800;
  text-align: center;
  text-decoration: none;
  white-space: nowrap;
  box-shadow: 0 12px 26px rgba(7, 48, 40, .34), 0 0 0 4px rgba(255, 255, 255, .16), inset 0 1px 0 rgba(255, 255, 255, .2);
  animation: referral-promo-cta 3s ease-in-out infinite;
  transition: background .16s ease, box-shadow .16s ease, transform .16s ease;
}
.referral-promo-card a.referral-promo-primary:hover {
  background: linear-gradient(135deg, #196350, #0e4036);
  color: #fff;
  box-shadow: 0 15px 30px rgba(7, 48, 40, .42), 0 0 0 6px rgba(255, 246, 178, .28), inset 0 1px 0 rgba(255, 255, 255, .22);
  transform: translateY(-2px);
}
.referral-promo-arrow { display: inline-block; animation: referral-promo-arrow 1.8s ease-in-out infinite; transition: transform .16s ease; }
.referral-promo-card a.referral-promo-primary:hover .referral-promo-arrow { transform: translateX(3px); }
.referral-promo-card a.referral-promo-primary:focus-visible {
  outline: 2px solid #0b4a3d;
  outline-offset: 3px;
}
@keyframes referral-promo-card-pulse {
  0%, 100% {
    box-shadow:
      0 0 0 1px rgba(171, 103, 0, .26),
      0 24px 60px rgba(233, 151, 15, .32),
      0 0 48px rgba(255, 210, 80, .16),
      inset 0 1px 0 rgba(255, 255, 255, .76);
  }
  50% {
    box-shadow:
      0 0 0 1px rgba(171, 103, 0, .3),
      0 28px 66px rgba(233, 151, 15, .42),
      0 0 76px rgba(255, 210, 80, .32),
      inset 0 1px 0 rgba(255, 255, 255, .8);
  }
}
@keyframes referral-promo-sheen {
  0%, 56% { left: -35%; opacity: 0; }
  66% { opacity: .9; }
  100% { left: 125%; opacity: 0; }
}
@keyframes referral-promo-rays {
  to { transform: translateY(-50%) rotate(360deg); }
}
@keyframes referral-promo-glow {
  0%, 100% { opacity: .55; transform: translateY(-50%) scale(.94); }
  50% { opacity: 1; transform: translateY(-50%) scale(1.06); }
}
@keyframes referral-promo-sparkle {
  0%, 100% { opacity: .25; transform: rotate(45deg) scale(.65); }
  50% { opacity: 1; transform: rotate(45deg) scale(1.2); }
}
@keyframes referral-promo-megaphone-sway {
  0%, 100% { transform: rotate(-4deg) scale(1); }
  50% { transform: rotate(4deg) scale(1.04); }
}
@keyframes referral-promo-ping {
  0% { opacity: .8; transform: scale(.96); }
  75%, 100% { opacity: 0; transform: scale(1.38); }
}
@keyframes referral-promo-dot {
  0%, 100% { opacity: .65; transform: scale(.85); }
  50% { opacity: 1; transform: scale(1.15); }
}
@keyframes referral-promo-reward {
  0%, 100% { transform: scale(1); }
  50% { transform: scale(1.04); }
}
@keyframes referral-promo-cta {
  0%, 100% { box-shadow: 0 12px 26px rgba(7, 48, 40, .32), 0 0 0 4px rgba(255, 255, 255, .16), inset 0 1px 0 rgba(255, 255, 255, .2); }
  50% { box-shadow: 0 14px 30px rgba(7, 48, 40, .4), 0 0 0 7px rgba(255, 246, 178, .28), inset 0 1px 0 rgba(255, 255, 255, .22); }
}
@keyframes referral-promo-arrow {
  0%, 100% { transform: translateX(0); }
  50% { transform: translateX(4px); }
}
@media (max-width: 920px) {
  .referral-promo-card { align-items: stretch; flex-direction: column; gap: 18px; padding: 22px 24px; }
  .referral-promo-actions { width: 100%; justify-content: space-between; }
}
@media (max-width: 600px) {
  .referral-promo-card { padding: 20px 18px; border-radius: 18px; }
  .referral-promo-lead { align-items: flex-start; gap: 14px; }
  .referral-promo-megaphone { width: 62px; height: 62px; flex-basis: 62px; }
  .referral-promo-megaphone svg { width: 38px; height: 38px; }
  .referral-promo-copy h2 { font-size: 22px; }
  .referral-promo-copy p { display: none; }
  .referral-promo-actions { flex-wrap: wrap; }
  .referral-promo-balance,
  .referral-promo-primary { flex: 1 1 140px; }
  .referral-promo-primary { width: auto; }
  .referral-promo-spark-one { right: 14%; }
  .referral-promo-spark-two { display: none; }
}
@media (prefers-reduced-motion: reduce) {
  .referral-promo-card,
  .referral-promo-card::before,
  .referral-promo-sunburst,
  .referral-promo-glow,
  .referral-promo-spark,
  .referral-promo-megaphone,
  .referral-promo-megaphone-ping,
  .referral-promo-kicker-dot,
  .referral-promo-copy h2 strong,
  .referral-promo-card a.referral-promo-primary,
  .referral-promo-arrow { animation: none; }
  .referral-promo-card::before { opacity: 0; }
  .referral-promo-megaphone-ping { display: none; }
  .referral-promo-card a.referral-promo-primary { transition: none; }
  .referral-promo-card a.referral-promo-primary:hover { transform: none; }
  .referral-promo-arrow { transition: none; }
  .referral-promo-card a.referral-promo-primary:hover .referral-promo-arrow { transform: none; }
}
</style>
