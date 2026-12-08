<template>
  <div class="app-container medicine-page">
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
        <el-input v-model="queryParams.keyword" placeholder="名称/条码/规格/备注" clearable style="width: 200px"
                  @keyup.enter="handleQuery"/>
      </el-form-item>
      <el-form-item label="分类">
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
      <el-form-item label="归属">
        <el-select v-model="queryParams.ownerUserId" placeholder="全部" clearable filterable allow-create
                   default-first-option style="width: 130px">
          <el-option v-for="m in memberOptions" :key="m.userId" :label="m.nickName" :value="String(m.userId)"/>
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
        <el-button type="primary" plain icon="Plus" @click="openForm()">新增药品</el-button>
      </el-col>
      <el-col :span="1.5">
        <el-button plain icon="EditPen" :disabled="!selection.length" @click="openBatchEdit">
          批量修改{{ selection.length ? '(' + selection.length + ')' : '' }}
        </el-button>
      </el-col>
      <el-col :span="1.5">
        <el-button plain icon="Calendar" @click="calendarOpen = true">效期日历</el-button>
      </el-col>
      <el-col :span="1.5">
        <el-button plain icon="List" @click="flowOpen = true">库存流水</el-button>
      </el-col>
    </el-row>

    <!-- 列表 -->
    <el-table ref="medicineTable" v-loading="loading" :data="medicineList" row-key="id" height="100%" class="medicine-table"
              @selection-change="handleSelectionChange">
      <el-table-column type="selection" width="42" reserve-selection/>
      <el-table-column label="药品" min-width="132">
        <template #default="scope">
          <div class="med-name">
            <span class="med-name__title">{{ scope.row.name }}</span>
            <span v-if="scope.row.barcode" class="med-name__barcode">{{ scope.row.barcode }}</span>
          </div>
        </template>
      </el-table-column>
      <el-table-column v-if="!isNarrow" label="分类" width="100" align="center">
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
      <el-table-column label="库存" width="112" align="center">
        <template #default="scope">
          <div class="stock-cell">
            <span class="stock-num"
                  :class="{ 'stock-num--low': isLowStock(scope.row) }">
              {{ scope.row.currentStock }}{{ scope.row.unit || '' }}
            </span>
            <span v-if="scope.row.lowStockThreshold > 0" class="stock-threshold">/ {{ scope.row.lowStockThreshold }}</span>
            <span v-if="isLowStock(scope.row)" class="status-pill status-pill--danger">低库存</span>
          </div>
        </template>
      </el-table-column>
      <el-table-column label="效期至" width="184" align="center" prop="expiryDate">
        <template #default="scope">
          <div class="expiry-cell">
            <span class="expiry-date">{{ parseTime(scope.row.expiryDate, '{y}-{m}-{d}') }}</span>
            <span class="status-pill" :class="'status-pill--' + expiryClass(scope.row)">
              {{ expiryStatusLabel(scope.row) }} · {{ expiryText(scope.row) }}
            </span>
          </div>
        </template>
      </el-table-column>
      <el-table-column v-if="!isNarrow" label="归属" width="90" align="center" prop="ownerUserName"/>
      <el-table-column v-if="!isNarrow" label="状态" width="80" align="center">
        <template #default="scope">
          <el-tag :type="scope.row.status === '0' ? 'success' : 'info'" size="small">
            {{ scope.row.status === '0' ? '在用' : '停用' }}
          </el-tag>
        </template>
      </el-table-column>
      <el-table-column label="操作" width="212" align="center">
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
          <p v-if="hasActiveFilters">当前筛选条件下暂无药品记录</p>
          <p v-else>家庭药箱暂无在用药品，点击“新增药品”开始记录</p>
          <el-button v-if="hasActiveFilters" size="small" @click="resetQuery">清空筛选</el-button>
          <el-button v-else size="small" type="primary" plain icon="Plus" @click="openForm()">新增药品</el-button>
        </div>
      </template>
    </el-table>

    <pagination v-show="total > 0" :total="total" v-model:page="queryParams.pageNum"
                v-model:limit="queryParams.pageSize" :auto-scroll="false"
                @pagination="handlePagination"/>

    <!-- 新增/编辑 -->
    <medicine-form ref="medicineFormRef" :member-options="memberOptions" @success="refreshAll"/>
    <!-- 批量修改 -->
    <batch-edit-dialog ref="batchEditRef" :member-options="memberOptions" @success="handleBatchSuccess"/>
    <!-- 流水 -->
    <flow-list v-model="flowOpen" :medicine="flowMedicine"/>
    <!-- 效期日历 -->
    <expiry-calendar v-model="calendarOpen" @open-form="openFormFromCalendar"/>
  </div>
</template>

<script>
import { listMedicine, medicineOverview, listMembers, delMedicine } from '@/api/px/life/medicine'
import { useNarrowScreen } from '@/composables/useNarrowScreen'
import MedicineForm from './components/MedicineForm.vue'
import BatchEditDialog from './components/BatchEditDialog.vue'
import FlowList from './components/FlowList.vue'
import ExpiryCalendar from './components/ExpiryCalendar.vue'

