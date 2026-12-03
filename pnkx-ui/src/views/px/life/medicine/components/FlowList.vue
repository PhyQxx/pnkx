<template>
  <el-dialog :title="flowTitle" v-model="visible" width="760px" append-to-body destroy-on-close>
    <!-- 快捷记一笔（指定药品时展示） -->
    <div v-if="medicine" class="flow-quick">
      <el-form :inline="true" :model="flowForm" label-width="60px">
        <el-form-item label="类型">
          <el-select v-model="flowForm.type" style="width: 110px">
            <el-option label="购入" value="purchase"/>
            <el-option label="取用" value="use"/>
            <el-option label="报废" value="dispose"/>
            <el-option label="盘点校正" value="adjust"/>
          </el-select>
        </el-form-item>
        <el-form-item :label="flowForm.type === 'adjust' ? '校正到' : '数量'">
          <el-input-number v-model="flowForm.quantity" :min="0" :max="9999" style="width: 110px"/>
        </el-form-item>
        <el-form-item label="成员">
          <el-select v-model="flowForm.flowUserId" placeholder="谁用的" clearable style="width: 110px">
            <el-option v-for="m in memberOptions" :key="m.userId" :label="m.nickName" :value="Number(m.userId)"/>
          </el-select>
        </el-form-item>
        <el-form-item label="备注">
          <el-input v-model="flowForm.remark" placeholder="选填" style="width: 160px" maxlength="100"/>
        </el-form-item>
        <el-form-item>
          <el-button type="primary" :loading="flowLoading" @click="handleAddFlow">记一笔</el-button>
        </el-form-item>
      </el-form>
      <div class="flow-quick__tip">
        当前库存 <b>{{ medicine.currentStock }}</b>{{ medicine.unit || '' }}
        <template v-if="flowForm.type === 'adjust'">；校正填「校正后的目标库存」</template>
      </div>
    </div>

    <el-table v-loading="loading" :data="flowList" size="small" max-height="380">
      <el-table-column label="药品" min-width="140">
        <template #default="scope">{{ scope.row.medicineName || (medicine && medicine.name) }}</template>
      </el-table-column>
      <el-table-column label="类型" width="90" align="center">
        <template #default="scope">
          <el-tag :type="typeTag(scope.row.type)" size="small" effect="light">{{ typeLabel(scope.row.type) }}</el-tag>
        </template>
      </el-table-column>
      <el-table-column label="变动" width="90" align="center">
        <template #default="scope">
          <span :class="scope.row.quantity > 0 ? 'qty-in' : 'qty-out'">
            {{ scope.row.quantity > 0 ? '+' : '' }}{{ scope.row.quantity }}
          </span>
        </template>
      </el-table-column>
      <el-table-column label="成员" width="90" align="center" prop="flowUserName"/>
      <el-table-column label="发生时间" width="160" align="center">
        <template #default="scope">{{ parseTime(scope.row.flowTime) }}</template>
      </el-table-column>
      <el-table-column label="备注" min-width="120" prop="remark"/>
    </el-table>

    <pagination v-show="total > 0" :total="total" v-model:page="queryParams.pageNum"
                v-model:limit="queryParams.pageSize" :pager-count="5" layout="total, prev, pager, next"
                @pagination="getList"/>
  </el-dialog>
</template>

<script>
import { listMedicineFlow, addMedicineFlow, listMembers } from '@/api/px/life/medicine'

export default {
  name: 'MedicineFlowList',
  props: {
    modelValue: { type: Boolean, default: false },
    medicine: { type: Object, default: null }
  },
  emits: ['update:modelValue', 'stock-changed'],
  data() {
    return {
      loading: false,
      flowLoading: false,
      total: 0,
      flowList: [],
      memberOptions: [],
      flowForm: { type: 'use', quantity: 1, flowUserId: undefined, remark: '' },
      queryParams: { pageNum: 1, pageSize: 10, medicineId: undefined }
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
    flowTitle() {
      return this.medicine ? '库存流水 - ' + this.medicine.name : '库存流水'
    }
  },
  watch: {
    modelValue(value) {
      if (value) {
        this.queryParams = { pageNum: 1, pageSize: 10, medicineId: this.medicine ? this.medicine.id : undefined }
        this.getList()
        if (this.memberOptions.length === 0) {
          listMembers().then(res => {
            this.memberOptions = res.data || []
          })
        }
      }
    }
  },
  methods: {
    getList() {
      this.loading = true
      listMedicineFlow(this.queryParams).then(res => {
        this.flowList = res.rows
        this.total = res.total
        this.loading = false
      })
    },
    typeLabel(type) {
      return { purchase: '购入', use: '取用', dispose: '报废', adjust: '校正' }[type] || type
    },
    typeTag(type) {
      return { purchase: 'success', use: 'primary', dispose: 'danger', adjust: 'warning' }[type] || 'info'
    },
    handleAddFlow() {
      this.flowLoading = true
      addMedicineFlow({
        medicineId: this.medicine.id,
        type: this.flowForm.type,
        quantity: this.flowForm.quantity,
        flowUserId: this.flowForm.flowUserId,
        remark: this.flowForm.remark
      }).then(res => {
        this.flowLoading = false
        this.$modal.msgSuccess('已记录，当前库存 ' + res.data)
        this.$emit('stock-changed')
        this.getList()
      }).catch(() => {
        this.flowLoading = false
      })
    }
  }
}
</script>

<style scoped lang="scss">
.flow-quick {
  background: var(--el-fill-color-light);
  border-radius: 8px;
  padding: 10px 12px 6px;
  margin-bottom: 12px;

  &__tip {
    font-size: 12px;
    color: var(--el-text-color-secondary);
    padding-bottom: 6px;
  }
}

.qty-in {
  color: var(--el-color-success);
  font-weight: 600;
}

.qty-out {
  color: var(--el-color-danger);
  font-weight: 600;
}
</style>
