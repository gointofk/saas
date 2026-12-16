<script setup lang="ts">
import { computed } from 'vue'
import { telegramJoinUrl, whatsappConsultationUrl } from '../lib/customer-support'
import { storefrontBrand } from '../lib/storefront'
import WarehouseContacts from './WarehouseContacts.vue'

defineProps<{
  t: (text: string) => string
}>()

const emit = defineEmits<{
  navigate: [page: string]
}>()

const telegramHref = computed(() => telegramJoinUrl(storefrontBrand.telegramUrl))
const whatsappHref = computed(() => whatsappConsultationUrl(storefrontBrand.whatsappNumber))

const metrics = [
  { index: '01', title: 'Source-led', body: 'We coordinate product families and bulk requests through one accountable supply path.' },
  { index: '02', title: 'Lot-aware', body: 'COA records stay connected to the product and lot you review.' },
  { index: '03', title: 'Bulk-first', body: 'Quantity pricing and repeat-order planning are part of the catalog experience.' },
  { index: '04', title: 'Dispatch-ready', body: 'Packing, tracking, and delivery follow-through are coordinated in one place.' },
]

const focusItems = [
  { index: 'A', title: 'Source & selection', body: 'We organise the catalog around the product families research teams ask for most, with clear specifications and available stock.' },
  { index: 'B', title: 'Documentation', body: 'COA access is part of the buying path, so product and lot information can be reviewed before an order is confirmed.' },
  { index: 'C', title: 'Bulk coordination', body: 'Tiered quantity pricing, shipping terms, and repeat-order needs are handled together instead of as separate requests.' },
  { index: 'D', title: 'Delivery visibility', body: 'Orders, payment verification, tracking, and after-sales contact remain visible in the customer account.' },
]

const steps = [
  { index: '01', title: 'Share your requirements', body: 'Tell us the category, product, quantity, and destination.' },
  { index: '02', title: 'Review lot documentation', body: 'Confirm the relevant COA, batch details, and current availability.' },
  { index: '03', title: 'Confirm bulk terms', body: 'Align quantity pricing, shipping, and payment method before dispatch.' },
  { index: '04', title: 'Dispatch and follow-through', body: 'Keep packing, tracking, and after-sales coordination in one visible flow.' },
]

const researchCategories = [
  'Lipid-soluble formulations',
  'Other peptides',
  'Anti-aging & beauty',
  'Cognitive enhancement',
  'Growth hormone',
  'Repair & healing',
  'GLP-1 & weight',
]
</script>

