<template>
    <div class="inventory-add">
        <div class="m-card inventory-add__form">
            <van-cell-group inset :border="false">
                <van-field
                    v-model="form.name"
                    required
                    label="名称"
                    placeholder="物品名称，如 牛奶"
                    maxlength="100"
                    input-align="right"
                />
                <van-field
                    v-model="form.unit"
                    label="单位"
                    placeholder="如 盒/袋/瓶/个"
                    maxlength="20"
                    input-align="right"
                />
                <van-field
                    v-model="categoryInput"
                    label="品类"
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
                    readonly
                    clickable
                    label="保质期至"
                    :model-value="form.expiryDate"
                    placeholder="可选，日用品不用填"
                    input-align="right"
                    right-icon="arrow-down"
                    @click="openCalendar"
                >
                    <template #button>
                        <van-button v-if="form.expiryDate" size="mini" plain @click.stop="form.expiryDate = ''">清除</van-button>
                    </template>
                </van-field>
                <van-field
                    v-if="!isEdit"
                    v-model="form.currentStock"
                    type="number"
                    label="初始库存"
                    placeholder="默认 0，可填小数，会记一条盘点流水"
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
                    v-model="form.remark"
                    label="备注"
                    type="textarea"
                    rows="1"
                    autosize
                    maxlength="500"
                    placeholder="备注（可选）"
                />
            </van-cell-group>
        </div>

        <!-- 编辑模式下库存由流水维护 -->
        <div v-if="isEdit" class="inventory-add__tip">编辑不改库存，请在详情页「记一笔」调整</div>

        <div class="m-sticky-actions">
            <van-button block round type="primary" :loading="saving" @click="handleSave">保存</van-button>
        </div>

        <!-- 品类 / 位置选择 -->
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
                title="保质期至"
                v-model="calendar.dateParts"
                :min-date="minDate"
                :max-date="maxDate"
                :columns-type="['year', 'month', 'day']"
                @confirm="onCalendarConfirm"
                @cancel="calendar.show = false"
            />
        </van-popup>
    </div>
</template>

<script>
import { getInventory, addInventory, updateInventory } from '@/api/px/life/inventory'
import { getDicts } from '@/api/system/dict/data'
import { showToast, mSuccess, mError, mLoading, closeToast } from '@/mobile/utils/ui'

export default {
    name: 'MInventoryAdd',
    data() {
        return {
            isEdit: false,
            saving: false,
            form: {
                id: null,
                name: '',
                unit: '',
                category: '',
                location: '',
                expiryDate: '',
                currentStock: '',
                lowStockThreshold: '',
                remark: ''
            },
            categoryOptions: [],
            locationOptions: [],
            picker: { show: false, type: '', title: '', columns: [] },
            calendar: { show: false, dateParts: [] },
            minDate: new Date(new Date().getFullYear() - 1, 0, 1),
            maxDate: new Date(Date.now() + 10 * 365 * 24 * 3600 * 1000)
        }
    },
    computed: {
        // 显示层：字典命中显示标签，自定义输入值直接显示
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
        // 两个字典独立加载：任一失败不影响另一个下拉
        async loadOptions() {
            try {
                const cate = await getDicts('px_inventory_category')
                this.categoryOptions = cate.data || []
            } catch (e) { /* ignore */ }
            try {
                const loc = await getDicts('px_inventory_location')
                this.locationOptions = loc.data || []
            } catch (e) { /* ignore */ }
        },
        async loadInfo() {
            try {
                const res = await getInventory(this.$route.query.id)
                const info = res.data || {}
                Object.keys(this.form).forEach(key => {
                    if (info[key] !== null && info[key] !== undefined) {
                        this.form[key] = String(info[key]).replace(/\.00$/, '')
                    }
                })
                this.form.currentStock = ''
            } catch (e) {
                mError('加载失败')
            }
        },
        openPicker(type) {
            if (type === 'category') {
                this.picker.title = '选择品类'
                this.picker.columns = [
                    { text: '不选', value: '' },
                    ...this.categoryOptions.map(d => ({ text: d.dictLabel, value: d.dictValue }))
                ]
            } else {
                this.picker.title = '选择存放位置'
                this.picker.columns = [
                    { text: '不选', value: '' },
                    ...this.locationOptions.map(d => ({ text: d.dictLabel, value: d.dictValue }))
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
            }
            this.picker.show = false
        },
        openCalendar() {
            // van-date-picker 列值为带前导零的字符串，如 ['2024','01','31']
            this.calendar.dateParts = this.form.expiryDate ? this.form.expiryDate.split('-') : []
            this.calendar.show = true
        },
        onCalendarConfirm({ selectedValues }) {
            this.form.expiryDate = selectedValues.join('-')
            this.calendar.show = false
        },
        // 数量：非负、最多两位小数；空值按 0
        validNumber(value) {
            if (value === '' || value === null || value === undefined) return true
            const text = String(value).trim()
            return /^\d+(\.\d{1,2})?$/.test(text)
        },
        async handleSave() {
            if (!this.form.name.trim()) {
                showToast('请输入物品名称')
                return
            }
            if (!this.validNumber(this.form.lowStockThreshold) || (!this.isEdit && !this.validNumber(this.form.currentStock))) {
                showToast('数量需为非负数字，最多两位小数')
                return
            }
            const payload = {
                id: this.form.id,
                name: this.form.name.trim(),
                unit: this.form.unit,
                category: this.form.category,
                location: this.form.location,
                expiryDate: this.form.expiryDate || null,
                lowStockThreshold: this.form.lowStockThreshold === '' ? 0 : Number(this.form.lowStockThreshold),
                remark: this.form.remark
            }
            // 初始库存只在新建时提交；已有物品的库存只随流水变化
            if (!this.isEdit) payload.currentStock = this.form.currentStock === '' ? 0 : Number(this.form.currentStock)
            // 编辑时清空保质期：JSON null 与未传无法区分，用标记显式表达
            if (this.isEdit && !this.form.expiryDate) payload.clearExpiry = true
            mLoading('保存中...')
            try {
                await (this.isEdit ? updateInventory(payload) : addInventory(payload))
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
.inventory-add {
    padding-bottom: 96px;

    &__form {
        margin: 12px;
        padding: 6px 0;
    }

    &__tip {
        margin: 0 12px;
        font-size: 12px;
        color: #ff976a;
    }
}
</style>
