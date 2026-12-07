<template>
    <div class="medicine-detail">
        <!-- 基本信息 -->
        <div class="m-card medicine-detail__card">
            <div class="medicine-detail__title">
                <span class="medicine-detail__name">{{ info.name || '加载中…' }}</span>
                <span v-if="info.expiryDate" class="medicine-detail__expiry" :class="expiryClass">{{ expiryText }}</span>
            </div>
            <div v-if="info.barcode" class="medicine-detail__barcode">条码 {{ info.barcode }}</div>
            <van-cell-group inset :border="false" class="medicine-detail__cells">
                <van-cell v-if="info.spec" title="规格" :value="info.spec" />
                <van-cell v-if="info.dosageForm" title="剂型" :value="info.dosageForm" />
                <van-cell title="分类" :value="categoryLabel || '-'" />
                <van-cell title="存放位置" :value="locationLabel || '-'" />
                <van-cell v-if="info.manufacturer" title="生产厂家" :value="info.manufacturer" />
                <van-cell v-if="info.approvalNo" title="批准文号" :value="info.approvalNo" />
                <van-cell v-if="info.productionDate" title="生产日期" :value="formatDate(info.productionDate)" />
                <van-cell v-if="info.expiryDate" title="有效期至" :value="formatDate(info.expiryDate)" />
                <van-cell title="当前库存" :value="info.currentStock + (info.unit || '')" />
                <van-cell title="低库存阈值" :value="String(info.lowStockThreshold)" />
                <van-cell title="归属人" :value="info.ownerUserName || info.createBy || '-'" />
                <van-cell v-if="info.remark" title="备注" :label="info.remark" />
            </van-cell-group>

            <!-- 图片 -->
            <div v-if="images.length > 0" class="medicine-detail__photos">
                <img
                    v-for="(img, index) in images"
                    :key="img"
                    class="medicine-detail__photo"
                    :src="img"
                    @click="previewImage(index)"
                />
            </div>
        </div>

        <!-- 流水 -->
        <div class="m-section-title">出入库流水</div>
        <van-list
            v-model:loading="flowLoading"
            :finished="flowFinished"
            finished-text="没有更多了"
            :immediate-check="false"
            @load="onFlowLoad"
        >
            <div v-for="flow in flows" :key="flow.id" class="m-card medicine-detail__flow">
                <div class="medicine-detail__flow-head">
                    <span class="medicine-detail__flow-type" :class="'medicine-detail__flow-type--' + flow.type">
                        {{ typeLabel(flow.type) }}
                    </span>
                    <span class="medicine-detail__flow-qty" :class="{ 'is-minus': flow.quantity < 0 }">
                        {{ flow.quantity > 0 ? '+' : '' }}{{ flow.quantity }}
                    </span>
                </div>
                <div class="medicine-detail__flow-foot">
                    <span>{{ flow.flowUserName || '我' }}</span>
                    <span>{{ formatDate(flow.flowTime) }}</span>
                    <span v-if="flow.remark" class="medicine-detail__flow-remark">{{ flow.remark }}</span>
                </div>
            </div>
        </van-list>
        <div v-if="!flowLoading && flowFinished && flows.length === 0" class="m-empty">
            <div class="m-empty__icon">📋</div>
            <div class="m-empty__text">暂无流水记录</div>
        </div>

        <!-- 底部操作 -->
        <div class="m-sticky-actions medicine-detail__actions">
            <van-button round plain type="danger" @click="handleDelete">删除</van-button>
            <van-button round plain type="primary" @click="goEdit">编辑</van-button>
            <van-button round type="primary" @click="showFlowPopup = true">记一笔</van-button>
        </div>

        <!-- 快捷记账弹层 -->
        <van-popup :show="showFlowPopup" position="bottom" round teleport="body" @update:show="showFlowPopup = $event">
            <div class="medicine-detail__popup">
                <div class="medicine-detail__popup-title">记一笔 · {{ info.name }}</div>
                <van-cell-group inset :border="false">
                    <van-field name="type" label="类型" input-align="right">
                        <template #input>
                            <van-radio-group v-model="flowForm.type" direction="horizontal">
                                <van-radio
                                    v-for="t in typeOptions"
                                    :key="t.value"
                                    :name="t.value"
                                >{{ t.label }}</van-radio>
                            </van-radio-group>
                        </template>
                    </van-field>
                    <van-field
                        v-model="flowForm.quantity"
                        type="digit"
                        :label="flowForm.type === 'adjust' ? '校正后库存' : '数量'"
                        :placeholder="flowForm.type === 'adjust' ? '填校正后的目标库存' : '变动数量'"
                        input-align="right"
                    />
                    <van-field
                        v-model="flowForm.remark"
                        label="备注"
                        type="textarea"
                        rows="1"
                        autosize
                        placeholder="备注（可选）"
                        input-align="right"
                    />
                </van-cell-group>
                <div class="medicine-detail__popup-tip" v-if="flowForm.type === 'adjust'">
                    校正：直接把库存改为目标值，差额自动记为盈亏
                </div>
                <div class="medicine-detail__popup-actions">
                    <van-button block round plain @click="showFlowPopup = false">取消</van-button>
                    <van-button block round type="primary" :loading="saving" @click="saveFlow">保存</van-button>
                </div>
            </div>
        </van-popup>
    </div>
