<template>
  <el-dialog title="批量修改药品" v-model="visible" width="1080px" append-to-body destroy-on-close>
    <div class="batch-tip">
      已选 {{ rows.length }} 条药品，可直接在表格中修改，保存时只提交有改动的行；库存由流水驱动，请到库存流水中调整
    </div>
    <el-table :data="rows" size="small" class="batch-table" max-height="500">
      <el-table-column label="药品" min-width="150" fixed="left">
        <template #default="scope">
          <div class="med-name">
            <span class="med-name__title">{{ scope.row.name }}</span>
            <span v-if="scope.row.barcode" class="med-name__barcode">{{ scope.row.barcode }}</span>
          </div>
        </template>
      </el-table-column>
      <el-table-column label="库存" width="64" align="center">
        <template #default="scope">
          <span>{{ scope.row.currentStock }}{{ scope.row.unit || '' }}</span>
        </template>
      </el-table-column>
      <el-table-column label="分类" width="110">
        <template #default="scope">
          <el-select v-model="scope.row.category" placeholder="选择或输入" clearable filterable allow-create
                     default-first-option>
            <el-option v-for="item in categoryOptions" :key="item.dictValue" :label="item.dictLabel"
                       :value="item.dictValue"/>
          </el-select>
        </template>
      </el-table-column>
      <el-table-column label="存放位置" width="110">
        <template #default="scope">
          <el-select v-model="scope.row.location" placeholder="选择或输入" clearable filterable allow-create
                     default-first-option>
            <el-option v-for="item in locationOptions" :key="item.dictValue" :label="item.dictLabel"
                       :value="item.dictValue"/>
          </el-select>
        </template>
      </el-table-column>
      <el-table-column label="归属" width="110">
        <template #default="scope">
          <el-select v-model="scope.row.ownerUserId" placeholder="全家共用" clearable filterable allow-create
                     default-first-option>
            <el-option v-for="m in memberOptions" :key="m.userId" :label="m.nickName" :value="String(m.userId)"/>
          </el-select>
        </template>
      </el-table-column>
      <el-table-column label="效期至" width="130">
        <template #default="scope">
          <el-date-picker v-model="scope.row.expiryDate" type="date" value-format="YYYY-MM-DD"
                          :clearable="false"/>
        </template>
      </el-table-column>
      <el-table-column label="单位" width="64">
        <template #default="scope">
          <el-input v-model="scope.row.unit" placeholder="盒"/>
        </template>
      </el-table-column>
      <el-table-column label="低库存阈值" width="100">
        <template #default="scope">
          <el-input-number v-model="scope.row.lowStockThreshold" :min="0" :max="9999" controls-position="right"
                           class="threshold-input"/>
        </template>
      </el-table-column>
      <el-table-column label="状态" width="84">
        <template #default="scope">
          <el-select v-model="scope.row.status">
            <el-option label="在用" value="0"/>
            <el-option label="停用" value="1"/>
          </el-select>
        </template>
      </el-table-column>
      <el-table-column label="备注" min-width="140">
        <template #default="scope">
          <el-input v-model="scope.row.remark" type="textarea" :rows="1" autosize placeholder="备注"/>
        </template>
      </el-table-column>
    </el-table>
    <template #footer>
      <el-button @click="visible = false">取消</el-button>
      <el-button type="primary" :loading="submitLoading" @click="handleSubmit">保存</el-button>
    </template>
  </el-dialog>
</template>

<script>
import { batchUpdateMedicine } from '@/api/px/life/medicine'

// 批量开放编辑的字段：库存由流水驱动，名称/条码/规格等每行不同，均不在列
const EDITABLE_FIELDS = ['category', 'location', 'ownerUserId', 'expiryDate', 'unit', 'lowStockThreshold', 'status', 'remark']

export default {
  name: 'BatchEditDialog',
  props: {
    memberOptions: { type: Array, default: () => [] }
  },
  emits: ['success'],
  data() {
    return {
      visible: false,
      submitLoading: false,
      rows: [],
      origin: [],
      categoryOptions: [],
      locationOptions: []
    }
  },
  created() {
    this.getDicts('px_medicine_category').then(res => {
      this.categoryOptions = res.data || []
    })
    this.getDicts('px_medicine_location').then(res => {
      this.locationOptions = res.data || []
    })
  },
  methods: {
    open(selectedRows) {
      this.rows = selectedRows.map(row => {
        const copy = { ...row }
        if (copy.expiryDate) copy.expiryDate = String(copy.expiryDate).slice(0, 10)
        return copy
      })
      this.origin = JSON.parse(JSON.stringify(this.rows))
      this.visible = true
    },
    normalize(value) {
      return value === undefined || value === null ? '' : String(value)
    },
    changedRows() {
      return this.rows.filter(row => {
        const before = this.origin.find(item => item.id === row.id)
        return EDITABLE_FIELDS.some(field => this.normalize(row[field]) !== this.normalize(before[field]))
      })
    },
    handleSubmit() {
      const changed = this.changedRows()
      if (!changed.length) {
        this.$modal.msgWarning('没有修改，无需保存')
        return
      }
      this.$modal.confirm('将更新 ' + changed.length + ' 条药品记录，是否继续？').then(() => {
        const payload = changed.map(row => {
          const before = this.origin.find(item => item.id === row.id)
          const item = { id: row.id }
          EDITABLE_FIELDS.forEach(field => {
            if (this.normalize(row[field]) !== this.normalize(before[field])) {
              item[field] = row[field]
            }
          })
          return item
        })
        this.submitLoading = true
        batchUpdateMedicine(payload).then(() => {
          this.submitLoading = false
          this.$modal.msgSuccess('批量修改成功')
          this.visible = false
          this.$emit('success')
        }).catch(() => {
          this.submitLoading = false
        })
      }).catch(() => {
      })
    }
  }
}
</script>

<style scoped lang="scss">
.batch-tip {
  font-size: 13px;
  color: var(--el-text-color-secondary);
  margin-bottom: 10px;
}

.batch-table {
  width: 100%;

  :deep(.el-input__inner),
  :deep(.el-textarea__inner) {
    text-align: left;
  }

  :deep(.el-select),
  :deep(.el-date-editor) {
    width: 100%;
  }
}

.threshold-input {
  width: 100%;
}

.med-name {
  &__title {
    display: block;
    font-weight: 500;
    white-space: nowrap;
    overflow: hidden;
    text-overflow: ellipsis;
  }

  &__barcode {
    font-size: 12px;
    color: var(--el-text-color-secondary);
    white-space: nowrap;
    overflow: hidden;
    text-overflow: ellipsis;
    display: block;
  }
}
</style>
