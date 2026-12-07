<template>
  <div class="app-container inventory-page">
    <div class="pnkx-page-head">
      <div class="pnkx-page-head__main">
        <h2 class="pnkx-page-head__title">居家物资</h2>
        <span class="pnkx-page-head__desc">集中管理日用品与保质期，点击概览卡片快速筛选</span>
      </div>
    </div>

    <!-- 概览统计卡片 -->
    <el-row :gutter="12" class="overview-row">
      <el-col :xs="12" :sm="6" v-for="card in overviewCards" :key="card.key">
        <div
          class="overview-card"
          :class="[card.tone, { active: queryParams.expiryFlag === card.flag }]"
          role="button"
          tabindex="0"
          :aria-pressed="String(queryParams.expiryFlag === card.flag)"
          :data-kpi-flag="card.flag || 'all'"
          @click="handleOverviewClick(card.flag)"
          @keydown.enter.prevent="handleOverviewClick(card.flag)"
          @keydown.space.prevent="handleOverviewClick(card.flag)"
        >
          <div class="overview-card__value">{{ overview[card.key] || 0 }}</div>
          <div class="overview-card__label">{{ card.label }}</div>
        </div>
      </el-col>
    </el-row>

    <!-- 加载失败 -->
    <div v-if="loadError" class="page-error">
      <el-alert :title="loadError" type="error" :closable="false" show-icon>
        <template #default>
          <el-button size="small" type="primary" plain @click="refreshAll">重试</el-button>
        </template>
      </el-alert>
    </div>

    <!-- 搜索 -->
    <el-form :inline="true" :model="queryParams" class="search-form" label-width="70px">
      <el-form-item label="关键字">
        <el-input v-model="queryParams.keyword" placeholder="名称/备注" clearable style="width: 200px"
                  @keyup.enter="handleQuery"/>
      </el-form-item>
      <el-form-item label="品类">
        <el-select v-model="queryParams.category" placeholder="全部" clearable filterable allow-create
                   default-first-option style="width: 140px">
          <el-option v-for="item in categoryOptions" :key="item.dictValue" :label="item.dictLabel"
                     :value="item.dictValue"/>
        </el-select>
      </el-form-item>
      <el-form-item label="位置">
        <el-select v-model="queryParams.location" placeholder="全部" clearable filterable allow-create
                   default-first-option style="width: 140px">
          <el-option v-for="item in locationOptions" :key="item.dictValue" :label="item.dictLabel"
                     :value="item.dictValue"/>
        </el-select>
      </el-form-item>
      <el-form-item>
        <el-button type="primary" icon="Search" @click="handleQuery">搜索</el-button>
        <el-button icon="Refresh" @click="resetQuery">重置</el-button>
      </el-form-item>
    </el-form>

    <!-- 操作 -->
    <el-row :gutter="10" class="mb8">
      <el-col :span="1.5">
        <el-button type="primary" plain icon="Plus" @click="openForm()">新增物品</el-button>
      </el-col>
      <el-col :span="1.5">
        <el-button plain icon="Calendar" @click="calendarOpen = true">保质期日历</el-button>
      </el-col>
      <el-col :span="1.5">
        <el-button plain icon="List" @click="flowOpen = true; flowItem = null">库存流水</el-button>
      </el-col>
    </el-row>

    <!-- 列表 -->
    <el-table ref="inventoryTable" v-loading="loading" :data="itemList" row-key="id">
      <el-table-column label="物品" min-width="136">
        <template #default="scope">
          <span class="item-name">{{ scope.row.name }}</span>
        </template>
      </el-table-column>
      <el-table-column v-if="!isNarrow" label="品类" width="100" align="center">
        <template #default="scope">
          <el-tag v-if="scope.row.category" size="small" effect="light">
            {{ dictLabel(categoryOptions, scope.row.category) || scope.row.category }}
          </el-tag>
        </template>
      </el-table-column>
      <el-table-column v-if="!isNarrow" label="存放位置" width="110" align="center">
        <template #default="scope">
          <el-tag v-if="scope.row.location" size="small" effect="plain" type="info">
            {{ dictLabel(locationOptions, scope.row.location) || scope.row.location }}
          </el-tag>
        </template>
      </el-table-column>
      <el-table-column label="库存" width="116" align="center">
        <template #default="scope">
          <div class="stock-cell">
            <span class="stock-num" :class="{ 'stock-num--low': isLowStock(scope.row) }">
              {{ plainNumber(scope.row.currentStock) }}{{ scope.row.unit || '' }}
            </span>
            <span v-if="Number(scope.row.lowStockThreshold) > 0" class="stock-threshold">
              / {{ plainNumber(scope.row.lowStockThreshold) }}
            </span>
            <span v-if="isLowStock(scope.row)" class="status-pill status-pill--danger">低库存</span>
          </div>
        </template>
      </el-table-column>
      <el-table-column label="保质期至" width="184" align="center">
        <template #default="scope">
          <div v-if="scope.row.expiryDate" class="expiry-cell">
            <span class="expiry-date">{{ parseTime(scope.row.expiryDate, '{y}-{m}-{d}') }}</span>
            <span class="status-pill" :class="'status-pill--' + expiryClass(scope.row)">
              {{ expiryStatusLabel(scope.row) }} · {{ expiryText(scope.row) }}
            </span>
          </div>
          <span v-else class="status-pill status-pill--neutral">长期有效</span>
        </template>
      </el-table-column>
      <el-table-column v-if="!isNarrow" label="状态" width="80" align="center">
        <template #default="scope">
          <el-tag :type="scope.row.status === '0' ? 'success' : 'info'" size="small">
            {{ scope.row.status === '0' ? '在用' : '停用' }}
          </el-tag>
        </template>
      </el-table-column>
      <el-table-column label="操作" width="192" align="center">
        <template #default="scope">
          <div class="row-actions">
            <el-button link type="primary" icon="Tickets" @click="openFlow(scope.row)">流水</el-button>
            <el-button link type="primary" icon="Edit" @click="openForm(scope.row)">编辑</el-button>
            <el-button link type="danger" icon="Delete" @click="handleDelete(scope.row)">删除</el-button>
          </div>
        </template>
      </el-table-column>
      <template #empty>
        <div class="table-empty">
          <p v-if="hasActiveFilters">当前筛选条件下暂无物资记录</p>
          <p v-else>暂无在管物资，点击“新增物品”开始记录</p>
          <el-button v-if="hasActiveFilters" size="small" @click="resetQuery">清空筛选</el-button>
          <el-button v-else size="small" type="primary" plain icon="Plus" @click="openForm()">新增物品</el-button>
        </div>
      </template>
    </el-table>

    <pagination v-show="total > 0" :total="total" v-model:page="queryParams.pageNum"
                v-model:limit="queryParams.pageSize" @pagination="getList"/>

    <!-- 新增/编辑 -->
    <inventory-form ref="formRef" @success="refreshAll"/>
    <!-- 流水 -->
    <flow-list v-model="flowOpen" :item="flowItem"/>
    <!-- 保质期日历 -->
    <expiry-calendar v-model="calendarOpen" @open-form="openFormFromCalendar"/>
  </div>
