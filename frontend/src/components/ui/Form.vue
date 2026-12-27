<template>
  <form :class="formClasses" @submit.prevent="handleSubmit">
    <slot />
  </form>
</template>

<script setup>
import { provide, ref, computed } from 'vue'

const props = defineProps({
  model: {
    type: Object,
    default: () => ({})
  },
  rules: {
    type: Object,
    default: () => ({})
  },
  labelPosition: {
    type: String,
    default: 'right',
    validator: (value) => ['left', 'right', 'top'].includes(value)
  },
  labelWidth: {
    type: String,
    default: '100px'
  },
  size: {
    type: String,
    default: 'default',
    validator: (value) => ['large', 'default', 'small'].includes(value)
  },
  disabled: {
    type: Boolean,
    default: false
  }
})

const emit = defineEmits(['submit', 'validate'])

const formRef = ref(null)
const fields = ref([])

const formClasses = computed(() => {
  return [
    'custom-form',
    `form-label-${props.labelPosition}`,
    `form-size-${props.size}`,
    { 'form-disabled': props.disabled }
  ]
})

const addField = (field) => {
  fields.value.push(field)
}

const removeField = (field) => {
  const index = fields.value.indexOf(field)
  if (index > -1) {
    fields.value.splice(index, 1)
  }
}

const validate = async (callback) => {
  let valid = true
  let invalidFields = []
  
  for (const field of fields.value) {
    try {
      await field.validate('')
    } catch (error) {
      valid = false
      invalidFields.push({
        field: field.prop,
        message: error.message
      })
    }
  }
  
  if (callback) {
    callback(valid, invalidFields)
  }
  
  return valid ? Promise.resolve() : Promise.reject(invalidFields)
}

const validateField = (props, callback) => {
  const propArray = Array.isArray(props) ? props : [props]
  const fieldsToValidate = fields.value.filter(f => propArray.includes(f.prop))
  
  return Promise.all(
    fieldsToValidate.map(field => field.validate('').catch(err => err))
  ).then(results => {
    const valid = results.every(r => !(r instanceof Error))
    if (callback) callback(valid, results)
    return valid
  })
}

const resetFields = () => {
  fields.value.forEach(field => field.resetField())
}

const clearValidate = (props) => {
  const propArray = props ? (Array.isArray(props) ? props : [props]) : null
  fields.value
    .filter(f => !propArray || propArray.includes(f.prop))
    .forEach(field => field.clearValidate())
}

const handleSubmit = () => {
  validate((valid) => {
    emit('submit', valid, props.model)
  })
}

provide('form', {
  model: computed(() => props.model),
  rules: computed(() => props.rules),
  labelPosition: computed(() => props.labelPosition),
  labelWidth: computed(() => props.labelWidth),
  size: computed(() => props.size),
  disabled: computed(() => props.disabled),
  addField,
  removeField
})

defineExpose({
  validate,
  validateField,
  resetFields,
  clearValidate
})
</script>

<style scoped>
.custom-form {
  width: 100%;
}

/* Label position */
.form-label-top :deep(.form-item-label) {
  display: block;
  text-align: left;
  margin-bottom: 8px;
}

.form-label-left :deep(.form-item-label) {
  text-align: left;
}

.form-label-right :deep(.form-item-label) {
  text-align: right;
}

/* Size variants */
.form-size-large :deep(.form-item) {
  margin-bottom: 24px;
}

.form-size-default :deep(.form-item) {
  margin-bottom: 20px;
}

.form-size-small :deep(.form-item) {
  margin-bottom: 16px;
}
</style>