<template>
  <div class="recurring-panel">
    <feature-gate feature="chargeInstanceV2"><charge-instances source-type="recurring" /></feature-gate>
    <div class="panel-toolbar">
      <span class="tip">固定收支到期后按所选方式生成待确认账期或自动记账，每日 08:30 检查</span>
      <el-button type="primary" size="small" @click="openAdd">新增规则</el-button>
    </div>

    <div v-if="loadError" class="panel-error">
      <el-alert :title="loadError" type="error" :closable="false" show-icon>
        <template #default>
          <el-button size="small" type="primary" plain @click="load">重试</el-button>
        </template>
      </el-alert>
    </div>

    <el-table ref="recurringTableRef" :data="list" v-loading="loading" class="modern-table">
      <el-table-column label="名称" prop="name" min-width="110" />
      <el-table-column label="周期" width="128">
        <template #default="{row}">
          <span class="num-text">{{ cycleText(row) }}</span>
        </template>
      </el-table-column>
      <el-table-column v-if="!isNarrow" label="分类" prop="typeName" min-width="100">
        <template #default="{row}">
          {{ row.type === 0 ? '转账' : (row.typeName || '-') }}
        </template>
      </el-table-column>
      <el-table-column v-if="!isNarrow" label="账户" prop="accountName" min-width="100" />
      <el-table-column label="金额" width="116" align="right">
        <template #default="{row}">
          <bookkeeping-amount :value="row.money" :type-difference="String(row.typeDifference ?? '1')" />
        </template>
      </el-table-column>
      <el-table-column v-if="!isNarrow" label="下次执行" width="110">
        <template #default="{row}"><span class="num-text">{{ parseTime(row.nextRunDate, '{y}-{m}-{d}') }}</span></template>
      </el-table-column>
      <el-table-column label="状态" width="76" align="center">
        <template #default="{row}">
          <el-tag :type="row.enabled ? 'success' : 'info'" size="small">{{ row.enabled ? '启用' : '停用' }}</el-tag>
        </template>
      </el-table-column>
      <el-table-column label="操作" width="176" align="center">
        <template #default="{row}">
          <div class="row-actions">
            <el-button size="small" link type="primary" @click="openEdit(row)">编辑</el-button>
            <el-button size="small" link :type="row.enabled ? 'warning' : 'success'" @click="handleToggle(row)">
              {{ row.enabled ? '停用' : '启用' }}
            </el-button>
            <feature-gate feature="chargeInstanceV2"><el-button v-if="!row.enabled" size="small" link @click="backfill(row)">补齐</el-button></feature-gate>
            <el-button size="small" link type="danger" @click="handleDelete(row)">删除</el-button>
          </div>
        </template>
      </el-table-column>
      <template #empty>
        <div class="table-empty">
          <p>暂无周期记账规则，点击右上角“新增规则”开始配置</p>
        </div>
      </template>
    </el-table>

    <!-- 新增/编辑弹窗 -->
    <el-dialog v-model="visible" :title="form.id ? '编辑周期规则' : '新增周期规则'" width="460px" append-to-body>
      <el-form :model="form" label-width="90px">
        <el-form-item label="入账方式"><el-select v-model="form.postingMode"><el-option label="到期后确认" value="manual_confirm"/><el-option label="自动记账" value="auto_record"/></el-select></el-form-item>
      <el-form-item label="名称">
          <el-input v-model="form.name" placeholder="如：房租、视频会员" maxlength="30" />
        </el-form-item>
        <el-form-item label="收支类型">
          <el-radio-group v-model="form.typeDifference" :disabled="Boolean(form.id)" @change="onTypeDifferenceChange">
            <el-radio label="1">支出</el-radio>
            <el-radio label="0">收入</el-radio>
            <el-radio label="2">转账</el-radio>
          </el-radio-group>
        </el-form-item>
        <el-form-item label="频率">
          <el-select v-model="form.frequency" style="width: 110px" @change="onFrequencyChange">
            <el-option label="每月" value="month" />
            <el-option label="每3个月" value="quarter" />
            <el-option label="每周" value="week" />
          </el-select>
          <el-select v-model="form.dayNumber" style="width: 130px; margin-left: 8px">
            <el-option v-for="n in dayOptions" :key="n.value" :label="n.label" :value="n.value" />
          </el-select>
        </el-form-item>
        <el-form-item v-if="form.typeDifference !== '2'" label="分类">
          <el-cascader
            v-model="form.type"
            :options="classificationOptions"
            :props="{ value: 'id', label: 'typeName', emitPath: false }"
            placeholder="选择分类"
            style="width: 100%"
            filterable
            clearable
          />
        </el-form-item>
        <el-form-item label="账户">
          <el-select v-model="form.account" placeholder="选择账户" style="width: 100%">
            <el-option-group v-for="g in accountOptions" :key="g.accountType" :label="g.accountName">
              <el-option v-for="a in g.children" :key="a.id" :label="a.accountName" :value="a.id" />
            </el-option-group>
          </el-select>
        </el-form-item>
        <el-form-item v-if="form.typeDifference === '2'" label="转入账户">
          <el-select v-model="form.otherAccount" placeholder="选择转入账户" style="width: 100%">
            <el-option-group v-for="g in accountOptions" :key="g.accountType" :label="g.accountName">
              <el-option v-for="a in g.children" :key="a.id" :label="a.accountName" :value="a.id" />
            </el-option-group>
          </el-select>
        </el-form-item>
        <el-form-item label="金额（元）">
          <el-input-number v-model="form.amount" :min="0.01" :precision="2" :step="100" style="width: 100%" />
        </el-form-item>
        <el-form-item label="备注">
          <el-input v-model="form.remark" placeholder="选填，生成记录时自动追加周期标记" maxlength="100" />
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="visible = false">取消</el-button>
        <el-button type="primary" :loading="saving" @click="handleSave">{{ form.id ? '保存' : '新增' }}</el-button>
      </template>
    </el-dialog>
    <charge-rule-flow/>
  </div>