<template>
  <main class="container customer-page-container about-page">
    <section class="about-hero">
      <div class="about-hero-copy">
        <p class="about-kicker">{{ t('About Us') }} · {{ t('Research-focused supply') }}</p>
        <h1>{{ t('A peptide sourcing partner built for bulk research orders.') }}</h1>
        <p class="about-lede">{{ t('We connect research teams with documented peptide materials, lot-level COAs, and coordinated dispatch, without turning sourcing into a black box.') }}</p>
        <div class="about-actions">
          <button type="button" class="about-primary" @click="emit('navigate', 'products')">{{ t('Browse catalog') }}</button>
          <a v-if="telegramHref" class="about-secondary" :href="telegramHref" target="_blank" rel="noopener noreferrer">{{ t('Join us on Telegram') }}</a>
          <a v-else-if="whatsappHref" class="about-secondary" :href="whatsappHref" target="_blank" rel="noopener noreferrer">{{ t('Chat with us on WhatsApp') }}</a>
        </div>
      </div>

      <div class="about-visual" aria-hidden="true">
        <svg class="about-visual-svg" viewBox="0 0 360 280" fill="none" focusable="false">
          <circle class="about-orbit" cx="180" cy="140" r="116" />
          <circle class="about-orbit about-orbit-inner" cx="180" cy="140" r="79" />
          <path class="about-visual-path" d="M58 178 116 104l66 43 45-77 60 48 23 80" />
          <path class="about-visual-branch" d="m116 104 15-47m51 90 8 62m37-139 58-18m-16 58 12 62m-126-68 5-45" />
          <circle class="about-node" cx="58" cy="178" r="9" />
          <circle class="about-node" cx="116" cy="104" r="13" />
          <circle class="about-node" cx="131" cy="57" r="7" />
          <circle class="about-node" cx="182" cy="147" r="11" />
          <circle class="about-node" cx="190" cy="209" r="8" />
          <circle class="about-node" cx="227" cy="70" r="14" />
          <circle class="about-node" cx="285" cy="52" r="8" />
          <circle class="about-node" cx="287" cy="118" r="12" />
          <circle class="about-node" cx="299" cy="180" r="7" />
          <circle class="about-node about-node-accent" cx="322" cy="198" r="10" />
        </svg>
      </div>
    </section>

    <section class="about-metrics" :aria-label="t('At a glance')">
      <article v-for="metric in metrics" :key="metric.index" class="about-metric">
        <span>{{ metric.index }}</span>
        <h2>{{ t(metric.title) }}</h2>
        <p>{{ t(metric.body) }}</p>
      </article>
    </section>

    <WarehouseContacts :t="t" />

    <section class="about-split">
      <div class="about-section-heading">
        <p class="about-eyebrow">{{ t('What we focus on') }}</p>
        <h2>{{ t('A sourcing partner, not a catalog.') }}</h2>
        <p>{{ t('We keep the path from request to delivery legible: what you are ordering, which lot supports it, and what happens next.') }}</p>
      </div>
      <div class="about-focus-list">
        <article v-for="item in focusItems" :key="item.index" class="about-focus-item">
          <span>{{ item.index }}</span>
          <div>
            <h3>{{ t(item.title) }}</h3>
            <p>{{ t(item.body) }}</p>
          </div>
        </article>
      </div>
    </section>

    <section class="about-workflow">
      <div class="about-workflow-heading">
        <p class="about-eyebrow">{{ t('How we work') }}</p>
        <h2>{{ t('One clear sequence from request to dispatch.') }}</h2>
      </div>
      <ol class="about-steps">
        <li v-for="step in steps" :key="step.index" class="about-step">
          <span>{{ step.index }}</span>
          <h3>{{ t(step.title) }}</h3>
          <p>{{ t(step.body) }}</p>
        </li>
      </ol>
    </section>

    <section class="about-categories">
      <div>
        <p class="about-eyebrow">{{ t('Research categories') }}</p>
        <h2>{{ t('Explore by product family') }}</h2>
      </div>
      <div class="about-category-grid">
        <button v-for="category in researchCategories" :key="category" type="button" class="about-category" @click="emit('navigate', 'products')">
          <span aria-hidden="true">+</span>{{ t(category) }}
        </button>
      </div>
    </section>

    <section class="about-quality">
      <div>
        <p class="about-eyebrow">{{ t('Documentation first') }}</p>
        <h2>{{ t('Documentation is part of the product.') }}</h2>
        <p>{{ t('All materials listed are supplied for laboratory research use only and are not for human or veterinary use, food, or drug applications.') }}</p>
      </div>
      <ul>
        <li>{{ t('COA by lot') }}</li>
        <li>{{ t('Batch details') }}</li>
        <li>{{ t('Bulk pricing') }}</li>
        <li>{{ t('Tracked delivery') }}</li>
      </ul>
    </section>

    <section class="about-cta">
      <div>
        <p class="about-eyebrow">{{ t('Ready to review the catalog?') }}</p>
        <h2>{{ t('Browse the current product families, quantities, and lot-linked COA records.') }}</h2>
      </div>
      <button type="button" class="about-primary" @click="emit('navigate', 'products')">{{ t('Browse catalog') }}</button>
    </section>
  </main>
</template>

<style scoped>
.about-page {
  display: grid;
  gap: 22px;
}

.about-hero,
.about-metrics,
.about-split,
.about-workflow,
.about-categories,
.about-quality,
.about-cta {
  position: relative;
  overflow: hidden;
  border: 1px solid var(--color-line);
  border-radius: 14px;
  background: var(--color-surface);
}

.about-hero {
  display: grid;
  grid-template-columns: minmax(0, 1.35fr) minmax(270px, .65fr);
  align-items: center;
  gap: 38px;
  padding: 52px;
}

