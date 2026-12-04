<template>
  <el-dialog :title="flowTitle" v-model="visible" width="860px" append-to-body destroy-on-close>
    <!-- 快速记一笔（指定物品时展示） -->
    <div v-if="item" class="flow-quick">
      <el-form :inline="true" :model="flowForm" label-width="60px">
        <el-form-item label="类型">
          <el-select v-model="flowForm.type" style="width: 120px">
            <el-option label="购入" value="purchase"/>
            <el-option label="取用" value="use"/>
            <el-option label="丢弃" value="dispose"/>
            <el-option label="盘点校正" value="adjust"/>
          </el-select>
        </el-form-item>
        <el-form-item :label="flowForm.type === 'adjust' ? '校正到' : '数量'">
          <el-input-number v-model="flowForm.quantity" :min="0" :max="99999999" :precision="2" style="width: 150px"/>
        </el-form-item>
        <el-form-item label="备注">
          <el-input v-model="flowForm.remark" placeholder="选填" style="width: 200px" maxlength="100"/>
        </el-form-item>
        <el-form-item>
          <el-button type="primary" :loading="flowLoading" @click="handleAddFlow">记一笔</el-button>
        </el-form-item>
      </el-form>
      <div class="flow-quick__tip">
        当前库存 <b>{{ plainNumber(item.currentStock) }}</b>{{ item.unit || '' }}
        <template v-if="flowForm.type === 'adjust'">；校正填「清点后的实际库存」，系统按差额记流水</template>
        <template v-else-if="flowForm.type === 'use' || flowForm.type === 'dispose'">；取用 / 丢弃记为减少</template>
      </div>
    </div>

    <el-table v-loading="loading" :data="flowList" size="small" max-height="380">
      <el-table-column label="物品" min-width="140">
        <template #default="scope">{{ scope.row.itemName || (item && item.name) }}</template>
      </el-table-column>
      <el-table-column label="类型" width="90" align="center">
        <template #default="scope">
          <el-tag :type="typeTag(scope.row.type)" size="small" effect="light">{{ typeLabel(scope.row.type) }}</el-tag>
        </template>
      </el-table-column>
      <el-table-column label="变动" width="100" align="center">
        <template #default="scope">
          <span :class="scope.row.quantity > 0 ? 'qty-in' : 'qty-out'">
            {{ scope.row.quantity > 0 ? '+' : '' }}{{ plainNumber(scope.row.quantity) }}
          </span>
        </template>
      </el-table-column>
      <el-table-column label="来源" width="110" align="center">
        <template #default="scope">{{ sourceLabel(scope.row.sourceType) }}</template>
      </el-table-column>
      <el-table-column label="发生时间" width="160" align="center">
        <template #default="scope">{{ parseTime(scope.row.flowTime) }}</template>
      </el-table-column>
      <el-table-column label="备注" min-width="140" prop="remark" show-overflow-tooltip/>
    </el-table>

    <pagination v-show="total > 0" :total="total" v-model:page="queryParams.pageNum"
                v-model:limit="queryParams.pageSize" :pager-count="5" layout="total, prev, pager, next"
                @pagination="getList"/>
    <div class="flow-tip">流水是库存的唯一记录，不可删除；记错了用「盘点校正」改成实际数量。</div>
  </el-dialog>
</template>

<script>
import { listInventoryFlow, addInventoryFlow } from '@/api/px/life/inventory'
import { plainNumber } from '@/utils/decimal'

const TYPE_LABELS = { purchase: '购入', use: '取用', dispose: '丢弃', adjust: '校正' }
const SOURCE_LABELS = { manual: '手工', shopping_batch: '购物结算', ai: 'AI 助手' }

export default {
  name: 'InventoryFlowList',
  props: {
    modelValue: { type: Boolean, default: false },
    item: { type: Object, default: null }
  },
  emits: ['update:modelValue', 'stock-changed'],
  data() {
    return {
      loading: false,
      flowLoading: false,
      total: 0,
      flowList: [],
      flowForm: { type: 'use', quantity: 1, remark: '' },
      queryParams: { pageNum: 1, pageSize: 10, itemId: undefined }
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
      return this.item ? '库存流水 - ' + this.item.name : '库存流水'
    }
  },
  watch: {
    modelValue(value) {
      if (value) {
        this.queryParams = { pageNum: 1, pageSize: 10, itemId: this.item ? this.item.id : undefined }
        this.getList()
      }
    }
  },
  methods: {
    plainNumber,
    typeLabel(type) {
      return TYPE_LABELS[type] || type
    },
    typeTag(type) {
      return { purchase: 'success', use: 'primary', dispose: 'danger', adjust: 'warning' }[type] || 'info'
    },
    sourceLabel(source) {
      return SOURCE_LABELS[source] || source || '手工'
    },
    getList() {
      this.loading = true
      listInventoryFlow(this.queryParams).then(res => {
        this.flowList = res.rows
        this.total = res.total
        this.loading = false
      }).catch(() => {
        this.loading = false
      })
    },
    handleAddFlow() {
      if (!this.flowForm.quantity || this.flowForm.quantity <= 0) {
        this.$modal.msgWarning('数量必须大于 0')
        return
      }
      this.flowLoading = true
      addInventoryFlow({
        itemId: this.item.id,
        type: this.flowForm.type,
        quantity: this.flowForm.quantity,
        remark: this.flowForm.remark
      }).then(res => {
        this.flowLoading = false
        this.$modal.msgSuccess('已记录，当前库存 ' + plainNumber(res.data) + (this.item.unit || ''))
        this.flowForm.remark = ''
        this.$emit('stock-changed', res.data)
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

.flow-tip {
  margin-top: 10px;
  font-size: 12px;
  color: var(--el-text-color-secondary);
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
