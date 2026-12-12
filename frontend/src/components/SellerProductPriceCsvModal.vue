<script setup lang="ts">
import { computed, onMounted, ref } from 'vue'
import { ApiRequestError, productPriceCsvApi, type ProductPriceCsvChange, type ProductPriceCsvCount, type ProductPriceCsvFilter, type ProductPriceCsvPreview } from '../lib/api'
import { useSellerTranslation } from '../lib/seller-locale'
import AppModal from './AppModal.vue'

const t = useSellerTranslation()
const props = defineProps<{ filter: ProductPriceCsvFilter }>()
const emit = defineEmits<{ close: []; imported: [] }>()

const count = ref<ProductPriceCsvCount | null>(null)
const countLoading = ref(true)
const countError = ref('')
const exporting = ref(false)
const file = ref<File | null>(null)
const previewing = ref(false)
const importing = ref(false)
const preview = ref<ProductPriceCsvPreview | null>(null)
const actionError = ref('')
const imported = ref(false)
const visibleChanges = computed(() => preview.value?.changes.slice(0, 200) || [])
const visibleIssues = computed(() => preview.value?.issues.slice(0, 200) || [])
const canExport = computed(() => Boolean(count.value && count.value.productCount > 0
  && count.value.productCount <= count.value.maxProducts && count.value.rowCount <= count.value.maxRows))
const canImport = computed(() => Boolean(preview.value?.valid && preview.value.changeCount > 0 && file.value && !importing.value))
const busy = computed(() => countLoading.value || exporting.value || previewing.value || importing.value)

function errorText(error: unknown) {
  return error instanceof Error ? error.message : '操作失败，请重试。'
}

async function loadCount() {
  countLoading.value = true
  countError.value = ''
  try {
    count.value = await productPriceCsvApi.count(props.filter)
  } catch (error) {
    countError.value = errorText(error)
    count.value = null
  } finally {
    countLoading.value = false
  }
}

async function downloadCsv() {
  if (!canExport.value || busy.value) return
  exporting.value = true
  actionError.value = ''
  try {
    const result = await productPriceCsvApi.export(props.filter)
    const url = URL.createObjectURL(result.blob)
    const link = document.createElement('a')
    link.href = url
    link.download = result.filename
    link.click()
    URL.revokeObjectURL(url)
  } catch (error) {
    actionError.value = errorText(error)
  } finally {
    exporting.value = false
  }
}

async function selectFile(event: Event) {
  const input = event.target as HTMLInputElement
  const selected = input.files?.[0] || null
  input.value = ''
  if (!selected || busy.value) return
  if (!selected.name.toLowerCase().endsWith('.csv')) {
    actionError.value = '请选择 .csv 文件。'
    return
  }
  file.value = selected
  preview.value = null
  imported.value = false
  actionError.value = ''
  await previewFile()
}

async function previewFile() {
  if (!file.value || previewing.value || importing.value) return
  previewing.value = true
  actionError.value = ''
  imported.value = false
  try {
    preview.value = await productPriceCsvApi.preview(file.value)
  } catch (error) {
    preview.value = null
    actionError.value = errorText(error)
  } finally {
    previewing.value = false
  }
}

async function confirmImport() {
  if (!canImport.value || !file.value) return
  importing.value = true
  actionError.value = ''
  try {
    const result = await productPriceCsvApi.import(file.value)
    imported.value = true
    preview.value = null
    file.value = null
    emit('imported')
    if (result.changedPrices === 0) actionError.value = 'CSV 中没有价格变化。'
  } catch (error) {
    if (error instanceof ApiRequestError && error.code === 'PRICE_CSV_CONFLICT') {
      actionError.value = '商品价格在导出后已变化，请重新导出当前价格后再修改。'
    } else {
      actionError.value = errorText(error)
    }
  } finally {
    importing.value = false
  }
}

function close() {
  if (!busy.value) emit('close')
}

function actionLabel(action: ProductPriceCsvChange['action']) {
  return ({ ADD: t('新增'), UPDATE: t('修改'), DELETE: t('删除') })[action]
}

function priceTypeLabel(change: ProductPriceCsvChange) {
  if (change.priceType === 'BASE') return t('基础价')
  const type = change.priceType === 'FIXED' ? t('固定价') : t('数量阶梯')
  return `${type} · ${change.tier}`
}

function rangeLabel(change: ProductPriceCsvChange) {
  if (change.priceType !== 'QUANTITY' || change.minQuantity == null) return '—'
  return change.maxQuantity == null
    ? `${change.minQuantity}+`
    : `${change.minQuantity}–${change.maxQuantity}`
}

onMounted(loadCount)
</script>

