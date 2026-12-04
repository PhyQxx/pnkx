<template>
  <div class="app-container">
    <!-- 概览统计卡片 -->
    <el-row :gutter="12" class="overview-row">
      <el-col :span="6" v-for="card in overviewCards" :key="card.key">
        <div class="overview-card" :class="[card.tone, { active: queryParams.expiryFlag === card.flag }]"
             @click="handleOverviewClick(card.flag)">
          <div class="overview-card__value">{{ overview[card.key] || 0 }}</div>
          <div class="overview-card__label">{{ card.label }}</div>
        </div>
      </el-col>
    </el-row>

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
    <el-table v-loading="loading" :data="itemList">
      <el-table-column label="物品" min-width="200">
        <template #default="scope">
          <span class="item-name">{{ scope.row.name }}</span>
        </template>
      </el-table-column>
      <el-table-column label="品类" width="100" align="center">
        <template #default="scope">
          <el-tag v-if="scope.row.category" size="small" effect="light">
            {{ dictLabel(categoryOptions, scope.row.category) || scope.row.category }}
          </el-tag>
        </template>
      </el-table-column>
      <el-table-column label="存放位置" width="110" align="center">
        <template #default="scope">
          <el-tag v-if="scope.row.location" size="small" effect="plain" type="info">
            {{ dictLabel(locationOptions, scope.row.location) || scope.row.location }}
          </el-tag>
        </template>
      </el-table-column>
      <el-table-column label="库存" width="130" align="center">
        <template #default="scope">
          <span class="stock-num" :class="{ 'stock-num--low': isLowStock(scope.row) }">
            {{ plainNumber(scope.row.currentStock) }}{{ scope.row.unit || '' }}
          </span>
          <span v-if="Number(scope.row.lowStockThreshold) > 0" class="stock-threshold">
            / {{ plainNumber(scope.row.lowStockThreshold) }}
          </span>
        </template>
      </el-table-column>
      <el-table-column label="保质期至" width="190" align="center">
        <template #default="scope">
          <div v-if="scope.row.expiryDate" class="expiry-cell">
            <span class="expiry-dot" :class="expiryClass(scope.row)"></span>
            <span>{{ parseTime(scope.row.expiryDate, '{y}-{m}-{d}') }}</span>
            <span class="expiry-days" :class="expiryClass(scope.row)">{{ expiryText(scope.row) }}</span>
          </div>
          <span v-else class="no-expiry">长期</span>
        </template>
      </el-table-column>
      <el-table-column label="状态" width="80" align="center">
        <template #default="scope">
          <el-tag :type="scope.row.status === '0' ? 'success' : 'info'" size="small">
            {{ scope.row.status === '0' ? '在用' : '停用' }}
          </el-tag>
        </template>
      </el-table-column>
      <el-table-column label="操作" width="200" align="center">
        <template #default="scope">
          <el-button link type="primary" icon="Tickets" @click="openFlow(scope.row)">流水</el-button>
          <el-button link type="primary" icon="Edit" @click="openForm(scope.row)">编辑</el-button>
          <el-button link type="danger" icon="Delete" @click="handleDelete(scope.row)">删除</el-button>
        </template>
      </el-table-column>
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
import InventoryForm from './components/InventoryForm.vue'
import FlowList from './components/FlowList.vue'
import ExpiryCalendar from './components/ExpiryCalendar.vue'

export default {
  name: 'Inventory',
  components: { InventoryForm, FlowList, ExpiryCalendar },
  data() {
    return {
      loading: false,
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
      listInventory(this.queryParams).then(res => {
        this.itemList = res.rows
        this.total = res.total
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
.overview-row {
  margin-bottom: 12px;
}

.overview-card {
  cursor: pointer;
  border-radius: 8px;
  padding: 14px 18px;
  background: var(--el-fill-color-light);
  border: 1px solid var(--el-border-color-lighter);
  transition: all 0.2s;

  &:hover {
    transform: translateY(-2px);
  }

  &.active {
    border-color: var(--el-color-primary);
    background: var(--el-color-primary-light-9);
  }

  &__value {
    font-size: 26px;
    font-weight: 600;
    line-height: 1.2;
  }

  &__label {
    font-size: 13px;
    color: var(--el-text-color-secondary);
    margin-top: 4px;
  }

  &.warning .overview-card__value { color: var(--el-color-warning); }
  &.danger .overview-card__value { color: var(--el-color-danger); }
  &.info .overview-card__value { color: var(--el-color-primary); }
  &.muted .overview-card__value { color: var(--el-text-color-regular); }
}

.item-name {
  font-weight: 500;
}

.stock-num--low {
  color: var(--el-color-danger);
  font-weight: 600;
}

.stock-threshold {
  color: var(--el-text-color-secondary);
  font-size: 12px;
}

.no-expiry {
  color: var(--el-text-color-secondary);
}

.expiry-cell {
  display: inline-flex;
  align-items: center;
  gap: 6px;
}

.expiry-dot {
  width: 8px;
  height: 8px;
  border-radius: 50%;

  &.danger { background: var(--el-color-danger); }
  &.warning { background: var(--el-color-warning); }
  &.success { background: var(--el-color-success); }
}

.expiry-days {
  font-size: 12px;

  &.danger { color: var(--el-color-danger); }
  &.warning { color: var(--el-color-warning); }
  &.success { color: var(--el-color-success); }
}
</style>
