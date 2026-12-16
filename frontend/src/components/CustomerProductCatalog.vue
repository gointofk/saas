<script setup lang="ts">
import { reactive } from 'vue'
import { quantityUnitPrice, type QuantityPriceBand } from '../lib/quantity-pricing'
import type { CustomerCategory, CustomerCoa, CustomerProduct, ReferralRewardSummary } from '../types/customer'
import WarehouseContacts from './WarehouseContacts.vue'
import CustomerReferralPromo from './CustomerReferralPromo.vue'

const props = defineProps<{
  categories: CustomerCategory[]
  activeCategory: number | null
  productSearch: string
  cartPending: boolean
  pendingCartProductIds: Set<number>
  cartQuantities: Record<number, number | null>
  visibleProducts: CustomerProduct[]
  t: (text: string) => string
  money: (value: unknown) => string
  referralRewardEnabled?: boolean
  referralRewardAmount?: number | string
  referralRewardSummary?: ReferralRewardSummary | null
}>()

const quantityDrafts = reactive<Record<number, number | ''>>({})

const emit = defineEmits<{
  'update:activeCategory': [categoryId: number | null]
  'update:productSearch': [search: string]
  'update-cart-quantity': [product: CustomerProduct, quantity: number]
  navigate: [page: string]
}>()

function productCoas(product: CustomerProduct): CustomerCoa[] {
  return product.coas || []
}

function cartQuantity(product: CustomerProduct): number {
  return props.cartQuantities[product.id] ?? 0
}

function selectedQuantity(product: CustomerProduct): number | null {
  const draft = quantityDrafts[product.id]
  if (draft === '') return null
  return typeof draft === 'number' ? draft : cartQuantity(product) || null
}

function quantityInputValue(product: CustomerProduct): number | '' {
  const draft = quantityDrafts[product.id]
  return (draft ?? cartQuantity(product)) || ''
}

function commitQuantity(product: CustomerProduct, quantity: number) {
  if (!Number.isInteger(quantity) || quantity < 0 || quantity > product.stock) return
  delete quantityDrafts[product.id]
  if (quantity !== cartQuantity(product)) emit('update-cart-quantity', product, quantity)
}

function updateQuantity(product: CustomerProduct, event: Event) {
  const input = event.target as HTMLInputElement
  if (input.value === '') {
    quantityDrafts[product.id] = ''
    return
  }
  const quantity = Number(input.value)
  if (Number.isInteger(quantity) && quantity > 0) quantityDrafts[product.id] = Math.min(quantity, product.stock)
}

function normalizeQuantity(product: CustomerProduct, event: Event) {
  const input = event.target as HTMLInputElement
  if (input.value === '') {
    delete quantityDrafts[product.id]
    return
  }
  const quantity = Number(input.value)
  if (Number.isInteger(quantity) && quantity >= 1) commitQuantity(product, Math.min(quantity, product.stock))
  else delete quantityDrafts[product.id]
}

function decreaseQuantity(product: CustomerProduct) {
  const quantity = selectedQuantity(product)
  if (quantity !== null && quantity > 0) commitQuantity(product, quantity - 1)
}

function increaseQuantity(product: CustomerProduct) {
  commitQuantity(product, (selectedQuantity(product) ?? 0) + 1)
}

function activePriceBand(product: CustomerProduct, band: QuantityPriceBand): boolean {
  const quantity = selectedQuantity(product)
  return quantity !== null && quantity >= band.minQuantity && (band.maxQuantity === null || quantity <= band.maxQuantity)
}

function unitPrice(product: CustomerProduct): number | string {
  return quantityUnitPrice(product.quantityPrices, selectedQuantity(product) ?? 1, product.price)
}

function subtotal(product: CustomerProduct): number | null {
  const quantity = selectedQuantity(product)
  return quantity === null ? null : Math.round(Number(unitPrice(product)) * 100) * quantity / 100
}
</script>