.about-kicker,
.about-eyebrow {
  margin: 0;
  color: var(--color-accent);
  font-size: 11px;
  font-weight: 800;
  letter-spacing: .1em;
  text-transform: uppercase;
}

.about-kicker {
  margin-bottom: 18px;
}

.about-hero h1 {
  max-width: 760px;
  margin: 0;
  color: var(--color-ink);
  font-size: clamp(36px, 4.6vw, 60px);
  font-weight: 600;
  letter-spacing: -.045em;
  line-height: 1.02;
}

.about-lede {
  max-width: 720px;
  margin: 24px 0 0;
  color: var(--color-muted);
  font-size: 16px;
  line-height: 1.75;
}

.about-actions {
  display: flex;
  flex-wrap: wrap;
  gap: 11px;
  margin-top: 28px;
}

.about-primary,
.about-secondary {
  display: inline-flex;
  min-height: 44px;
  align-items: center;
  justify-content: center;
  padding: 0 18px;
  border: 1px solid var(--color-primary);
  border-radius: 7px;
  font: inherit;
  font-size: 12px;
  font-weight: 750;
  letter-spacing: .04em;
  text-decoration: none;
  text-transform: uppercase;
  cursor: pointer;
}

.about-primary {
  background: var(--color-primary);
  color: var(--color-surface);
}

.about-secondary {
  border-color: var(--color-line-strong);
  background: transparent;
  color: var(--color-primary);
}

.about-page .about-actions .about-primary:hover,
.about-page .about-actions .about-secondary:hover {
  border-color: var(--color-accent);
  background: var(--color-accent);
  color: var(--color-surface);
}

.about-visual {
  display: grid;
  min-height: 260px;
  place-items: center;
}

.about-visual-svg {
  width: min(100%, 360px);
  overflow: visible;
}

.about-orbit {
  stroke: var(--color-line);
  stroke-width: 1;
}

.about-orbit-inner {
  stroke-dasharray: 3 8;
}

.about-visual-path,
.about-visual-branch {
  stroke: var(--color-primary);
  stroke-linecap: round;
  stroke-width: 1.2;
}

.about-visual-branch {
  stroke: var(--color-line-strong);
  stroke-dasharray: 4 7;
}

.about-node {
  fill: var(--color-surface);
  stroke: var(--color-primary);
  stroke-width: 1.3;
}

.about-node-accent {
  fill: var(--color-accent);
  stroke: var(--color-accent);
}

.about-metrics {
  display: grid;
  grid-template-columns: repeat(4, minmax(0, 1fr));
  padding: 0;
}

.about-metric {
  min-width: 0;
  padding: 24px;
  border-right: 1px solid var(--color-line);
}

.about-metric:last-child {
  border-right: 0;
}

.about-metric > span,
.about-focus-item > span,
.about-step > span {
  color: var(--color-accent);
  font-family: ui-monospace, SFMono-Regular, Menlo, monospace;
  font-size: 10px;
  font-weight: 700;
  letter-spacing: .08em;
}

.about-metric h2,
.about-focus-item h3,
.about-step h3 {
  margin: 12px 0 8px;
  color: var(--color-ink);
  font-size: 16px;
  font-weight: 700;
}

.about-metric p,
.about-focus-item p,
.about-step p,
.about-section-heading > p:last-child,
.about-quality p {
  margin: 0;
  color: var(--color-muted);
  font-size: 13px;
  line-height: 1.7;
}

.about-split {
  display: grid;
  grid-template-columns: minmax(240px, .78fr) minmax(0, 1.22fr);
  gap: 40px;
  padding: 42px;
}

.about-section-heading h2,
.about-workflow h2,
.about-categories h2,
.about-quality h2,
.about-cta h2 {
  margin: 12px 0 16px;
  color: var(--color-ink);
  font-size: clamp(28px, 3vw, 40px);
  font-weight: 600;
  letter-spacing: -.035em;
  line-height: 1.08;
}

.about-focus-list {
  display: grid;
  gap: 0;
}

.about-focus-item {
  display: grid;
  grid-template-columns: 26px minmax(0, 1fr);
  gap: 14px;
  padding: 20px 0;
  border-top: 1px solid var(--color-line);
}