</template>

<script>
import { listInventory, inventoryOverview, delInventory } from '@/api/px/life/inventory'
import { plainNumber } from '@/utils/decimal'
import { useNarrowScreen } from '@/composables/useNarrowScreen'
import InventoryForm from './components/InventoryForm.vue'
import FlowList from './components/FlowList.vue'
import ExpiryCalendar from './components/ExpiryCalendar.vue'

export default {
  name: 'Inventory',
  components: { InventoryForm, FlowList, ExpiryCalendar },
  setup() {
    const { isNarrow } = useNarrowScreen(992)
    return { isNarrow }
  },
  data() {
    return {
      loading: false,
      loadError: '',
      total: 0,
      itemList: [],
      overview: {},
      categoryOptions: [],
      locationOptions: [],
      queryParams: {
        pageNum: 1,
        pageSize: 10,
        keyword: undefined,
        category: undefined,
        location: undefined,
        status: undefined,
        expiryFlag: undefined
      },
      flowOpen: false,
      flowItem: null,
      calendarOpen: false
    }
  },
  computed: {
    overviewCards() {
      return [
        { key: 'totalCount', label: '在管物品', tone: 'info', flag: undefined },
        { key: 'expiring30Count', label: '30天内到期', tone: 'warning', flag: 'soon' },
        { key: 'expiredCount', label: '已过期', tone: 'danger', flag: 'expired' },
        { key: 'lowStockCount', label: '低库存', tone: 'muted', flag: 'low' }
      ]
    },
    hasActiveFilters() {
      const q = this.queryParams
      return Boolean(q.keyword || q.category || q.location || q.status || q.expiryFlag)
    }
  },
  watch: {
    isNarrow() {
      this.$nextTick(() => {
        this.$refs.inventoryTable?.doLayout?.()
      })
    }
  },
  created() {
    this.getDicts('px_inventory_category').then(res => {
      this.categoryOptions = res.data || []
    })
    this.getDicts('px_inventory_location').then(res => {
      this.locationOptions = res.data || []
    })
    this.getList()
    this.getOverview()
  },
  methods: {
    dictLabel(options, value) {
      if (value === null || value === undefined || value === '') return ''
      const hit = options.find(item => String(item.dictValue) === String(value))
      return hit ? hit.dictLabel : ''
    },
    plainNumber,
    isLowStock(row) {
      return Number(row.lowStockThreshold) > 0 && Number(row.currentStock) <= Number(row.lowStockThreshold)
    },
    getList() {
      this.loading = true
      this.loadError = ''
      listInventory(this.queryParams).then(res => {
        this.itemList = res.rows || []
        this.total = res.total || 0
        this.$nextTick(() => {
          this.$refs.inventoryTable?.doLayout?.()
        })
      }).catch(err => {
        this.loadError = (err && err.message) || '物资列表加载失败，请重试'
      }).finally(() => {
        this.loading = false
      })
    },
    getOverview() {
      inventoryOverview().then(res => {
        this.overview = res.data || {}
      })
    },
    refreshAll() {
      this.getList()
      this.getOverview()
    },
    handleOverviewClick(flag) {
      this.queryParams.expiryFlag = this.queryParams.expiryFlag === flag ? undefined : flag
      this.queryParams.pageNum = 1
      this.getList()
    },
    handleQuery() {
      this.queryParams.pageNum = 1
      this.getList()
    },
    resetQuery() {
      this.queryParams = {
        pageNum: 1,
        pageSize: 10,
        keyword: undefined,
        category: undefined,
        location: undefined,
        status: undefined,
        expiryFlag: undefined
      }
      this.getList()
    },
    expiryClass(row) {
      if (row.daysLeft < 0) return 'danger'
      if (row.daysLeft <= 30) return 'warning'
      return 'success'
    },
    expiryStatusLabel(row) {
      if (row.daysLeft < 0) return '已过期'
      if (row.daysLeft <= 30) return '临期关注'
      return '正常'
    },
    expiryText(row) {
      if (row.daysLeft < 0) return '过期' + (-row.daysLeft) + '天'
      if (row.daysLeft === 0) return '今天到期'
      return '剩' + row.daysLeft + '天'
    },
    openForm(row) {
      this.$refs.formRef.open(row)
    },
    openFormFromCalendar(item) {
      this.calendarOpen = false
      this.openForm(item)
    },
    openFlow(row) {
      this.flowItem = row
      this.flowOpen = true
    },
    handleDelete(row) {
      this.$modal.confirm('确认删除「' + row.name + '」？库存流水会保留。').then(() => {
        return delInventory(row.id)
      }).then(() => {
        this.refreshAll()
        this.$modal.msgSuccess('删除成功')
      }).catch(() => {
      })
    }
  }
}
</script>

