<template>
  <el-dialog :title="form.id ? '编辑药品' : '新增药品'" v-model="visible" width="620px" append-to-body destroy-on-close>
    <el-form ref="formRef" :model="form" :rules="rules" label-width="90px">
      <el-row :gutter="12">
        <el-col :span="12">
          <el-form-item label="药品名称" prop="name">
            <el-input v-model="form.name" placeholder="必填"/>
          </el-form-item>
        </el-col>
        <el-col :span="12">
          <el-form-item label="效期至" prop="expiryDate">
            <el-date-picker v-model="form.expiryDate" type="date" value-format="YYYY-MM-DD"
                            placeholder="必填" style="width: 100%"/>
          </el-form-item>
        </el-col>
      </el-row>
      <el-form-item label="条码" prop="barcode">
        <el-input v-model="form.barcode" placeholder="扫药盒条码或手动输入" clearable class="barcode-input">
          <template #append>
            <el-button :loading="lookupLoading" @click="handleLookup">查条码</el-button>
            <el-button @click="showScanner = true">扫码</el-button>
          </template>
        </el-input>
      </el-form-item>
      <el-row :gutter="12">
        <el-col :span="8">
          <el-form-item label="规格" prop="spec">
            <el-input v-model="form.spec" placeholder="如 24片/盒"/>
          </el-form-item>
        </el-col>
        <el-col :span="8">
          <el-form-item label="剂型" prop="dosageForm">
            <el-input v-model="form.dosageForm" placeholder="如 片剂"/>
          </el-form-item>
        </el-col>
        <el-col :span="8">
          <el-form-item label="单位" prop="unit">
            <el-input v-model="form.unit" placeholder="盒/瓶/板"/>
          </el-form-item>
        </el-col>
      </el-row>
      <el-row :gutter="12">
        <el-col :span="12">
          <el-form-item label="分类" prop="category">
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
          <el-form-item label="归属成员" prop="ownerUserId">
            <el-select v-model="form.ownerUserId" placeholder="全家共用，可选可输入" clearable filterable allow-create
                       default-first-option style="width: 100%">
              <el-option v-for="m in memberOptions" :key="m.userId" :label="m.nickName"
                         :value="String(m.userId)"/>
            </el-select>
          </el-form-item>
        </el-col>
        <el-col :span="12">
          <el-form-item label="生产日期" prop="productionDate">
            <el-date-picker v-model="form.productionDate" type="date" value-format="YYYY-MM-DD"
                            placeholder="可空" style="width: 100%"/>
          </el-form-item>
        </el-col>
      </el-row>
      <el-row :gutter="12">
        <el-col :span="12">
          <el-form-item label="批准文号" prop="approvalNo">
            <el-input v-model="form.approvalNo" placeholder="国药准字…"/>
          </el-form-item>
        </el-col>
        <el-col :span="12">
          <el-form-item label="厂家" prop="manufacturer">
            <el-input v-model="form.manufacturer"/>
          </el-form-item>
        </el-col>
      </el-row>
      <el-row :gutter="12">
        <el-col :span="12">
          <el-form-item label="当前库存" prop="currentStock">
            <el-input-number v-if="!form.id" v-model="form.currentStock" :min="0" style="width: 100%"/>
            <el-input v-else :model-value="String(form.currentStock)" disabled>
              <template #append>由流水驱动</template>
            </el-input>
          </el-form-item>
        </el-col>
        <el-col :span="12">
          <el-form-item label="低库存阈值" prop="lowStockThreshold">
            <el-input-number v-model="form.lowStockThreshold" :min="0" :max="9999" style="width: 100%"/>
          </el-form-item>
        </el-col>
      </el-row>
      <el-form-item label="备注" prop="remark">
        <el-input v-model="form.remark" type="textarea" :rows="2" placeholder="适用症状、用法等"/>
      </el-form-item>
      <el-form-item label="药盒照片" prop="images">
        <div class="photo-block">
          <div class="photo-list">
            <div v-for="(img, index) in imageList" :key="img" class="photo-item">
              <el-image :src="img" fit="cover" :preview-src-list="imageList" :initial-index="index"/>
              <el-icon class="photo-item__remove" @click="removeImage(index)">
                <CircleCloseFilled/>
              </el-icon>
            </div>
            <el-upload v-if="imageList.length < 6" action="#" :http-request="requestUpload" :show-file-list="false"
                       accept="image/*">
              <div class="photo-add">
                <el-icon>
                  <Plus/>
                </el-icon>
                <span>拍照/上传</span>
              </div>
            </el-upload>
          </div>
          <div class="photo-tip">最多 6 张，拍摄药盒正面与效期字样便于辨认</div>
        </div>
      </el-form-item>
    </el-form>
    <template #footer>
      <el-button @click="visible = false">取消</el-button>
      <el-button type="primary" :loading="submitLoading" @click="handleSubmit">保存</el-button>
    </template>
    <BarcodeScanner v-model:show="showScanner" @scan="onScan"/>
  </el-dialog>
</template>

<script>
import { addMedicine, updateMedicine, lookupBarcode, medicineByBarcode } from '@/api/px/life/medicine'
import { uploadImage } from '@/api/system/image'
import BarcodeScanner from '@/mobile/components/BarcodeScanner.vue'

