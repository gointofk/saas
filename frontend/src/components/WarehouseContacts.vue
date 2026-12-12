<script setup lang="ts">
import { telegramJoinUrl, whatsappConsultationUrl } from '../lib/customer-support'

defineProps<{
  t: (text: string) => string
}>()

const warehouseContacts = [
  { region: 'UK WAREHOUSE', name: 'KUL', whatsapp: null, telegram: '@GeneticElevationBioUK', telegramUrl: 'https://t.me/GeneticElevationBioUK' },
  { region: 'US WAREHOUSE', name: 'Reese', whatsapp: '+17138108704', telegram: '@BLACCWIDOWZ', telegramUrl: 'https://t.me/BLACCWIDOWZ' },
  { region: 'EU WAREHOUSE', name: 'George', whatsapp: '+31644165581', telegram: '@CIGGG7', telegramUrl: 'https://t.me/CIGGG7' },
].map(contact => ({
  ...contact,
  whatsappHref: whatsappConsultationUrl(contact.whatsapp),
  telegramHref: telegramJoinUrl(contact.telegramUrl),
}))
</script>

<template>
  <section class="warehouse-contacts" :aria-label="t('Warehouse contacts')">
    <div class="warehouse-heading">
      <p class="warehouse-eyebrow">{{ t('Warehouse contacts') }}</p>
      <h2>{{ t('Regional warehouses') }}</h2>
      <p class="warehouse-intro">{{ t('Contact the warehouse team closest to your destination for product, dispatch, and after-sales support.') }}</p>
      <p class="warehouse-note">{{ t('Warehouses operate independently and set their own pricing. Contact the warehouse manager for details.') }}</p>
    </div>
    <div class="warehouse-grid">
      <article v-for="contact in warehouseContacts" :key="contact.region" class="warehouse-card">
        <div class="warehouse-card-title">
          <div>
            <p>{{ contact.region }}</p>
            <span>{{ t('Warehouse') }}</span>
          </div>
          <strong>{{ contact.name }}</strong>
        </div>
        <dl>
          <div v-if="contact.whatsapp">
            <dt>WhatsApp</dt>
            <dd><a :href="contact.whatsappHref" target="_blank" rel="noopener noreferrer">{{ contact.whatsapp }}</a></dd>
          </div>
          <div>
            <dt>Telegram</dt>
            <dd><a :href="contact.telegramHref" target="_blank" rel="noopener noreferrer">{{ contact.telegram }}</a></dd>
          </div>
        </dl>
      </article>
    </div>
  </section>
</template>

<style scoped>
.warehouse-contacts {
  position: relative;
  overflow: hidden;
  padding: 42px;
  border: 1px solid var(--color-line);
  border-radius: 14px;
  background: var(--color-surface);
}

.warehouse-heading {
  max-width: 720px;
}

.warehouse-eyebrow {
  margin: 0;
  color: var(--color-accent);
  font-size: 11px;
  font-weight: 800;
  letter-spacing: .1em;
  text-transform: uppercase;
}

.warehouse-heading h2 {
  margin: 12px 0 16px;
  color: var(--color-ink);
  font-size: clamp(28px, 3vw, 40px);
  font-weight: 600;
  letter-spacing: -.035em;
  line-height: 1.08;
}

.warehouse-intro {
  margin: 0;
  color: var(--color-muted);
  font-size: 13px;
  line-height: 1.7;
}

.warehouse-note {
  margin: 14px 0 0;
  padding: 12px 14px;
  border-left: 3px solid var(--color-accent);
  background: var(--color-page);
  color: var(--color-ink);
  font-size: 13px;
  font-weight: 650;
  line-height: 1.7;
}

.warehouse-grid {
  display: grid;
  grid-template-columns: repeat(3, minmax(0, 1fr));
  gap: 12px;
  margin-top: 28px;
}

.warehouse-card {
  min-width: 0;
  padding: 20px;
  border: 1px solid var(--color-line);
  border-radius: 9px;
  background: var(--color-page);
}

.warehouse-card-title {
  display: flex;
  align-items: flex-start;
  justify-content: space-between;
  gap: 16px;
  padding-bottom: 16px;
  border-bottom: 1px solid var(--color-line);
}

.warehouse-card-title p {
  margin: 0;
  color: var(--color-accent);
  font-size: 11px;
  font-weight: 800;
  letter-spacing: .08em;
}

.warehouse-card-title span {
  display: block;
  margin-top: 4px;
  color: var(--color-muted);
  font-size: 11px;
}

.warehouse-card-title strong {
  color: var(--color-primary);
  font-size: 18px;
  font-weight: 750;
}

.warehouse-card dl {
  display: grid;
  gap: 10px;
  margin: 16px 0 0;
}

.warehouse-card dl > div {
  min-width: 0;
}

.warehouse-card dt {
  margin-bottom: 3px;
  color: var(--color-muted);
  font-size: 10px;
  font-weight: 700;
  letter-spacing: .05em;
  text-transform: uppercase;
}

.warehouse-card dd {
  margin: 0;
  color: var(--color-ink);
  font-size: 13px;
  overflow-wrap: anywhere;
}

.warehouse-card a {
  color: var(--color-primary);
  text-decoration: none;
}

.warehouse-card a:hover {
  color: var(--color-accent);
  text-decoration: underline;
  text-underline-offset: 3px;
}

.warehouse-card a:focus-visible {
  outline: 2px solid var(--color-accent);
  outline-offset: 3px;
}

@media (max-width: 720px) {
  .warehouse-contacts {
    padding: 28px 24px;
  }

  .warehouse-grid {
    grid-template-columns: minmax(0, 1fr);
  }
}
</style>