<style scoped lang="scss">
.page-error {
  margin-bottom: 12px;
}

.overview-row {
  margin-bottom: 14px;
  row-gap: 12px;
}

.overview-card {
  cursor: pointer;
  border-radius: var(--pnkx-radius-lg, 12px);
  padding: 14px 18px;
  background: var(--pnkx-surface);
  border: 1px solid var(--pnkx-border);
  box-shadow: var(--pnkx-shadow-1);
  transition: border-color 0.2s, box-shadow 0.2s, transform 0.2s, background-color 0.2s;

  &:hover {
    transform: translateY(-1px);
    border-color: var(--pnkx-primary);
  }

  &:focus-visible {
    outline: 2px solid var(--pnkx-primary);
    outline-offset: 2px;
  }

  &.active {
    border-color: var(--pnkx-primary);
    background: var(--pnkx-primary-soft);
    box-shadow: 0 0 0 2px var(--pnkx-primary-soft);
  }

  &__value {
    font-size: 26px;
    font-weight: 700;
    line-height: 1.2;
    font-variant-numeric: tabular-nums;
  }

  &__label {
    font-size: 13px;
    color: var(--pnkx-text-secondary);
    margin-top: 4px;
  }

  &.warning .overview-card__value { color: var(--pnkx-warning); }
  &.danger .overview-card__value { color: var(--pnkx-danger); }
  &.info .overview-card__value { color: var(--pnkx-primary); }
  &.muted .overview-card__value { color: var(--pnkx-text); }
}