<template>
  <main class="catalog-section">
    <div class="catalog-layout">
    <div :class="['catalog-main', { 'has-referral': referralRewardEnabled }]">
    <section class="catalog-promise" :aria-label="t('Catalog information')">
      <div class="catalog-promise-copy">
        <p class="catalog-promise-eyebrow">
          <span class="catalog-promise-pulse" aria-hidden="true"></span>
          {{ t('Research-focused supply') }}
        </p>
        <h1>We are a peptide source factory, specializing in bulk peptide orders.</h1>
        <p>We take 100% responsibility for product quality, logistics transportation and customs‑clearance issues.</p>
        <ul class="catalog-promise-signals">
          <li>{{ t('COA by lot') }}</li>
          <li>{{ t('Bulk pricing') }}</li>
          <li>{{ t('Tracked delivery') }}</li>
        </ul>
      </div>
      <div class="catalog-promise-visual-frame" aria-hidden="true">
        <svg class="catalog-promise-visual biotech-helix" viewBox="0 0 320 220" fill="none" aria-hidden="true" focusable="false">
          <defs>
            <linearGradient id="biotech-strand-a" x1="72" y1="24" x2="248" y2="196" gradientUnits="userSpaceOnUse">
              <stop stop-color="#78c8ff" />
              <stop offset=".44" stop-color="#63f2d0" />
              <stop offset="1" stop-color="#b7ff6a" />
            </linearGradient>
            <linearGradient id="biotech-strand-b" x1="248" y1="24" x2="72" y2="196" gradientUnits="userSpaceOnUse">
              <stop stop-color="#b7ff6a" />
              <stop offset=".52" stop-color="#63f2d0" />
              <stop offset="1" stop-color="#78c8ff" />
            </linearGradient>
            <radialGradient id="biotech-node-glow">
              <stop stop-color="#d8fff1" />
              <stop offset=".34" stop-color="#b7ff6a" />
              <stop offset="1" stop-color="#63f2d0" stop-opacity="0" />
            </radialGradient>
          </defs>
          <ellipse class="biotech-helix-aura" cx="160" cy="112" rx="104" ry="98" />
          <ellipse class="biotech-helix-orbit" cx="160" cy="112" rx="126" ry="76" transform="rotate(-18 160 112)" />
          <ellipse class="biotech-helix-orbit biotech-helix-orbit-inner" cx="160" cy="112" rx="84" ry="112" transform="rotate(26 160 112)" />
          <g class="biotech-helix-rungs">
            <path d="M142 30 178 30M112 51 208 51M88 72 232 72M96 91 224 91M116 133 204 133M88 151 232 151M112 172 208 172M142 192 178 192" />
          </g>
          <path class="biotech-helix-strand biotech-helix-strand-a" d="M160 18C84 48 84 82 160 112c76 30 76 64 0 94" />
          <path class="biotech-helix-strand biotech-helix-strand-b" d="M160 18c76 30 76 64 0 94-76 30-76 64 0 94" />
          <g class="biotech-helix-nodes">
            <circle class="biotech-helix-node-accent" cx="160" cy="18" r="5" />
            <circle cx="142" cy="30" r="4" /><circle cx="178" cy="30" r="4" />
            <circle cx="112" cy="51" r="5" /><circle cx="208" cy="51" r="5" />
            <circle class="biotech-helix-node-accent" cx="88" cy="72" r="6" /><circle cx="232" cy="72" r="6" />
            <circle cx="96" cy="91" r="4" /><circle cx="224" cy="91" r="4" />
            <circle class="biotech-helix-node-core" cx="160" cy="112" r="9" />
            <circle cx="116" cy="133" r="4" /><circle cx="204" cy="133" r="4" />
            <circle class="biotech-helix-node-accent" cx="88" cy="151" r="6" /><circle cx="232" cy="151" r="6" />
            <circle cx="112" cy="172" r="5" /><circle cx="208" cy="172" r="5" />
            <circle cx="142" cy="192" r="4" /><circle cx="178" cy="192" r="4" />
          </g>
        </svg>
        <span class="biotech-visual-scan"></span>
      </div>
    </section>
    <CustomerReferralPromo
      v-if="referralRewardEnabled"
      :summary="referralRewardSummary || null"
      :reward-amount="referralRewardAmount ?? 10"
      :t="t"
      :money="money"
      @navigate="emit('navigate', $event)"
    />
    <WarehouseContacts class="catalog-warehouse-contacts" :t="t" />
    <section class="catalog-frame">
      <div class="catalog-filter-row">
        <div class="category-tabs" role="group" :aria-label="t('Categories')">
          <button type="button" :aria-pressed="activeCategory === null" :class="{ active: activeCategory === null }" @click="emit('update:activeCategory', null)">{{ t('All') }}</button>
          <button
            v-for="category in categories"
            :key="category.id"
            type="button"
            :aria-pressed="activeCategory === category.id"
            :class="{ active: activeCategory === category.id }"
            @click="emit('update:activeCategory', category.id)"
          >{{ category.name }}</button>
        </div>
      </div>

      <div class="product-list-header">
        <h2 class="product-list-title">{{ t('Products') }}</h2>
        <label class="search-bar">
          <span class="sr-only">{{ t('Search products') }}</span>
          <input autocomplete="off"
            :value="productSearch"
            type="search"
            :placeholder="t('Search products...')"
            @input="emit('update:productSearch', ($event.target as HTMLInputElement).value)"
          >
        </label>
      </div>

      <div class="product-grid">
        <article v-for="product in visibleProducts" :key="product.id" class="product-card" :class="{ prebuy: !product.stock }">
          <div class="stock-top">
            <span class="sku-badge">{{ product.sku }}</span>
            <span class="stock-count" :class="{ 'out-of-stock': !product.stock }">{{ product.stock ? `${product.stock} ${t('in stock')}` : t('Out of stock') }}</span>
          </div>
          <div class="product-main">
            <p class="product-family">{{ product.category }}</p>
            <h3 class="product-name">{{ product.name }}</h3>
            <p v-if="product.description" class="product-desc">{{ product.description }}</p>
            <div v-if="productCoas(product).length" class="product-coa-stack">
              <a
                v-for="coa in productCoas(product)"
                :key="coa.fileUuid"
                class="product-coa"
                :href="coa.publicUrl"
                target="_blank"
                rel="noopener noreferrer"
                :aria-label="`${t('View COA')}: ${product.category}, ${coa.name || product.name}, ${t('Lot')} ${coa.lot || '—'}${coa.testDate ? `, ${coa.testDate}` : ''}`"
              >
                <svg class="product-coa-icon" viewBox="0 0 20 20" fill="none" aria-hidden="true"><path d="M5 2.75h6.2L15 6.6v10.65H5z"/><path d="M11 2.75V7h4M7.5 10h5M7.5 13h5"/></svg>
                <span class="product-coa-copy" :title="`${t('View COA')} · ${product.category} · ${coa.name || product.name} · ${t('Lot')} ${coa.lot || '—'}${coa.testDate ? ` · ${coa.testDate}` : ''}`">{{ t('View COA') }} · {{ product.category }} · {{ coa.name || product.name }} · {{ t('Lot') }} {{ coa.lot || '—' }}{{ coa.testDate ? ` · ${coa.testDate}` : '' }}</span>
              </a>
            </div>
          </div>
          <div v-if="product.quantityPrices?.length" class="product-quantity-prices">
            <p>{{ t('Quantity pricing') }}</p>
            <div v-for="band in product.quantityPrices" :key="band.minQuantity" :class="{ active: activePriceBand(product, band) }" :aria-current="activePriceBand(product, band) ? 'true' : undefined"><span>{{ band.maxQuantity === null ? `${band.minQuantity}+` : `${band.minQuantity}–${band.maxQuantity}` }} {{ t('units') }}</span><strong>{{ money(band.unitPrice) }} <small>/ {{ t('unit') }}</small></strong></div>
          </div>
          <section class="product-purchase" :aria-label="`${product.name} ${t('purchase options')}`">
            <div class="product-current-price" aria-live="polite">
              <span>{{ t('Unit price') }}</span>
              <strong>{{ money(unitPrice(product)) }}</strong>
            </div>
            <div class="product-quantity-control">
              <label :for="`product-quantity-${product.id}`">{{ t('Quantity') }}</label>
              <div class="product-quantity-stepper">
                <button type="button" :disabled="!product.stock || cartPending || pendingCartProductIds.has(product.id) || selectedQuantity(product) === null" :aria-label="`${t('Decrease quantity')} ${product.name}`" @click="decreaseQuantity(product)">−</button>
                <input
                  :id="`product-quantity-${product.id}`"
                  :value="quantityInputValue(product)"
                  type="number"
                  min="1"
                  :max="product.stock"
                  step="1"
                  :disabled="!product.stock || cartPending || pendingCartProductIds.has(product.id)"
                  :aria-label="`${t('Quantity for')} ${product.name}`"
                  @input="updateQuantity(product, $event)"
                  @change="normalizeQuantity(product, $event)"
                >
                <button type="button" :disabled="!product.stock || cartPending || pendingCartProductIds.has(product.id) || (selectedQuantity(product) !== null && selectedQuantity(product)! >= product.stock)" :aria-label="`${t('Increase quantity')} ${product.name}`" @click="increaseQuantity(product)">+</button>
              </div>
            </div>
            <div class="product-cart-status" :class="{ active: selectedQuantity(product) !== null }" role="status" aria-live="polite">
              <svg class="cart-icon" viewBox="0 0 24 24" fill="none" aria-hidden="true"><path d="M4 5h2l1.5 10.5h10L20 8H7"/><circle cx="9.5" cy="19" r="1"/><circle cx="17" cy="19" r="1"/></svg>
              <span>{{ t('In cart') }}</span>
              <strong>{{ money(subtotal(product) ?? 0) }}</strong>
            </div>
          </section>
        </article>
        <div v-if="!visibleProducts.length" class="catalog-empty"><p>{{ t('No products match your search. Try another name or category.') }}</p></div>
      </div>
    </section>
    </div>
    </div>
  </main>
