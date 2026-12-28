<template>
  <div class="custom-pagination">
    <button
      class="page-btn page-prev"
      :disabled="currentPage <= 1"
      @click="handlePrev"
    >
      <Icon name="arrow-left" :size="14" />
    </button>
    
    <template v-for="page in displayedPages" :key="page">
      <button
        v-if="page !== '...'"
        class="page-btn page-number"
        :class="{ 'is-active': page === currentPage }"
        @click="handlePageClick(page)"
      >
        {{ page }}
      </button>
      <span v-else class="page-ellipsis">...</span>
    </template>
    
    <button
      class="page-btn page-next"
      :disabled="currentPage >= totalPages"
      @click="handleNext"
    >
      <Icon name="arrow-right" :size="14" />
    </button>
    
    <div v-if="pageSizeOptions" class="page-size-select">
      <Select
        v-model="currentPageSize"
        :options="pageSizeOptions.map(size => ({ label: `${size}条/页`, value: size }))"
        size="small"
        style="width: 100px"
        @change="handleSizeChange"
      />
    </div>
    
    <div v-if="showTotal" class="page-total">
      共 {{ total }} 条
    </div>
    
    <div v-if="showJumper" class="page-jumper">
      <span>前往</span>
      <input
        v-model.number="jumperPage"
        type="number"
        min="1"
        :max="totalPages"
        class="jumper-input"
        @keyup.enter="handleJumper"
      />
      <span>页</span>
    </div>
  </div>
</template>

<script setup>
import { ref, computed, watch } from 'vue'
import Icon from './Icon.vue'
import Select from './Select.vue'

const props = defineProps({
  currentPage: {
    type: Number,
    default: 1
  },
  pageSize: {
    type: Number,
    default: 10
  },
  total: {
    type: Number,
    default: 0
  },
  pageCount: {
    type: Number,
    default: 7
  },
  pageSizeOptions: {
    type: Array,
    default: () => [10, 20, 50, 100]
  },
  showTotal: {
    type: Boolean,
    default: false
  },
  showJumper: {
    type: Boolean,
    default: false
  },
  disabled: {
    type: Boolean,
    default: false
  }
})

const emit = defineEmits(['update:currentPage', 'update:pageSize', 'current-change', 'size-change'])

const jumperPage = ref(props.currentPage)
const currentPageSize = ref(props.pageSize)

watch(() => props.currentPage, (val) => {
  jumperPage.value = val
})

const totalPages = computed(() => {
  return Math.ceil(props.total / currentPageSize.value) || 1
})

const displayedPages = computed(() => {
  const pages = []
  const half = Math.floor(props.pageCount / 2)
  let start = Math.max(1, props.currentPage - half)
  let end = Math.min(totalPages.value, start + props.pageCount - 1)
  
  if (end - start < props.pageCount - 1) {
    start = Math.max(1, end - props.pageCount + 1)
  }
  
  if (start > 1) {
    pages.push(1)
    if (start > 2) pages.push('...')
  }
  
  for (let i = start; i <= end; i++) {
    pages.push(i)
  }
  
  if (end < totalPages.value) {
    if (end < totalPages.value - 1) pages.push('...')
    pages.push(totalPages.value)
  }
  
  return pages
})

const handlePrev = () => {
  if (props.currentPage > 1 && !props.disabled) {
    const newPage = props.currentPage - 1
    emit('update:currentPage', newPage)
    emit('current-change', newPage)
  }
}

const handleNext = () => {
  if (props.currentPage < totalPages.value && !props.disabled) {
    const newPage = props.currentPage + 1
    emit('update:currentPage', newPage)
    emit('current-change', newPage)
  }
}

const handlePageClick = (page) => {
  if (page !== props.currentPage && !props.disabled) {
    emit('update:currentPage', page)
    emit('current-change', page)
  }
}

const handleSizeChange = (size) => {
  currentPageSize.value = size
  emit('update:pageSize', size)
  emit('size-change', size)
  
  const newTotalPages = Math.ceil(props.total / size)
  if (props.currentPage > newTotalPages) {
    emit('update:currentPage', 1)
    emit('current-change', 1)
  }
}

const handleJumper = () => {
  let page = Math.max(1, Math.min(jumperPage.value, totalPages.value))
  if (page !== props.currentPage && !props.disabled) {
    emit('update:currentPage', page)
    emit('current-change', page)
  }
}
</script>

<style scoped>
.custom-pagination {
  display: flex;
  align-items: center;
  gap: 8px;
  font-size: 14px;
  color: #606266;
}

.page-btn {
  display: inline-flex;
  align-items: center;
  justify-content: center;
  min-width: 32px;
  height: 32px;
  padding: 0 8px;
  background-color: #f4f4f5;
  border: 1px solid transparent;
  border-radius: 4px;
  color: #606266;
  font-size: 14px;
  cursor: pointer;
  transition: all 0.2s ease;
}

.page-btn:hover:not(:disabled) {
  background-color: #409eff;
  color: #fff;
}

.page-btn:disabled {
  opacity: 0.5;
  cursor: not-allowed;
}

.page-btn.is-active {
  background-color: #409eff;
  color: #fff;
}

.page-number {
  font-weight: 500;
}

.page-ellipsis {
  display: inline-flex;
  align-items: center;
  justify-content: center;
  min-width: 32px;
  height: 32px;
  color: #909399;
  user-select: none;
}

.page-size-select {
  margin-left: 16px;
}

.page-total {
  margin-left: 16px;
  color: #606266;
}

.page-jumper {
  display: flex;
  align-items: center;
  gap: 8px;
  margin-left: 16px;
}

.jumper-input {
  width: 50px;
  height: 32px;
  padding: 0 8px;
  border: 1px solid #dcdfe6;
  border-radius: 4px;
  text-align: center;
  outline: none;
  font-size: 14px;
}

.jumper-input:focus {
  border-color: #409eff;
}

.jumper-input::-webkit-inner-spin-button,
.jumper-input::-webkit-outer-spin-button {
  -webkit-appearance: none;
  margin: 0;
}
@media (max-width: 768px) {
  .page-btn,
  .page-ellipsis {
    min-width: 44px;
    height: 44px;
  }
  .jumper-input {
    height: 44px;
  }
  .custom-pagination {
    flex-wrap: wrap;
    justify-content: center;
  }
}
</style>