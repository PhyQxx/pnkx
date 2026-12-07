<template>
    <div class="medicine-add">
        <div class="m-card medicine-add__form">
            <van-cell-group inset :border="false">
                <van-field
                    v-model="form.barcode"
                    label="条码"
                    placeholder="可扫码或手动输入"
                    clearable
                    input-align="right"
                >
                    <template #button>
                        <van-button size="small" round type="primary" icon="scan" @click="showScanner = true">
                            扫码
                        </van-button>
                    </template>
                </van-field>
                <van-field
                    v-model="form.name"
                    required
                    label="药品名称"
                    placeholder="药品名称"
                    maxlength="100"
                    input-align="right"
                />
                <van-field
                    v-model="form.spec"
                    label="规格"
                    placeholder="如 0.25g×24片"
                    maxlength="100"
                    input-align="right"
                />
                <van-field
                    v-model="form.dosageForm"
                    label="剂型"
                    placeholder="如 片剂/胶囊/颗粒"
                    maxlength="50"
                    input-align="right"
                />
                <van-field
                    v-model="form.manufacturer"
                    label="生产厂家"
                    placeholder="生产厂家"
                    maxlength="200"
                    input-align="right"
                />
                <van-field
                    v-model="form.approvalNo"
                    label="批准文号"
                    placeholder="如 国药准字H12345678"
                    maxlength="100"
                    input-align="right"
                />
                <van-field
                    v-model="categoryInput"
                    label="分类"
                    placeholder="选择或输入"
                    maxlength="50"
                    input-align="right"
                    right-icon="arrow-down"
                    @click-right-icon="openPicker('category')"
                />
                <van-field
                    v-model="locationInput"
                    label="存放位置"
                    placeholder="选择或输入"
                    maxlength="50"
                    input-align="right"
                    right-icon="arrow-down"
                    @click-right-icon="openPicker('location')"
                />
                <van-field
                    v-model="ownerInput"
                    label="归属成员"
                    placeholder="默认我，可输入"
                    maxlength="50"
                    input-align="right"
                    right-icon="arrow-down"
                    @click-right-icon="openPicker('owner')"
                />
                <van-field
                    v-model="form.unit"
                    label="库存单位"
                    placeholder="如 盒/瓶/片"
                    maxlength="20"
                    input-align="right"
                />
                <van-field
                    readonly
                    clickable
                    required
                    label="有效期至"
                    :model-value="form.expiryDate"
                    placeholder="请选择有效期"
                    input-align="right"
                    right-icon="arrow-down"
                    @click="openCalendar('expiryDate')"
                />
                <van-field
                    v-if="!isEdit"
                    v-model="form.currentStock"
                    type="number"
                    label="初始库存"
                    placeholder="默认 0，后续可流水记账"
                    input-align="right"
                />
                <van-field
                    v-model="form.lowStockThreshold"
                    type="number"
                    label="低库存阈值"
                    placeholder="低于该数量提醒，0 为不提醒"
                    input-align="right"
                />
                <van-field
                    readonly
                    clickable
                    label="生产日期"
                    :model-value="form.productionDate"
                    placeholder="可选"
                    input-align="right"
                    right-icon="arrow-down"
                    @click="openCalendar('productionDate')"
                />
                <van-field
                    v-model="form.remark"
                    label="备注"
                    type="textarea"
                    rows="1"
                    autosize
                    maxlength="500"
                    placeholder="备注（可选）"
                />
            </van-cell-group>

            <!-- 拍照 -->
            <div class="medicine-add__photos">
                <div v-for="(img, index) in imageList" :key="img" class="medicine-add__photo-wrap">
                    <img class="medicine-add__photo" :src="img" @click="previewImage(index)" />
                    <van-icon name="cross" class="medicine-add__photo-del" @click.stop="removeImage(index)" />
                </div>
                <div v-if="imageList.length < 6" class="medicine-add__photo-add" @click="pickPhoto">
                    <van-icon name="photograph" />
                    <span>拍照</span>
                </div>
            </div>
            <input ref="photoInput" type="file" accept="image/*" multiple hidden @change="onFileChange" />
        </div>

        <!-- 编辑模式下库存由流水维护 -->
        <div v-if="isEdit" class="medicine-add__tip">编辑不修改库存，请通过详情页「记一笔」调整库存</div>

        <div class="m-sticky-actions">
            <van-button block round type="primary" :loading="saving" @click="handleSave">保存</van-button>
        </div>

        <!-- 分类/位置/归属选择 -->
        <van-popup :show="picker.show" position="bottom" round teleport="body" @update:show="picker.show = $event">
            <van-picker
                :title="picker.title"
                :columns="picker.columns"
                @confirm="onPickerConfirm"
                @cancel="picker.show = false"
            />
        </van-popup>

        <!-- 日期选择 -->
        <van-popup :show="calendar.show" position="bottom" round teleport="body" @update:show="calendar.show = $event">
            <van-date-picker
                :title="calendar.field === 'expiryDate' ? '有效期至' : '生产日期'"
                v-model="calendar.dateParts"
                :min-date="minDate"
                :max-date="maxDate"
                :columns-type="['year', 'month', 'day']"
                @confirm="onCalendarConfirm"
                @cancel="calendar.show = false"
            />
        </van-popup>

        <!-- 扫码 -->
        <BarcodeScanner v-model:show="showScanner" @scan="onScan" />
    </div>