export default {
  name: 'Medicine',
  components: { MedicineForm, BatchEditDialog, FlowList, ExpiryCalendar },
  setup() {
    const { isNarrow } = useNarrowScreen(992)
    return { isNarrow }
  },
  data() {
    return {
      loading: false,
      loadError: '',
      total: 0,
      medicineList: [],
      selection: [],
      overview: {},
      memberOptions: [],
      categoryOptions: [],
      locationOptions: [],
      queryParams: {
        pageNum: 1,
        pageSize: 10,
        keyword: undefined,
        category: undefined,
        location: undefined,
        ownerUserId: undefined,
        status: undefined,
        expiryFlag: undefined
      },
      flowOpen: false,
      flowMedicine: null,
      calendarOpen: false
    }
  },
  computed: {
    overviewCards() {
      return [
        { key: 'totalCount', label: '在用品种', tone: 'info', flag: undefined },
        { key: 'expiring30Count', label: '30天内到期', tone: 'warning', flag: 'soon' },
        { key: 'expiredCount', label: '已过期', tone: 'danger', flag: 'expired' },
        { key: 'lowStockCount', label: '低库存', tone: 'muted', flag: 'low' }
      ]
    },
    hasActiveFilters() {
      const q = this.queryParams
      return Boolean(q.keyword || q.category || q.location || q.ownerUserId || q.status || q.expiryFlag)
    }
  },
  watch: {
    isNarrow() {
      this.$nextTick(() => {
        this.$refs.medicineTable?.doLayout?.()
      })
    }
  },
  created() {
    this.getDicts('px_medicine_category').then(res => {
      this.categoryOptions = res.data || []
    })
    this.getDicts('px_medicine_location').then(res => {
      this.locationOptions = res.data || []
    })
    this.getList()
    this.getOverview()
    this.getMembers()
  },
  methods: {
    dictLabel(options, value) {
      if (value === null || value === undefined || value === '') return ''
      const hit = options.find(item => String(item.dictValue) === String(value))
      return hit ? hit.dictLabel : ''
    },
    isLowStock(row) {
      return Number(row.lowStockThreshold) > 0 && Number(row.currentStock) <= Number(row.lowStockThreshold)
    },
    getList() {
      this.loading = true
      this.loadError = ''
      listMedicine(this.queryParams).then(res => {
        this.medicineList = res.rows || []
        this.total = res.total || 0
        this.$nextTick(() => {
          this.$refs.medicineTable?.doLayout?.()
        })
      }).catch(err => {
        this.loadError = (err && err.message) || '药品列表加载失败，请重试'
      }).finally(() => {
        this.loading = false
      })
    },
    getOverview() {
      medicineOverview().then(res => {
        this.overview = res.data || {}
      })
    },
    getMembers() {
      listMembers().then(res => {
        this.memberOptions = res.data || []
      })
    },
    refreshAll() {
      this.getList()
      this.getOverview()
    },
    handlePagination() {
      this.$refs.medicineTable?.setScrollTop(0)
      this.getList()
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
        ownerUserId: undefined,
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
      this.$refs.medicineFormRef.open(row)
    },
    handleSelectionChange(val) {
      this.selection = val
    },
    openBatchEdit() {
      this.$refs.batchEditRef.open(this.selection)
    },
    handleBatchSuccess() {
      this.refreshAll()
      this.$nextTick(() => {
        this.$refs.medicineTable.clearSelection()
      })
    },
    openFormFromCalendar(medicine) {
      this.calendarOpen = false
      this.openForm(medicine)
    },
    openFlow(row) {
      this.flowMedicine = row
      this.flowOpen = true
    },
    handleDelete(row) {
      this.$modal.confirm('确认删除「' + row.name + '」？').then(() => {
        return delMedicine(row.id)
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
.medicine-page {
  display: flex;
  flex: 1;
  flex-direction: column;
  min-height: 0;
  min-width: 0;
  overflow: hidden;

  > .overview-row,
  > .page-error,
  > .search-form,
  > .mb8,
  > .pagination-container {
    flex-shrink: 0;
  }

  > .medicine-table {
    flex: 1;
    min-height: 0;
    margin-bottom: 0;
  }

  > .pagination-container {
    display: flex;
    align-items: center;
    justify-content: flex-end;
    height: auto !important;
    min-height: 44px;
    padding: 6px 0 0 !important;

    :deep(.el-pagination) {
      position: static;
      flex-wrap: wrap;
      justify-content: flex-end;
      row-gap: 6px;
    }
  }
}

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

.med-name {
  &__title {
    display: block;
    font-weight: 500;
    color: var(--pnkx-text);
  }

  &__barcode {
    font-size: 12px;
    color: var(--pnkx-text-secondary);
    font-variant-numeric: tabular-nums;
  }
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

@media (max-width: 767.98px) {
  .medicine-page {
    padding: 12px;
  }

  .overview-row {
    margin-bottom: 8px;
    row-gap: 8px;
  }

  .overview-card {
    padding: 10px 12px;
  }

  .medicine-page > .search-form {
    display: grid;
    grid-template-columns: repeat(2, minmax(0, 1fr));
    gap: 8px 12px;
    margin-bottom: 8px;
    padding: 12px;

    :deep(.el-form-item) {
      display: flex;
      margin: 0;

      &:first-child,
      &:last-child {
        grid-column: 1 / -1;
      }
    }

    :deep(.el-form-item__label) {
      width: auto !important;
    }

    :deep(.el-form-item__content) {
      min-width: 0;
    }

    :deep(.el-input),
    :deep(.el-select) {
      max-width: 100%;
    }
  }

  .medicine-page > .mb8 {
    margin-bottom: 8px;
    row-gap: 8px;
  }
}
</style>