export default {
  name: 'MedicineForm',
  components: { BarcodeScanner },
  props: {
    memberOptions: { type: Array, default: () => [] }
  },
  emits: ['success'],
  data() {
    return {
      visible: false,
      submitLoading: false,
      lookupLoading: false,
      uploadLoading: false,
      showScanner: false,
      categoryOptions: [],
      locationOptions: [],
      imageList: [],
      form: this.defaultForm(),
      rules: {
        name: [{ required: true, message: '药品名称不能为空', trigger: 'blur' }],
        expiryDate: [{ required: true, message: '效期至不能为空', trigger: 'change' }]
      }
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
    defaultForm() {
      return {
        id: undefined,
        name: '',
        barcode: '',
        approvalNo: '',
        manufacturer: '',
        spec: '',
        dosageForm: '',
        category: undefined,
        location: undefined,
        ownerUserId: undefined,
        unit: '',
        productionDate: undefined,
        expiryDate: undefined,
        currentStock: 0,
        lowStockThreshold: 0,
        images: '',
        remark: '',
        status: '0'
      }
    },
    open(row) {
      this.form = this.defaultForm()
      this.imageList = []
      if (row) {
        this.form = { ...this.form, ...row }
        this.imageList = (row.images || '').split(',').filter(Boolean)
      }
      this.visible = true
    },
    handleLookup() {
      const barcode = (this.form.barcode || '').trim()
      if (!barcode) {
        this.$modal.msgWarning('请先填写条码')
        return
      }
      this.lookupLoading = true
      lookupBarcode(barcode).then(res => {
        this.lookupLoading = false
        if (res.data) {
          const info = res.data
          if (!this.form.name) this.form.name = info.name || ''
          if (!this.form.spec) this.form.spec = info.spec || ''
          if (!this.form.dosageForm) this.form.dosageForm = info.dosageForm || ''
          if (!this.form.approvalNo) this.form.approvalNo = info.approvalNo || ''
          if (!this.form.manufacturer) this.form.manufacturer = info.manufacturer || ''
          this.$modal.msgSuccess('已自动填充目录信息')
        } else {
          this.$modal.msgWarning('目录未收录，请手动填写')
        }
      }).catch(() => {
        this.lookupLoading = false
      })
    },
    onScan(barcode) {
      this.showScanner = false
      this.form.barcode = barcode
      medicineByBarcode(barcode).then(res => {
        if (res.data && res.data.id) {
          this.$modal.msgWarning('条码已存在档案「' + res.data.name + '」，请勿重复录入')
          this.form.barcode = ''
          return
        }
        this.handleLookup()
      })
    },
    requestUpload(option) {
      const formData = new FormData()
      formData.append('file', option.file)
      this.uploadLoading = true
      uploadImage(formData).then(res => {
        this.uploadLoading = false
        if (res.url) {
          this.imageList.push(res.url)
        } else {
          this.$modal.msgError('上传失败')
        }
      }).catch(() => {
        this.uploadLoading = false
      })
    },
    removeImage(index) {
      this.imageList.splice(index, 1)
    },
    handleSubmit() {
      this.$refs.formRef.validate(valid => {
        if (!valid) return
        this.form.images = this.imageList.join(',')
        this.submitLoading = true
        const request = this.form.id ? updateMedicine(this.form) : addMedicine(this.form)
        request.then(() => {
          this.submitLoading = false
          this.$modal.msgSuccess(this.form.id ? '修改成功' : '新增成功')
          this.visible = false
          this.$emit('success')
        }).catch(() => {
          this.submitLoading = false
        })
      })
    }
  }
}
</script>

<style scoped lang="scss">
.barcode-input {
  width: 100%;

  :deep(.el-input-group__append) {
    padding: 0;

    .el-button {
      margin: 0;
      border: none;
      border-radius: 0;
    }

    .el-button + .el-button {
      border-left: 1px solid var(--el-border-color-light);
    }
  }
}

.photo-block {
  width: 100%;
}

.photo-list {
  display: flex;
  flex-wrap: wrap;
  gap: 8px;
}

.photo-item {
  position: relative;
  width: 72px;
  height: 72px;

  .el-image {
    width: 100%;
    height: 100%;
    border-radius: 6px;
  }

  &__remove {
    position: absolute;
    top: -6px;
    right: -6px;
    font-size: 16px;
    color: var(--el-color-danger);
    cursor: pointer;
    background: var(--el-bg-color);
    border-radius: 50%;
  }
}

.photo-add {
  width: 72px;
  height: 72px;
  border: 1px dashed var(--el-border-color);
  border-radius: 6px;
  display: flex;
  flex-direction: column;
  align-items: center;
  justify-content: center;
  gap: 4px;
  font-size: 12px;
  color: var(--el-text-color-secondary);
  cursor: pointer;

  &:hover {
    border-color: var(--el-color-primary);
    color: var(--el-color-primary);
  }
}

.photo-tip {
  font-size: 12px;
  color: var(--el-text-color-secondary);
  margin-top: 6px;
}
</style>
