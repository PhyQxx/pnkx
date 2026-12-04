<template>
  <el-dialog :title="form.id ? '编辑物品' : '新增物品'" v-model="visible" width="620px" append-to-body destroy-on-close>
    <el-form ref="formRef" :model="form" :rules="rules" label-width="90px">
      <el-row :gutter="12">
        <el-col :span="12">
          <el-form-item label="名称" prop="name">
            <el-input v-model="form.name" maxlength="100" placeholder="必填，如 牛奶"/>
          </el-form-item>
        </el-col>
        <el-col :span="12">
          <el-form-item label="单位" prop="unit">
            <el-input v-model="form.unit" maxlength="20" placeholder="盒/袋/瓶/个"/>
          </el-form-item>
        </el-col>
      </el-row>
      <el-row :gutter="12">
        <el-col :span="12">
          <el-form-item label="品类" prop="category">
            <el-select v-model="form.category" placeholder="选择或输入" clearable filterable allow-create
                       default-first-option style="width: 100%">
              <el-option v-for="item in categoryOptions" :key="item.dictValue" :label="item.dictLabel"
                         :value="item.dictValue"/>
            </el-select>
          </el-form-item>
        </el-col>
        <el-col :span="12">
          <el-form-item label="存放位置" prop="location">
            <el-select v-model="form.location" placeholder="选择或输入" clearable filterable allow-create
                       default-first-option style="width: 100%">
              <el-option v-for="item in locationOptions" :key="item.dictValue" :label="item.dictLabel"
                         :value="item.dictValue"/>
            </el-select>
          </el-form-item>
        </el-col>
      </el-row>
      <el-row :gutter="12">
        <el-col :span="12">
          <el-form-item label="保质期至" prop="expiryDate">
            <el-date-picker v-model="form.expiryDate" type="date" value-format="YYYY-MM-DD"
                            placeholder="可空，日用品不用填" style="width: 100%"/>
          </el-form-item>
        </el-col>
        <el-col :span="12">
          <el-form-item label="低库存阈值" prop="lowStockThreshold">
            <el-input-number v-model="form.lowStockThreshold" :min="0" :max="99999999" :precision="2"
                             style="width: 100%"/>
          </el-form-item>
        </el-col>
      </el-row>
      <el-row :gutter="12">
        <el-col :span="12">
          <el-form-item label="当前库存">
            <el-input-number v-if="!form.id" v-model="form.currentStock" :min="0" :max="99999999" :precision="2"
                             style="width: 100%"/>
            <el-input v-else :model-value="plainNumber(form.currentStock) + (form.unit || '')" disabled>
              <template #append>由流水驱动</template>
            </el-input>
          </el-form-item>
        </el-col>
        <el-col :span="12">
          <el-form-item label="状态">
            <el-radio-group v-model="form.status">
              <el-radio value="0">在用</el-radio>
              <el-radio value="1">停用</el-radio>
            </el-radio-group>
          </el-form-item>
        </el-col>
      </el-row>
      <el-form-item label="备注" prop="remark">
        <el-input v-model="form.remark" type="textarea" :rows="2" maxlength="500" placeholder="用途、存放说明等"/>
      </el-form-item>
    </el-form>
    <template #footer>
      <el-button @click="visible = false">取消</el-button>
      <el-button type="primary" :loading="submitLoading" @click="handleSubmit">保存</el-button>
    </template>
  </el-dialog>
</template>

<script>
import { addInventory, updateInventory } from '@/api/px/life/inventory'
import { plainNumber } from '@/utils/decimal'

export default {
  name: 'InventoryForm',
  emits: ['success'],
  data() {
    return {
      visible: false,
      submitLoading: false,
      categoryOptions: [],
      locationOptions: [],
      form: this.defaultForm(),
      rules: {
        name: [{ required: true, message: '物品名称不能为空', trigger: 'blur' }]
      }
    }
  },
  created() {
    this.getDicts('px_inventory_category').then(res => {
      this.categoryOptions = res.data || []
    })
    this.getDicts('px_inventory_location').then(res => {
      this.locationOptions = res.data || []
    })
  },
  methods: {
    plainNumber,
    defaultForm() {
      return {
        id: undefined,
        name: '',
        unit: '',
        category: undefined,
        location: undefined,
        expiryDate: undefined,
        // 新建时填的初始库存会自动记一条盘点流水
        currentStock: 0,
        lowStockThreshold: 0,
        remark: '',
        status: '0'
      }
    },
    open(row) {
      this.form = this.defaultForm()
      if (row) {
        this.form = {
          ...this.form,
          ...row,
          currentStock: Number(row.currentStock || 0),
          lowStockThreshold: Number(row.lowStockThreshold || 0)
        }
      }
      this.visible = true
    },
    handleSubmit() {
      this.$refs.formRef.validate(valid => {
        if (!valid) return
        this.submitLoading = true
        const payload = {
          id: this.form.id,
          name: this.form.name,
          unit: this.form.unit,
          category: this.form.category,
          location: this.form.location,
          expiryDate: this.form.expiryDate,
          lowStockThreshold: this.form.lowStockThreshold || 0,
          remark: this.form.remark,
          status: this.form.status
        }
        // 初始库存只在新建时提交；已有物品的库存只随流水变化
        if (!this.form.id) payload.currentStock = this.form.currentStock || 0
        const request = this.form.id ? updateInventory(payload) : addInventory(payload)
        request.then(() => {
          this.submitLoading = false
          this.visible = false
          this.$modal.msgSuccess('保存成功')
          this.$emit('success')
        }).catch(() => {
          this.submitLoading = false
        })
      })
    }
  }
}
</script>