</template>

<style scoped>
.catalog-layout { display: grid; grid-template-columns: minmax(0, 1fr); gap: 26px; align-items: start; }
.catalog-main { min-width: 0; }
.catalog-main.has-referral .catalog-promise { margin-bottom: 20px; }
.catalog-promise-visual-frame { display: contents; }
.catalog-warehouse-contacts { margin: 22px 0; }
.product-quantity-prices { border-top: 1px solid var(--color-line); margin-top: 14px; padding-top: 10px; font-size: 13px; font-variant-numeric: tabular-nums; }
.product-quantity-prices p { margin: 0 0 8px; color: #667a72; }
.product-quantity-prices div { display: flex; justify-content: space-between; gap: 12px; margin: 6px 0; padding: 5px 7px; border-radius: 5px; }
.product-quantity-prices div.active { background: var(--color-soft); color: var(--color-primary); }
.product-quantity-prices strong { color: var(--color-primary); white-space: nowrap; }
.product-quantity-prices small { font-weight: normal; }
@media (max-width: 760px) {
  .catalog-main.has-referral .catalog-promise { margin-bottom: 16px; }
}
.product-purchase { margin-top: auto; padding-top: 16px; border-top: 1px solid var(--color-line); }
.product-current-price { display: flex; align-items: baseline; justify-content: space-between; gap: 12px; margin-bottom: 14px; font-variant-numeric: tabular-nums; }
.product-current-price span { color: var(--color-muted); font-size: 12px; }
.product-current-price strong { color: var(--color-primary); font-size: 23px; white-space: nowrap; }
.product-quantity-control { display: flex; align-items: center; justify-content: space-between; gap: 12px; }
.product-quantity-control > label { color: var(--color-ink); font-size: 13px; font-weight: 600; }
.product-quantity-stepper { display: flex; align-items: center; overflow: hidden; border: 1px solid var(--color-line-strong); border-radius: 8px; background: var(--color-surface); }
.product-quantity-stepper button { display: grid; width: 36px; height: 36px; place-items: center; border: 0; background: transparent; color: var(--color-primary); font-size: 19px; cursor: pointer; }
.product-quantity-stepper button:disabled { color: var(--color-muted); cursor: not-allowed; opacity: .5; }
.product-quantity-stepper input { width: 54px; height: 36px; padding: 0 2px; border: 0; border-right: 1px solid var(--color-line); border-left: 1px solid var(--color-line); border-radius: 0; background: transparent; color: var(--color-ink); font: inherit; font-size: 14px; font-variant-numeric: tabular-nums; text-align: center; }
.product-quantity-stepper input:focus { outline: 2px solid var(--color-primary); outline-offset: -2px; }
.product-quantity-stepper input::-webkit-inner-spin-button, .product-quantity-stepper input::-webkit-outer-spin-button { margin: 0; appearance: none; }
.product-cart-status { display: flex; min-height: 46px; align-items: center; gap: 9px; margin-top: 13px; padding: 8px 12px; border: 1px solid var(--color-line); border-radius: 9px; background: var(--color-soft); color: var(--color-muted); font-size: 13px; font-weight: 700; }
.product-cart-status.active { border-color: var(--color-primary); background: var(--color-primary); color: var(--color-surface); }
.product-cart-status .cart-icon { width: 20px; flex: 0 0 20px; fill: none; stroke: currentColor; stroke-linecap: round; stroke-linejoin: round; stroke-width: 1.5; }
.product-cart-status strong { margin-left: auto; font-size: 14px; font-variant-numeric: tabular-nums; white-space: nowrap; }
</style>
