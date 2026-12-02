<template>
  <a-form-item
    name="captchaCode"
    label="图形验证码"
    html-for="graphic-captcha-code"
    :rules="[{ required: true, len: 5, message: '请输入图片中的 5 位字符' }]"
  >
    <div class="captcha-row">
      <a-input
        id="graphic-captcha-code"
        v-model:value="code"
        size="large"
        :maxlength="5"
        placeholder="5 位字符"
        autocomplete="off"
        autocapitalize="characters"
        :spellcheck="false"
        :disabled="disabled || !challengeId"
      />
      <button
        class="captcha-refresh"
        type="button"
        aria-label="换一张图形验证码"
        :disabled="disabled || loading"
        @click="refresh"
      >
        <img v-if="image" :src="image" alt="图形验证码" width="148" height="44" />
        <span v-else>{{ loading ? '加载中…' : '重新加载' }}</span>
      </button>
    </div>
    <p v-if="failed" class="captcha-error" role="status">验证码加载失败，请点击重新加载</p>
  </a-form-item>
</template>

<script setup lang="ts">
import { onMounted, ref } from 'vue'
import { getCaptcha } from '@/api/userController'

defineProps<{ disabled: boolean }>()
const code = defineModel<string>('code', { required: true })
const challengeId = defineModel<string>('challengeId', { required: true })
const image = ref('')
const loading = ref(false)
const failed = ref(false)

const refresh = async () => {
  if (loading.value) return
  loading.value = true
  failed.value = false
  code.value = ''
  challengeId.value = ''
  image.value = ''
  try {
    const { data } = await getCaptcha()
    if (data.code === 0 && data.data) {
      challengeId.value = data.data.id
      image.value = data.data.image
    } else {
      failed.value = true
    }
  } catch {
    failed.value = true
  } finally {
    loading.value = false
  }
}

onMounted(refresh)
defineExpose({ refresh })
</script>

<style scoped>
.captcha-row { display: grid; grid-template-columns: minmax(0, 1fr) minmax(110px, 148px); align-items: center; gap: 8px; }
.captcha-refresh { height: 46px; padding: 0; overflow: hidden; cursor: pointer; border: 1px solid var(--line-soft); border-radius: var(--radius-md); background: var(--paper-warm); color: var(--ink-deep); }
.captcha-refresh:disabled { cursor: default; }
.captcha-refresh img { display: block; width: 100%; height: 100%; object-fit: contain; }
.captcha-error { margin: 4px 0 0; color: var(--ink-muted); }
</style>