.about-focus-item:first-child {
  padding-top: 0;
  border-top: 0;
}

.about-focus-item:last-child {
  padding-bottom: 0;
}

.about-focus-item h3 {
  margin-top: 0;
}

.about-workflow,
.about-categories,
.about-quality,
.about-cta {
  padding: 42px;
}

.about-steps {
  display: grid;
  grid-template-columns: repeat(4, minmax(0, 1fr));
  gap: 12px;
  margin: 28px 0 0;
  padding: 0;
  list-style: none;
}

.about-step {
  min-height: 170px;
  padding: 20px;
  border: 1px solid var(--color-line);
  border-radius: 9px;
  background: var(--color-page);
}

.about-step h3 {
  margin-top: 22px;
}

.about-categories {
  display: grid;
  grid-template-columns: minmax(220px, .55fr) minmax(0, 1.45fr);
  align-items: start;
  gap: 34px;
}

.about-category-grid {
  display: grid;
  grid-template-columns: repeat(2, minmax(0, 1fr));
  gap: 9px;
}

.about-category {
  display: flex;
  min-height: 50px;
  align-items: center;
  gap: 12px;
  padding: 0 15px;
  border: 1px solid var(--color-line);
  border-radius: 7px;
  background: transparent;
  color: var(--color-ink);
  font: inherit;
  font-size: 12px;
  font-weight: 650;
  text-align: left;
  cursor: pointer;
}

.about-category span {
  color: var(--color-accent);
  font-family: ui-monospace, SFMono-Regular, Menlo, monospace;
  font-size: 16px;
  line-height: 1;
}

.about-category:hover {
  border-color: var(--color-primary);
  color: var(--color-primary);
}

.about-quality {
  display: grid;
  grid-template-columns: minmax(0, 1.25fr) minmax(240px, .75fr);
  align-items: center;
  gap: 32px;
}

.about-quality ul {
  display: grid;
  grid-template-columns: repeat(2, minmax(0, 1fr));
  gap: 9px;
  margin: 0;
  padding: 0;
  list-style: none;
}

.about-quality li {
  padding: 14px;
  border: 1px solid var(--color-line);
  border-radius: 7px;
  color: var(--color-primary);
  font-family: ui-monospace, SFMono-Regular, Menlo, monospace;
  font-size: 10px;
  letter-spacing: .05em;
  text-align: center;
  text-transform: uppercase;
}

.about-cta {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 30px;
}

.about-cta > div {
  max-width: 760px;
}

.about-cta h2 {
  margin-bottom: 0;
}

@media (max-width: 980px) {
  .about-hero {
    grid-template-columns: minmax(0, 1fr) 240px;
    gap: 24px;
    padding: 38px;
  }

  .about-metrics {
    grid-template-columns: repeat(2, minmax(0, 1fr));
  }

  .about-metric:nth-child(2) {
    border-right: 0;
  }

  .about-metric:nth-child(-n + 2) {
    border-bottom: 1px solid var(--color-line);
  }

  .about-steps {
    grid-template-columns: repeat(2, minmax(0, 1fr));
  }

  .about-split,
  .about-categories,
  .about-quality {
    grid-template-columns: minmax(0, 1fr);
    gap: 24px;
  }
}

@media (max-width: 720px) {
  .about-hero {
    grid-template-columns: minmax(0, 1fr);
    padding: 30px 24px;
  }

  .about-visual {
    display: none;
  }

  .about-hero h1 {
    font-size: clamp(32px, 10vw, 46px);
  }

  .about-metrics {
    grid-template-columns: minmax(0, 1fr);
  }

  .about-metric,
  .about-metric:nth-child(2) {
    border-right: 0;
    border-bottom: 1px solid var(--color-line);
  }

  .about-metric:last-child {
    border-bottom: 0;
  }

  .about-split,
  .about-workflow,
  .about-categories,
  .about-quality,
  .about-cta {
    padding: 28px 24px;
  }

  .about-steps,
  .about-category-grid,
  .about-quality ul {
    grid-template-columns: minmax(0, 1fr);
  }

  .about-cta {
    align-items: stretch;
    flex-direction: column;
  }
}
</style>