</template>

<script>
import { changeRule, backfillRule } from '@/api/px/life/chargeChange'
import ChargeInstances from "@/components/ChargeInstances.vue"
import ChargeRuleChangeFlow from "@/components/ChargeRuleChangeFlow.vue"
import {addRecurring, delRecurring, listRecurring, toggleRecurring, updateRecurring} from '@/api/px/life/bookkeeping/recurring'
import {getClassificationList} from '@/api/px/life/bookkeeping/classification'
import {getAccountList} from '@/api/px/life/bookkeeping/account'
import BookkeepingAmount from '@/components/BookkeepingAmount/index.vue'
import {useNarrowScreen} from '@/composables/useNarrowScreen'

export default {
 components: { ChargeRuleChangeFlow, ChargeInstances, BookkeepingAmount },
    name: 'RecurringPanel',
    setup() {
        const {isNarrow} = useNarrowScreen(992)
        return {isNarrow}
    },
    data() {
        return {
            list: [],
            loading: false,
            loadError: '',
            visible: false,
            saving: false,
            classificationOptions: [],
            accountOptions: [],
            form: this.emptyForm()
        }
    },
    computed: {
        dayOptions() {
            if (this.form.frequency === 'week') {
                const names = ['一', '二', '三', '四', '五', '六', '日']
                return names.map((n, i) => ({value: i + 1, label: `每周${n}`}))
            }
            return Array.from({length: 28}, (_, i) => ({value: i + 1, label: `${i + 1} 号`}))
        }
    },
    watch: {
        isNarrow() {
            this.$nextTick(() => {
                this.$refs.recurringTableRef?.doLayout?.()
            })
        }
    },
    created() {
        this.load()
        this.loadClassifications()
        this.loadAccounts()
    },
    methods: {
        async backfill(row){await backfillRule('recurring',row.id);this.load()},
        loadClassifications() {
            // 分类接口按收支类型过滤；转账无消费分类，与支出共用一套
            const typeDifference = this.form.typeDifference === '2' ? '1' : this.form.typeDifference
            getClassificationList({typeDifference}).then(res => {
                // 接口返回树形（一级分类含 children），并附带无ID的“最近使用”虚拟分组；过滤空分组后交由级联选择
                this.classificationOptions = (res.data || []).filter(item => item.id != null && (item.children || []).length > 0)
            })
        },
        loadAccounts() {
            // 账户接口按账户类型字典分组返回（组节点无ID），组内 children 才是真实账户
            getAccountList().then(res => {
                this.accountOptions = res.data || []
            })
        },
        onTypeDifferenceChange() {
            if (this.form.typeDifference !== '2') {
                this.form.type = null
            }
            this.loadClassifications()
        },
        emptyForm() {
            return {
                postingMode: 'manual_confirm', id: null, name: '', frequency: 'month', dayNumber: 1,
                typeDifference: '1', type: null, account: null, otherAccount: null,
                amount: 1000, remark: ''
            }
        },
        load() {
            this.loading = true
            this.loadError = ''
            listRecurring().then(res => {
                this.list = res.data || []
                this.$nextTick(() => {
                    this.$refs.recurringTableRef?.doLayout?.()
                })
            }).catch(err => {
                this.loadError = (err && err.message) || '周期规则加载失败，请重试'
            }).finally(() => {
                this.loading = false
            })
        },
        weekName(day) {
            return ['一', '二', '三', '四', '五', '六', '日'][day - 1] || ''
        },
        cycleText(row) {
            if (row.frequency === 'week') return `每周${this.weekName(row.dayNumber)}`
            if (row.frequency === 'quarter') return `每3个月 ${row.dayNumber} 号`
            return `每月 ${row.dayNumber} 号`
        },
        onFrequencyChange() {
            this.form.dayNumber = 1
        },
        openAdd() {
            this.form = this.emptyForm()
            this.loadClassifications()
            this.visible = true
        },
        openEdit(row) {
            this.form = {
                postingMode: row.postingMode || 'auto_record', id: row.id,
                name: row.name,
                frequency: row.frequency,
                dayNumber: row.dayNumber,
                typeDifference: row.typeDifference,
                type: row.type || null,
                account: row.account,
                otherAccount: row.otherAccount,
                amount: Number(row.money),
                remark: row.remark
            }
            this.loadClassifications()
            this.visible = true
        },
        handleSave() {
            const data = {
                ...this.form,
                money: this.form.amount
            }
            this.saving = true
            const req = data.id ? changeRule('recurring',data) : addRecurring(data)
            req.then(() => {
                this.msgSuccess(data.id ? '已保存' : '已新增')
                this.visible = false
                this.load()
            }).finally(() => {
                this.saving = false
            })
        },
        handleToggle(row) {
            toggleRecurring(row.id, !row.enabled).then(() => {
                this.msgSuccess(row.enabled ? '已停用' : '已启用')
                this.load()
            })
        },
        handleDelete(row) {
            this.$confirm(`确认删除周期规则「${row.name}」？（已生成的历史记录不受影响）`, '提示', {type: 'warning'})
                .then(() => delRecurring(row.id))
                .then(() => {
                    this.msgSuccess('已删除')
                    this.load()
                }).catch(() => {
            })
        }
    }
}
</script>

<style lang="scss" scoped>
.recurring-panel {
  padding: 8px 4px;

  .panel-error {
    margin-bottom: 12px;
  }

  .panel-toolbar {
    display: flex;
    justify-content: space-between;
    align-items: center;
    flex-wrap: wrap;
    gap: 8px;
    margin-bottom: 12px;

    .tip {
      font-size: 12px;
      color: var(--pnkx-text-secondary);
    }
  }

  .num-text {
    font-variant-numeric: tabular-nums;
  }

  .row-actions {
    display: inline-flex;
    align-items: center;
    justify-content: center;
    gap: 4px;
    white-space: nowrap;
  }

  .table-empty {
    padding: 24px 12px;
    color: var(--pnkx-text-secondary);
    font-size: 13px;
  }
}
</style>