</template>

<script>
import { getMedicine, delMedicine, listMedicineFlow, addMedicineFlow } from '@/api/px/life/medicine'
import { getDicts } from '@/api/system/dict/data'
import { showImagePreview } from 'vant'
import 'vant/es/image-preview/style'
import { showToast, mSuccess, mError, mConfirm, mLoading, closeToast } from '@/mobile/utils/ui'

export default {
    name: 'MMedicineDetail',
    data() {
        return {
            info: {},
            categoryOptions: [],
            locationOptions: [],
            images: [],
            typeOptions: [
                { value: 'purchase', label: '入库' },
                { value: 'use', label: '使用' },
                { value: 'dispose', label: '处理' },
                { value: 'adjust', label: '校正' }
            ],
            showFlowPopup: false,
            flowForm: {
                type: 'purchase',
                quantity: '',
                remark: ''
            },
            saving: false,
            flows: [],
            flowPage: 1,
            flowPageSize: 20,
            flowTotal: 0,
            flowLoading: false,
            flowFinished: false
        }
    },
    computed: {
        categoryLabel() {
            const hit = this.categoryOptions.find(d => d.dictValue === String(this.info.category))
            return hit ? hit.dictLabel : ''
        },
        locationLabel() {
            const hit = this.locationOptions.find(d => d.dictValue === String(this.info.location))
            return hit ? hit.dictLabel : ''
        },
        daysLeft() {
            if (!this.info.expiryDate) return null
            const target = new Date(String(this.info.expiryDate).substring(0, 10) + 'T00:00:00')
            const now = new Date()
            const today = new Date(now.getFullYear(), now.getMonth(), now.getDate())
            return Math.floor((target - today) / 86400000)
        },
        expiryClass() {
            if (this.daysLeft === null) return ''
            if (this.daysLeft < 0) return 'medicine-detail__expiry--danger'
            if (this.daysLeft <= 30) return 'medicine-detail__expiry--warn'
            return 'medicine-detail__expiry--ok'
        },
        expiryText() {
            if (this.daysLeft === null) return ''
            if (this.daysLeft < 0) return '已过期' + -this.daysLeft + '天'
            if (this.daysLeft === 0) return '今天到期'
            return '剩 ' + this.daysLeft + ' 天'
        }
    },
    created() {
        const id = this.$route.query.id
        if (!id) {
            showToast('参数缺失')
            this.$router.replace('/m/medicine')
            return
        }
        this.loadDicts()
        this.loadInfo()
        this.resetFlows()
    },
    methods: {
        async loadDicts() {
            try {
                const [cate, loc] = await Promise.all([
                    getDicts('px_medicine_category'),
                    getDicts('px_medicine_location')
                ])
                this.categoryOptions = cate.data || []
                this.locationOptions = loc.data || []
            } catch (e) {
                /* 字典失败仅影响标签显示 */
            }
        },
        async loadInfo() {
            try {
                const res = await getMedicine(this.$route.query.id)
                this.info = res.data || {}
                this.images = this.info.images ? this.info.images.split(',').filter(Boolean) : []
            } catch (e) {
                mError('加载失败')
            }
        },
        previewImage(index) {
            showImagePreview({ images: this.images, startPosition: index, loop: true })
        },
        typeLabel(type) {
            const hit = this.typeOptions.find(t => t.value === type)
            return hit ? hit.label : type
        },
        formatDate(value) {
            return value ? String(value).substring(0, 10) : ''
        },
        goEdit() {
            this.$router.push('/m/medicine/add?id=' + this.info.id)
        },
        async handleDelete() {
            try {
                await mConfirm('删除提示', '删除后流水仍保留，确定删除该药品档案？')
            } catch (e) {
                return
            }
            mLoading('删除中...')
            try {
                await delMedicine(this.info.id)
                closeToast()
                mSuccess('删除成功')
                this.$router.back()
            } catch (e) {
                closeToast()
                mError(e.msg || '删除失败')
            }
        },
        resetFlows() {
            this.flowPage = 1
            this.flowFinished = false
            this.flowLoading = true
            this.fetchFlows(true)
        },
        onFlowLoad() {
            this.flowPage += 1
            this.fetchFlows(false)
        },
        async fetchFlows(reset) {
            try {
                const res = await listMedicineFlow({
                    pageNum: this.flowPage,
                    pageSize: this.flowPageSize,
                    medicineId: this.$route.query.id
                })
                const rows = res.rows || []
                this.flowTotal = res.total || 0
                this.flows = reset ? rows : this.flows.concat(rows)
                this.flowLoading = false
                if (this.flows.length >= this.flowTotal) {
                    this.flowFinished = true
                }
            } catch (e) {
                this.flowLoading = false
                this.flowFinished = true
            }
        },
        async saveFlow() {
            if (this.flowForm.quantity === '' || isNaN(Number(this.flowForm.quantity))) {
                showToast('请输入数量')
                return
            }
            mLoading('保存中...')
            try {
                await addMedicineFlow({
                    medicineId: this.info.id,
                    type: this.flowForm.type,
                    quantity: Number(this.flowForm.quantity),
                    remark: this.flowForm.remark || null
                })
                closeToast()
                this.showFlowPopup = false
                this.flowForm.quantity = ''
                this.flowForm.remark = ''
                mSuccess('已记账')
                this.loadInfo()
                this.resetFlows()
            } catch (e) {
                closeToast()
                mError(e.msg || '保存失败')
            }
        }
    }
}
</script>