<template>
  <AppModal :label="t('批量改价 CSV')" content-class="seller-modal product-price-csv-modal" @close="close">
    <div class="panel-header">
      <div>
        <p class="eyebrow">{{ t('商品价格') }}</p>
        <h2 class="modal-title">{{ t('批量改价 CSV') }}</h2>
      </div>
      <button class="close-button" type="button" :aria-label="t('关闭')" :disabled="busy" @click="close">×</button>
    </div>

    <p class="muted product-price-csv-intro">
      {{ t('导出当前筛选下的正品价格，在 CSV 中修改 newPrice 后上传预览。留空表示不修改；删除价格点请填写 action=DELETE。') }}
    </p>
    <p class="product-price-csv-rule">
      {{ t('新增固定等级价：在 FIXED 行填写 newPrice；新增数量档：复制同 SKU 的任一价格行，改为 QUANTITY 并填写 tier、minQuantity 与 newPrice；删除价格点：填写 action=DELETE。') }}
    </p>

    <p v-if="countLoading" class="muted" role="status">{{ t('正在统计可导出的商品…') }}</p>
    <div v-else-if="countError" class="product-price-csv-error" role="alert">
      <span>{{ t(countError) }}</span>
      <button class="link-button" type="button" @click="loadCount">{{ t('重新统计') }}</button>
    </div>
    <template v-else-if="count">
      <div class="product-price-csv-summary">
        <div><span>{{ t('商品数') }}</span><strong>{{ count.productCount }}</strong></div>
        <div><span>{{ t('价格行数') }}</span><strong>{{ count.rowCount }}</strong></div>
        <div><span>{{ t('商品上限') }}</span><strong>{{ count.maxProducts }}</strong></div>
        <div><span>{{ t('行数上限') }}</span><strong>{{ count.maxRows }}</strong></div>
      </div>
      <p v-if="count.productCount === 0" class="muted">{{ t('当前筛选下没有可导出的正品。') }}</p>
      <p v-else-if="!canExport" class="field-error" role="alert">{{ t('当前筛选结果超过单批上限，请缩小筛选范围。') }}</p>
      <div class="product-price-csv-actions">
        <button class="btn" type="button" :disabled="!canExport || busy" :aria-busy="exporting" @click="downloadCsv">
          {{ exporting ? t('导出中…') : t('导出价格 CSV') }}
        </button>
        <small>{{ t('CSV 使用 UTF-8 BOM，可用 Excel 直接打开；保存时请选择“CSV UTF-8（逗号分隔）”。') }}</small>
      </div>
    </template>

    <section class="product-price-csv-upload">
      <div>
        <h3>{{ t('上传修改后的 CSV') }}</h3>
        <p>{{ t('上传后只会保存 newPrice 和 action 表达的价格变化，不会修改商品名称、SKU、库存或上下架状态。') }}</p>
      </div>
      <label class="btn btn-outline product-price-csv-file" :class="{ disabled: busy }">
        {{ previewing ? t('正在预览…') : t('选择 CSV 文件') }}
        <input type="file" accept=".csv,text/csv" :disabled="busy" @change="selectFile">
      </label>
      <small v-if="file">{{ file.name }}</small>
    </section>

    <div v-if="actionError" class="product-price-csv-error" role="alert">{{ t(actionError) }}</div>
    <p v-if="imported" class="product-price-csv-success" role="status">{{ t('价格 CSV 已导入，商品价格已更新。') }}</p>

    <template v-if="preview">
      <div class="product-price-csv-summary preview">
        <div><span>{{ t('商品数') }}</span><strong>{{ preview.productCount }}</strong></div>
        <div><span>{{ t('新增') }}</span><strong>{{ preview.added }}</strong></div>
        <div><span>{{ t('修改') }}</span><strong>{{ preview.updated }}</strong></div>
        <div><span>{{ t('删除') }}</span><strong>{{ preview.deleted }}</strong></div>
        <div><span>{{ t('未变化') }}</span><strong>{{ preview.unchanged }}</strong></div>
      </div>

      <div v-if="preview.issues.length" class="product-price-csv-issues">
        <div class="product-price-csv-changes-head">
          <h3>{{ t('需要修正') }}</h3>
          <small v-if="preview.issueCount > visibleIssues.length">
            {{ t('仅展示前 200 个问题，共 {0} 个问题。', [preview.issueCount]) }}
          </small>
        </div>
        <div class="table-wrap">
          <table class="admin-table product-price-csv-issue-table">
            <thead><tr><th>{{ t('行') }}</th><th>SKU</th><th>{{ t('字段') }}</th><th>{{ t('原因') }}</th></tr></thead>
            <tbody>
              <tr v-for="issue in visibleIssues" :key="`${issue.line}-${issue.field}-${issue.code}-${issue.productId}`">
                <td>{{ issue.line }}</td>
                <td>{{ issue.sku || '—' }}</td>
                <td>{{ issue.field }}</td>
                <td>{{ t(issue.message) }}</td>
              </tr>
            </tbody>
          </table>
        </div>
      </div>

      <div v-if="preview.changes.length" class="product-price-csv-changes">
        <div class="product-price-csv-changes-head">
          <h3>{{ t('价格变化预览') }}</h3>
          <small v-if="preview.changes.length > visibleChanges.length">
            {{ t('仅展示前 200 条，共 {0} 条变化。', [preview.changeCount]) }}
          </small>
        </div>
        <div class="table-wrap">
          <table class="admin-table">
            <thead><tr><th>{{ t('商品') }}</th><th>{{ t('价格类型') }}</th><th>{{ t('数量区间') }}</th><th>{{ t('原价') }}</th><th>{{ t('新价') }}</th><th>{{ t('操作') }}</th></tr></thead>
            <tbody>
              <tr v-for="change in visibleChanges" :key="`${change.productId}-${change.priceType}-${change.tier}-${change.minQuantity}-${change.action}`">
                <td><strong>{{ change.name }}</strong><small>{{ change.sku }}</small></td>
                <td>{{ priceTypeLabel(change) }}</td>
                <td>{{ rangeLabel(change) }}</td>
                <td>{{ change.beforePrice || '—' }}</td>
                <td>{{ change.afterPrice || '—' }}</td>
                <td><span :class="['status-badge', `price-csv-${change.action.toLowerCase()}`]">{{ actionLabel(change.action) }}</span></td>
              </tr>
            </tbody>
          </table>
        </div>
      </div>
      <p v-else-if="preview.valid" class="muted">{{ t('CSV 中没有价格变化。') }}</p>
    </template>

    <div class="modal-actions">
      <button class="modal-cancel" type="button" :disabled="importing" @click="close">{{ t('关闭') }}</button>
      <button class="modal-save" type="button" :disabled="!canImport" :aria-busy="importing" @click="confirmImport">
        {{ importing ? t('导入中…') : t('确认导入') }}
      </button>
    </div>
  </AppModal>