</template>

<script>
import BarcodeScanner from '@/mobile/components/BarcodeScanner.vue'
import {
    getMedicine,
    addMedicine,
    updateMedicine,
    medicineByBarcode,
    lookupBarcode,
    listMembers
} from '@/api/px/life/medicine'
import { getDicts } from '@/api/system/dict/data'
import { uploadImage } from '@/api/system/image'
import { showImagePreview } from 'vant'
import 'vant/es/image-preview/style'
import { showToast, mSuccess, mError, mConfirm, mLoading, closeToast } from '@/mobile/utils/ui'

export default {
    name: 'MMedicineAdd',
    components: { BarcodeScanner },
    data() {
        return {
            isEdit: false,
            saving: false,
            showScanner: false,
            form: {
                id: null,
                barcode: '',
                name: '',
                spec: '',
                dosageForm: '',
                manufacturer: '',
                approvalNo: '',
                category: '',
                location: '',
                ownerUserId: '',
                unit: '',
                expiryDate: '',
                productionDate: '',
                currentStock: '',
                lowStockThreshold: '',
                remark: ''
            },
            categoryOptions: [],
            locationOptions: [],
            members: [],
            picker: { show: false, type: '', title: '', columns: [] },
            calendar: { show: false, field: '', dateParts: [] },
            minDate: new Date(2000, 0, 1),
            maxDate: new Date(Date.now() + 10 * 365 * 24 * 3600 * 1000),
            imageList: []
        }
    },
    computed: {
        // 显示层：字典/成员命中显示标签，自定义输入值直接显示
        categoryInput: {
            get() {
                const hit = this.categoryOptions.find(d => d.dictValue === String(this.form.category))
                return hit ? hit.dictLabel : this.form.category || ''
            },
            set(val) {
                this.form.category = val
            }
        },
        locationInput: {
            get() {
                const hit = this.locationOptions.find(d => d.dictValue === String(this.form.location))
                return hit ? hit.dictLabel : this.form.location || ''
            },
            set(val) {
                this.form.location = val
            }
        },
        ownerInput: {
            get() {
                const hit = this.members.find(m => String(m.userId) === String(this.form.ownerUserId))
                return hit ? hit.nickName : this.form.ownerUserId || ''
            },
            set(val) {
                this.form.ownerUserId = val
            }
        }
    },
    created() {
        this.loadOptions()
        if (this.$route.query.id) {
            this.isEdit = true
            this.loadInfo()
        }
    },
    methods: {
        // 字典与成员独立加载：任一失败不影响其他下拉
        async loadOptions() {
            try {
                const cate = await getDicts('px_medicine_category')
                this.categoryOptions = cate.data || []
            } catch (e) { /* ignore */ }
            try {
                const loc = await getDicts('px_medicine_location')
                this.locationOptions = loc.data || []
            } catch (e) { /* ignore */ }
            try {
                const members = await listMembers()
                this.members = members.data || []
            } catch (e) { /* ignore */ }
        },
        async loadInfo() {
            try {
                const res = await getMedicine(this.$route.query.id)
                const info = res.data || {}
                Object.keys(this.form).forEach(key => {
                    if (info[key] !== null && info[key] !== undefined) {
                        this.form[key] = String(info[key])
                    }
                })
                this.form.currentStock = ''
                this.imageList = info.images ? info.images.split(',').filter(Boolean) : []
            } catch (e) {
                mError('加载失败')
            }
        },
        openPicker(type) {
            if (type === 'category') {
                this.picker.title = '选择分类'
                this.picker.columns = [
                    { text: '不选', value: '' },
                    ...this.categoryOptions.map(d => ({ text: d.dictLabel, value: d.dictValue }))
                ]
            } else if (type === 'location') {
                this.picker.title = '选择存放位置'
                this.picker.columns = [
                    { text: '不选', value: '' },
                    ...this.locationOptions.map(d => ({ text: d.dictLabel, value: d.dictValue }))
                ]
            } else {
                this.picker.title = '选择归属成员'
                this.picker.columns = [
                    { text: '我', value: '' },
                    ...this.members.map(m => ({ text: m.nickName, value: String(m.userId) }))
                ]
            }
            this.picker.type = type
            this.picker.show = true
        },
        onPickerConfirm({ selectedOptions }) {
            const selected = selectedOptions && selectedOptions[0]
            if (selected) {
                if (this.picker.type === 'category') this.form.category = selected.value
                if (this.picker.type === 'location') this.form.location = selected.value
                if (this.picker.type === 'owner') this.form.ownerUserId = selected.value
            }
            this.picker.show = false
        },
        openCalendar(field) {
            const current = field === 'expiryDate' ? this.form.expiryDate : this.form.productionDate
            this.calendar.field = field
            // van-date-picker 列值为带前导零的字符串，如 ['2024','01','31']
            if (current) {
                this.calendar.dateParts = current.split('-')
            } else if (field === 'expiryDate') {
                // 空值时 vant 会回退到 minDate(2000 年)，改为定位到今天
                const now = new Date()
                const pad = n => String(n).padStart(2, '0')
                this.calendar.dateParts = [String(now.getFullYear()), pad(now.getMonth() + 1), pad(now.getDate())]
            } else {
                this.calendar.dateParts = []
            }
            this.calendar.show = true
        },
        onCalendarConfirm({ selectedValues }) {
            const value = selectedValues.join('-')
            if (this.calendar.field === 'expiryDate') {
                this.form.expiryDate = value
            } else {
                this.form.productionDate = value
            }
            this.calendar.show = false
        },
        async onScan(code) {
            this.showScanner = false
            this.form.barcode = code
            mLoading('识别中...')
            try {
                const existRes = await medicineByBarcode(code)
                closeToast()
                if (existRes.data && existRes.data.id) {
                    this.showExistingConfirm(existRes.data)
                    return
                }
                const lookupRes = await lookupBarcode(code)
                const data = lookupRes.data
                if (data && data.name) {
                    ;['name', 'spec', 'dosageForm', 'approvalNo', 'manufacturer'].forEach(key => {
                        if (!this.form[key] && data[key]) this.form[key] = data[key]
                    })
                    showToast('已根据条码自动填充')
                } else {
                    showToast('未查询到商品信息，已记录条码')
                }
            } catch (e) {
                closeToast()
                showToast('查询失败，已记录条码')
            }
        },
        showExistingConfirm(medicine) {
            mConfirm('条码已存在', `该条码已有档案「${medicine.name}」，去查看？`)
                .then(() => {
                    this.$router.replace('/m/medicine/detail?id=' + medicine.id)
                })
                .catch(() => {
                    this.form.barcode = ''
                })
        },
        pickPhoto() {
            this.$refs.photoInput.click()
        },
        async onFileChange(e) {
            const files = Array.from(e.target.files || [])
            e.target.value = ''
            if (!files.length) return
            mLoading('上传中...')
            try {
                for (const file of files) {
                    if (this.imageList.length >= 6) break
                    const formData = new FormData()
                    formData.append('file', file)
                    formData.append('fileType', 'medicine')
                    const res = await uploadImage(formData)
                    this.imageList.push(res.url)
                }
                closeToast()
            } catch (error) {
                closeToast()
                mError('上传失败')
            }
        },
        removeImage(index) {
            this.imageList.splice(index, 1)
        },
        previewImage(index) {
            showImagePreview({ images: this.imageList, startPosition: index, loop: true })
        },
        async handleSave() {
            if (!this.form.name) {
                showToast('请输入药品名称')
                return
            }
            if (!this.form.expiryDate) {
                showToast('请选择有效期')
                return
            }
            const payload = {
                ...this.form,
                currentStock: !this.isEdit && this.form.currentStock !== '' ? Number(this.form.currentStock) : null,
                lowStockThreshold: this.form.lowStockThreshold !== '' ? Number(this.form.lowStockThreshold) : 0,
                images: this.imageList.join(','),
                category: this.form.category || null,
                location: this.form.location || null,
                ownerUserId: this.form.ownerUserId || null,
                unit: this.form.unit || null,
                remark: this.form.remark || null
            }
            mLoading('保存中...')
            try {
                if (this.isEdit) {
                    await updateMedicine(payload)
                } else {
                    await addMedicine(payload)
                }
                closeToast()
                mSuccess('保存成功')
                this.$router.back()
            } catch (e) {
                closeToast()
                mError(e.msg || '保存失败')
            }
        }
    }
}
</script>

<style lang="scss" scoped>
.medicine-add {
    padding-bottom: 96px;

    &__form {
        margin: 12px;
        padding: 6px 0;
    }

    &__photos {
        display: flex;
        flex-wrap: wrap;
        gap: 8px;
        padding: 12px 16px 4px;
    }

    &__photo-wrap {
        position: relative;
    }

    &__photo {
        width: 76px;
        height: 76px;
        border-radius: 8px;
        object-fit: cover;
    }

    &__photo-del {
        position: absolute;
        top: -6px;
        right: -6px;
        padding: 3px;
        border-radius: 50%;
        background: rgba(0, 0, 0, 0.6);
        color: #fff;
        font-size: 12px;
    }

    &__photo-add {
        width: 76px;
        height: 76px;
        border-radius: 8px;
        border: 1px dashed var(--pnkx-border, #dcdee0);
        display: flex;
        flex-direction: column;
        align-items: center;
        justify-content: center;
        gap: 2px;
        font-size: 12px;
        color: var(--pnkx-text-muted, #969799);
    }

    &__tip {
        margin: 0 12px;
        font-size: 12px;
        color: #ff976a;
    }
}
</style>