.item-name {
  font-weight: 500;
  color: var(--pnkx-text);
}

.stock-cell {
  display: inline-flex;
  align-items: center;
  justify-content: center;
  flex-wrap: wrap;
  gap: 4px;
  font-variant-numeric: tabular-nums;
}

.stock-num {
  color: var(--pnkx-text);
  font-weight: 500;
}

.stock-num--low {
  color: var(--pnkx-danger);
  font-weight: 700;
}

.stock-threshold {
  color: var(--pnkx-text-secondary);
  font-size: 12px;
}

.expiry-cell {
  display: inline-flex;
  flex-direction: column;
  align-items: center;
  gap: 4px;
}

.expiry-date {
  font-size: 13px;
  color: var(--pnkx-text);
  font-variant-numeric: tabular-nums;
}

.status-pill {
  display: inline-flex;
  align-items: center;
  padding: 2px 8px;
  border-radius: 999px;
  font-size: 12px;
  font-weight: 600;
  line-height: 1.4;
  white-space: nowrap;
  font-variant-numeric: tabular-nums;

  &--danger {
    background: var(--pnkx-danger-soft);
    color: var(--pnkx-danger);
  }

  &--warning {
    background: var(--pnkx-warning-soft);
    color: var(--pnkx-warning);
  }

  &--success {
    background: var(--pnkx-success-soft);
    color: var(--pnkx-success);
  }

  &--neutral {
    background: var(--pnkx-surface-muted);
    color: var(--pnkx-text-secondary);
  }
}

.row-actions {
  display: inline-flex;
  align-items: center;
  justify-content: center;
  gap: 6px;
  white-space: nowrap;

  :deep(.el-button + .el-button) {
    margin-left: 0;
  }

  :deep(.el-button) {
    padding: 4px 2px;
  }
}

.table-empty {
  padding: 28px 16px;
  color: var(--pnkx-text-secondary);
  display: flex;
  flex-direction: column;
  align-items: center;
  gap: 10px;

  p {
    margin: 0;
    font-size: 13px;
  }
}
</style>
