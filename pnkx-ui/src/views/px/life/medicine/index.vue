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
    <el-table ref="medicineTable" v-loading="loading" :data="medicineList" row-key="id"
              @selection-change="handleSelectionChange">
      <el-table-column type="selection" width="42" reserve-selection/>
      <el-table-column label="药品" min-width="220">
        <template #default="scope">
          <div class="med-name">
            <span class="med-name__title">{{ scope.row.name }}</span>
            <span v-if="scope.row.barcode" class="med-name__barcode">{{ scope.row.barcode }}</span>
          </div>
        </template>
      </el-table-column>
      <el-table-column label="分类" width="100" align="center">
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
      <el-table-column label="库存" width="120" align="center">
        <template #default="scope">
          <span class="stock-num"
                :class="{ 'stock-num--low': scope.row.lowStockThreshold > 0 && scope.row.currentStock <= scope.row.lowStockThreshold }">
            {{ scope.row.currentStock }}{{ scope.row.unit || '' }}
          </span>
          <span v-if="scope.row.lowStockThreshold > 0" class="stock-threshold">/ {{ scope.row.lowStockThreshold }}</span>
        </template>
      </el-table-column>
      <el-table-column label="效期至" width="180" align="center" prop="expiryDate">
        <template #default="scope">
          <div class="expiry-cell">
            <span class="expiry-dot" :class="expiryClass(scope.row)"></span>
            <span>{{ parseTime(scope.row.expiryDate, '{y}-{m}-{d}') }}</span>
            <span class="expiry-days" :class="expiryClass(scope.row)">{{ expiryText(scope.row) }}</span>
          </div>
        </template>
      </el-table-column>
      <el-table-column label="归属" width="90" align="center" prop="ownerUserName"/>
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
import MedicineForm from './components/MedicineForm.vue'
import BatchEditDialog from './components/BatchEditDialog.vue'
import FlowList from './components/FlowList.vue'
import ExpiryCalendar from './components/ExpiryCalendar.vue'

export default {
  name: 'Medicine',
  components: { MedicineForm, BatchEditDialog, FlowList, ExpiryCalendar },
  data() {
    return {
      loading: false,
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
    getList() {
      this.loading = true
      listMedicine(this.queryParams).then(res => {
        this.medicineList = res.rows
        this.total = res.total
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

.med-name {
  &__title {
    display: block;
    font-weight: 500;
  }

  &__barcode {
    font-size: 12px;
    color: var(--el-text-color-secondary);
  }
}

.stock-num--low {
  color: var(--el-color-danger);
  font-weight: 600;
}

.stock-threshold {
  color: var(--el-text-color-secondary);
  font-size: 12px;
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