<style lang="scss" scoped>
.medicine-detail {
    padding-bottom: 96px;

    &__card {
        margin: 12px;
        padding: 14px;
    }

    &__title {
        display: flex;
        align-items: center;
        justify-content: space-between;
    }

    &__name {
        font-size: 18px;
        font-weight: 600;
        color: var(--pnkx-text-primary, #323233);
    }

    &__expiry {
        font-size: 13px;
        font-weight: 600;
        padding: 2px 8px;
        border-radius: 999px;

        &--ok {
            background: var(--pnkx-success-soft);
            color: var(--pnkx-success);
        }

        &--warn {
            background: var(--pnkx-warning-soft);
            color: var(--pnkx-warning);
        }

        &--danger {
            background: var(--pnkx-danger-soft);
            color: var(--pnkx-danger);
        }
    }

    &__barcode {
        margin-top: 4px;
        font-size: 12px;
        color: var(--pnkx-text-muted, #969799);
    }

    &__cells {
        margin: 10px 0 0 !important;
        background: transparent;
    }

    &__photos {
        display: flex;
        flex-wrap: wrap;
        gap: 8px;
        margin-top: 12px;
    }

    &__photo {
        width: 76px;
        height: 76px;
        border-radius: 8px;
        object-fit: cover;
    }

    &__flow {
        margin: 10px 12px 0;
        padding: 12px;
    }

    &__flow-head {
        display: flex;
        align-items: center;
        justify-content: space-between;
    }

    &__flow-type {
        font-size: 13px;
        font-weight: 600;

        &--purchase {
            color: var(--pnkx-success);
        }

        &--use {
            color: var(--pnkx-primary);
        }

        &--dispose {
            color: var(--pnkx-danger);
        }

        &--adjust {
            color: var(--pnkx-warning);
        }
    }

    &__flow-qty {
        font-size: 16px;
        font-weight: 600;
        font-variant-numeric: tabular-nums;
        color: var(--pnkx-success);

        &.is-minus {
            color: var(--pnkx-danger);
        }
    }

    &__flow-foot {
        display: flex;
        flex-wrap: wrap;
        gap: 10px;
        margin-top: 6px;
        font-size: 12px;
        color: var(--pnkx-text-muted, #969799);
    }

    &__flow-remark {
        flex: 1;
        min-width: 100%;
    }

    &__actions {
        gap: 10px;
    }

    &__popup {
        padding: 16px 0 calc(16px + env(safe-area-inset-bottom));
    }

    &__popup-title {
        text-align: center;
        font-size: 15px;
        font-weight: 600;
        margin-bottom: 10px;
    }

    &__popup-tip {
        margin: 4px 24px 0;
        font-size: 12px;
        color: var(--pnkx-warning);
    }

    &__popup-actions {
        display: flex;
        gap: 10px;
        margin-top: 14px;
        padding: 0 16px;
    }
}
</style>
