<template>
  <el-dialog title="保质期日历" v-model="visible" width="760px" append-to-body destroy-on-close>
    <el-calendar ref="calendarRef" v-model="calendarDate">
      <template #header>
        <span class="calendar-title">{{ currentMonthText }}</span>
        <el-button-group>
          <el-button size="small" @click="changeMonth(-1)">上月</el-button>
          <el-button size="small" @click="goToday">今天</el-button>
          <el-button size="small" @click="changeMonth(1)">下月</el-button>
        </el-button-group>
      </template>
      <template #date-cell="{ data }">
        <div class="cal-cell" :class="{ 'cal-cell--selected': data.isSelected }">
          <span class="cal-day">{{ data.day.split('-')[2] }}</span>
          <div v-if="itemByDate[data.day]" class="cal-items">
            <div v-for="item in itemByDate[data.day].slice(0, 2)" :key="item.id"
                 class="cal-item" :class="dayTone(item.daysLeft)" @click="handleItemClick(item)">
              {{ item.name }}
            </div>
            <span v-if="itemByDate[data.day].length > 2" class="cal-more">
              +{{ itemByDate[data.day].length - 2 }}
            </span>
          </div>
        </div>
      </template>
    </el-calendar>
    <div v-if="selectedDateItems.length" class="cal-detail">
      <div class="cal-detail__title">{{ selectedDayText }} 到期 · {{ selectedDateItems.length }} 项</div>
      <el-tag v-for="item in selectedDateItems" :key="item.id" class="cal-detail__tag"
              :type="dayTone(item.daysLeft) === 'danger' ? 'danger' : (dayTone(item.daysLeft) === 'warning' ? 'warning' : 'success')"
              effect="light" @click="handleItemClick(item)">
        {{ item.name }}（{{ plainNumber(item.currentStock) }}{{ item.unit || '' }}）
      </el-tag>
    </div>
    <div class="cal-tip">点击物品可直接编辑档案；到期日当天起归入红色标记</div>
  </el-dialog>
</template>

<script>
import { inventoryExpiryCalendar } from '@/api/px/life/inventory'
import { plainNumber } from '@/utils/decimal'

export default {
  name: 'InventoryExpiryCalendar',
  props: {
    modelValue: { type: Boolean, default: false }
  },
  emits: ['update:modelValue', 'open-form'],
  data() {
    return {
      calendarDate: new Date(),
      calendarMonth: '',
      items: []
    }
  },
  computed: {
    visible: {
      get() {
        return this.modelValue
      },
      set(value) {
        this.$emit('update:modelValue', value)
      }
    },
    itemByDate() {
      const map = {}
      for (const item of this.items) {
        const day = (item.expiryDate || '').slice(0, 10)
        if (!map[day]) map[day] = []
        map[day].push(item)
      }
      return map
    },
    plainNumber,
    currentMonthText() {
      return this.calendarMonth || ''
    },
    selectedDay() {
      const d = this.calendarDate
      return d ? this.formatDay(d) : ''
    },
    selectedDateItems() {
      return this.itemByDate[this.selectedDay] || []
    },
    selectedDayText() {
      return this.selectedDay
    }
  },
  watch: {
    modelValue(value) {
      if (value) {
        this.loadMonth(this.calendarDate)
      }
    }
  },
  methods: {
    formatDay(date) {
      const y = date.getFullYear()
      const m = String(date.getMonth() + 1).padStart(2, '0')
      const d = String(date.getDate()).padStart(2, '0')
      return `${y}-${m}-${d}`
    },
    loadMonth(date) {
      const y = date.getFullYear()
      const m = String(date.getMonth() + 1).padStart(2, '0')
      this.calendarMonth = `${y}年${m}月`
      inventoryExpiryCalendar(`${y}-${m}`).then(res => {
        this.items = res.data || []
      })
    },
    changeMonth(offset) {
      const next = new Date(this.calendarDate)
      next.setMonth(next.getMonth() + offset, 1)
      this.calendarDate = next
      this.loadMonth(next)
    },
    goToday() {
      this.calendarDate = new Date()
      this.loadMonth(this.calendarDate)
    },
    dayTone(daysLeft) {
      if (daysLeft < 0) return 'danger'
      if (daysLeft <= 30) return 'warning'
      return 'success'
    },
    handleItemClick(item) {
      this.$emit('open-form', item)
    }
  }
}
</script>

<style scoped lang="scss">
.calendar-title {
  font-weight: 600;
}

.cal-cell {
  height: 100%;
  display: flex;
  flex-direction: column;
  gap: 2px;
  padding: 2px;
}

.cal-day {
  font-size: 12px;
  color: var(--el-text-color-regular);
}

.cal-items {
  display: flex;
  flex-direction: column;
  gap: 2px;
  overflow: hidden;
}

.cal-item {
  font-size: 11px;
  line-height: 1.4;
  border-radius: 4px;
  padding: 0 4px;
  cursor: pointer;
  white-space: nowrap;
  overflow: hidden;
  text-overflow: ellipsis;

  &.danger {
    background: var(--el-color-danger-light-9);
    color: var(--el-color-danger);
  }

  &.warning {
    background: var(--el-color-warning-light-9);
    color: var(--el-color-warning);
  }

  &.success {
    background: var(--el-color-success-light-9);
    color: var(--el-color-success);
  }
}

.cal-more {
  font-size: 10px;
  color: var(--el-text-color-secondary);
}

.cal-detail {
  margin-top: 12px;
  padding: 10px 12px;
  background: var(--el-fill-color-light);
  border-radius: 8px;

  &__title {
    font-size: 13px;
    font-weight: 600;
    margin-bottom: 8px;
  }

  &__tag {
    margin-right: 8px;
    margin-bottom: 6px;
    cursor: pointer;
  }
}

.cal-tip {
  font-size: 12px;
  color: var(--el-text-color-secondary);
  margin-top: 8px;
}
</style>
