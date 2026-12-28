<template>
  <Teleport to="body">
    <Transition name="preferences">
      <div v-if="open" class="preferences-overlay" @click.self="emit('close')">
        <section class="preferences-panel" role="dialog" aria-modal="true"
          aria-labelledby="preferences-title" @keydown.tab="keepDialogFocus" @keydown.esc.stop="emit('close')">
          <header class="preferences-head">
            <div>
              <h2 id="preferences-title">我的旅行偏好</h2>
              <p>选一选想看的风景，以及这趟旅行的预算和节奏。</p>
            </div>
            <button ref="closeButton" type="button" class="close" aria-label="关闭旅行偏好" @click="emit('close')">×</button>
          </header>
          <div class="preference-groups">
            <fieldset v-for="group in preferenceGroups" :key="group.key">
              <legend>{{ group.label }} <small v-if="group.multiple">最多选 3 项</small></legend>
              <div class="preference-chips">
                <button v-for="option in group.options" :key="optionValue(option)"
                  type="button" class="travel-chip" :aria-pressed="selected(group, option)"
                  :disabled="group.multiple && draft[group.key].length >= 3 && !selected(group, option)"
                  @click="draft = changePreference(draft, group.key, optionValue(option))">
                  {{ Array.isArray(option) ? option[1] : option }}
                </button>
              </div>
            </fieldset>
          </div>
          <footer class="preferences-actions">
            <button type="button" class="travel-text-action" @click="draft = normalizePreferences()">清空偏好</button>
            <button type="button" class="save" @click="save">保存并刷新推荐</button>
          </footer>
        </section>
      </div>
    </Transition>
  </Teleport>
</template>

<script setup>
/**
 * 编辑旅行偏好。open 控制显隐，close 在取消时触发，saved 携带已保存的偏好。
 * 草稿在每次打开时从当前账号或游客缓存重新读取。
 */
import { nextTick, ref, watch } from 'vue'
import { changePreference, normalizePreferences, preferenceGroups, readPreferences, savePreferences } from '@/utils/preferences'
import { keepDialogFocus } from '@/utils/dialogFocus'

const props = defineProps({ open: Boolean })
const emit = defineEmits(['close', 'saved'])
const draft = ref(normalizePreferences())
const closeButton = ref(null)
let returnFocus

const optionValue = option => Array.isArray(option) ? option[0] : option
const selected = (group, option) => group.multiple
  ? draft.value[group.key].includes(optionValue(option))
  : draft.value[group.key] === optionValue(option)

function save() {
  emit('saved', savePreferences(draft.value))
}

watch(() => props.open, async open => {
  if (open) {
    returnFocus = document.activeElement
    draft.value = readPreferences()
    await nextTick()
    closeButton.value?.focus()
  } else {
    returnFocus?.focus()
  }
})
</script>

<style scoped>
.preferences-overlay {
  position: fixed;
  inset: 0;
  z-index: var(--z-preferences-drawer, 2200);
  background: rgb(28 27 24 / 34%);
  display: flex;
  justify-content: flex-end;
  overscroll-behavior: contain;
}
.preferences-panel {
  width: min(100%, 420px);
  display: flex;
  flex-direction: column;
  background: var(--bg-page);
  box-shadow: var(--shadow-lg);
}
.preferences-head, .preferences-actions { display: flex; justify-content: space-between; align-items: flex-start; gap: 16px; padding: 22px 24px; }
.preferences-head { border-bottom: 1px solid var(--border-light); }
.preferences-head h2 { font-size: 24px; }
.preferences-head p { color: var(--text-secondary); margin-top: 4px; }
.close { display: inline-flex; align-items: center; justify-content: center; min-width: 44px; min-height: 44px; border: 0; background: transparent; cursor: pointer; font: inherit; font-size: 24px; color: var(--text-regular); line-height: 1; padding: 4px 6px; }
.preference-groups { flex: 1; overflow: auto; overscroll-behavior: contain; padding: 24px; }
fieldset { border: 0; min-width: 0; margin-bottom: 23px; }
legend { font-weight: 600; margin-bottom: 9px; }
legend small { color: var(--text-secondary); font-weight: 400; margin-left: 5px; }
.preference-chips { display: flex; flex-wrap: wrap; gap: 8px; }
.preferences-actions { align-items: center; border-top: 1px solid var(--border-light); padding-bottom: max(20px, env(safe-area-inset-bottom)); }
.save { min-height: 44px; min-width: 44px; border: 1px solid var(--brand-primary); border-radius: var(--radius-pill); background: var(--brand-primary); color: white; font: inherit; padding: 9px 16px; cursor: pointer; }
.preferences-enter-active, .preferences-leave-active { transition: opacity .22s ease; }
.preferences-enter-active .preferences-panel, .preferences-leave-active .preferences-panel { transition: transform .22s var(--ease-out); }
.preferences-enter-from, .preferences-leave-to { opacity: 0; }
.preferences-enter-from .preferences-panel, .preferences-leave-to .preferences-panel { transform: translateX(100%); }
@media (max-width: 680px) {
  .preferences-overlay { align-items: flex-end; }
  .preferences-panel { width: 100%; height: 85vh; height: 85dvh; border-radius: 14px 14px 0 0; }
  .preferences-enter-from .preferences-panel, .preferences-leave-to .preferences-panel { transform: translateY(100%); }
}
@media (prefers-reduced-motion: reduce) {
  .preferences-enter-active, .preferences-leave-active, .preferences-enter-active .preferences-panel, .preferences-leave-active .preferences-panel { transition: none; }
}
</style>