</template>

<style scoped>
.product-price-csv-intro { margin: 0 0 18px; line-height: 1.6; }
.product-price-csv-rule { margin: -6px 0 18px; padding: 10px 12px; border-left: 3px solid #1f5148; background: #f4f8f6; color: #41564f; font-size: 13px; line-height: 1.55; }
.product-price-csv-summary { display: grid; grid-template-columns: repeat(4, minmax(0, 1fr)); gap: 10px; margin: 16px 0; }
.product-price-csv-summary.preview { grid-template-columns: repeat(5, minmax(0, 1fr)); }
.product-price-csv-summary div { display: grid; gap: 4px; padding: 12px; border: 1px solid var(--color-line, #d8e1da); border-radius: 9px; background: #f8faf9; }
.product-price-csv-summary span { color: #667a72; font-size: 12px; }
.product-price-csv-summary strong { color: #20312d; font-size: 18px; }
.product-price-csv-actions { display: flex; align-items: center; gap: 12px; flex-wrap: wrap; margin-bottom: 20px; }
.product-price-csv-actions small { color: #667a72; }
.product-price-csv-upload { display: grid; gap: 10px; margin: 20px 0; padding: 18px; border: 1px dashed #b9c9c1; border-radius: 10px; }
.product-price-csv-upload h3 { margin: 0 0 6px; }
.product-price-csv-upload p { margin: 0; color: #667a72; font-size: 13px; line-height: 1.5; }
.product-price-csv-file { justify-self: start; }
.product-price-csv-file.disabled { opacity: .55; pointer-events: none; }
.product-price-csv-file input { position: absolute; width: 1px; height: 1px; opacity: 0; pointer-events: none; }
.product-price-csv-error { display: flex; align-items: center; justify-content: space-between; gap: 12px; margin: 14px 0; padding: 12px 14px; border: 1px solid #e5b8b8; border-radius: 9px; background: #fff5f5; color: #9c2f2f; }
.product-price-csv-success { margin: 14px 0; padding: 12px 14px; border: 1px solid #b8dfc7; border-radius: 9px; background: #f3fbf6; color: #1f6b45; }
.product-price-csv-issues, .product-price-csv-changes { margin: 18px 0; }
.product-price-csv-issues h3, .product-price-csv-changes h3 { margin: 0 0 10px; }
.product-price-csv-changes-head { display: flex; align-items: baseline; justify-content: space-between; gap: 12px; flex-wrap: wrap; }
.product-price-csv-changes-head small { color: #667a72; }
.product-price-csv-changes table, .product-price-csv-issues table { min-width: 720px; }
.product-price-csv-issue-table tbody td { color: #9c2f2f; }
.product-price-csv-changes td small { display: block; color: #667a72; }
.price-csv-add { background: #e8f5ee; color: #1f6b45; }
.price-csv-update { background: #eef4ff; color: #28549b; }
.price-csv-delete { background: #fff0f0; color: #9c2f2f; }
@media (max-width: 700px) {
  .product-price-csv-summary, .product-price-csv-summary.preview { grid-template-columns: repeat(2, minmax(0, 1fr)); }
}
</style>
