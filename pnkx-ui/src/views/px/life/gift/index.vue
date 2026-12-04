<template>
  <div class="app-container">
    <!-- 概览 -->
    <el-row :gutter="12" class="overview-row">
      <el-col :span="6" v-for="card in overviewCards" :key="card.key">
        <div class="overview-card" :class="card.tone">
          <div class="overview-card__value">{{ card.value }}</div>
          <div class="overview-card__label">{{ card.label }}</div>
        </div>
      </el-col>
    </el-row>

    <!-- 筛选 -->
    <el-form :inline="true" :model="queryParams" class="search-form" label-width="70px">
      <el-form-item label="状态">
        <el-radio-group v-model="queryParams.status" @change="handleQuery">
          <el-radio-button v-for="item in statusOptions" :key="item.value" :label="item.value">{{ item.label }}</el-radio-button>
        </el-radio-group>
      </el-form-item>
      <el-form-item label="关键字">
        <el-input v-model="queryParams.keyword" placeholder="礼物/对象/纪念日" clearable style="width: 190px"
                  @keyup.enter="handleQuery"/>
      </el-form-item>
      <el-form-item label="纪念日">
        <el-select v-model="queryParams.commemorationId" placeholder="全部" clearable filterable style="width: 170px"
                   @change="handleQuery">
          <el-option v-for="day in days" :key="day.id" :label="day.name" :value="day.id"/>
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
        <el-button type="primary" plain icon="Plus" @click="openForm()">新增礼物想法</el-button>
      </el-col>
      <el-col :span="1.5">
        <el-button plain icon="ChatDotRound" @click="askAi">让 AI 推荐礼物</el-button>
      </el-col>
    </el-row>

    <!-- 按纪念日分组的想法列表（分组基于当前页数据） -->
    <div v-loading="loading" class="gift-groups">
      <template v-if="groups.length">
        <div v-for="group in groups" :key="group.key" class="gift-group">
          <div class="gift-group__header">
            <span class="gift-group__name">{{ group.title }}</span>
            <span v-if="group.date" class="gift-group__meta">{{ group.date }} · {{ countdown(group.date) }}</span>
            <span v-if="group.budget !== null" class="gift-group__meta">预算合计 {{ plain(group.budget) }} 元</span>
          </div>
          <el-table :data="group.ideas" size="small">
            <el-table-column label="礼物" min-width="200">
              <template #default="scope">
                <div class="idea-name">{{ scope.row.name }}</div>
                <div v-if="scope.row.remark" class="idea-remark">{{ scope.row.remark }}</div>
              </template>
            </el-table-column>
            <el-table-column label="送给" width="110" align="center">
              <template #default="scope">{{ scope.row.recipient || '—' }}</template>
            </el-table-column>
            <el-table-column label="赠送日期" width="170" align="center">
              <template #default="scope">
                <div class="date-cell">
                  <span>{{ scope.row.occurrenceDate }}</span>
                  <span class="date-cell__days" :class="countdownClass(scope.row.occurrenceDate)">{{ countdown(scope.row.occurrenceDate) }}</span>
                </div>
              </template>
            </el-table-column>
            <el-table-column label="预算（元）" width="110" align="right">
              <template #default="scope">{{ scope.row.budgetAmount === null ? '—' : plain(scope.row.budgetAmount) }}</template>
            </el-table-column>
            <el-table-column label="状态" width="90" align="center">
              <template #default="scope">
                <el-tag :type="statusMeta[scope.row.status]?.type || 'info'" size="small">{{ statusLabel(scope.row.status) }}</el-tag>
              </template>
            </el-table-column>
            <el-table-column label="操作" width="260" align="center">
              <template #default="scope">
                <el-button v-if="nextStatus(scope.row.status)" link type="primary" icon="Right"
                           @click="advance(scope.row)">{{ nextLabel(scope.row.status) }}</el-button>
                <el-button link type="primary" icon="Edit" @click="openForm(scope.row)">编辑</el-button>
                <el-button v-if="scope.row.commemorationId" link type="success" icon="List" @click="prepare(scope.row)">转为筹备事项</el-button>
                <el-button link type="danger" icon="Delete" @click="handleDelete(scope.row)">删除</el-button>
              </template>
            </el-table-column>
          </el-table>
        </div>
      </template>
      <el-empty v-else-if="!loading" description="还没有礼物想法，可以问我“妈妈生日快到了送什么好”" :image-size="80"/>
    </div>

    <pagination v-show="total > 0" :total="total" v-model:page="queryParams.pageNum"
                v-model:limit="queryParams.pageSize" @pagination="getList"/>

    <!-- 新增/编辑 -->
    <el-dialog v-model="formOpen" :title="form.id ? '编辑礼物想法' : '新增礼物想法'" width="min(560px,94vw)" append-to-body>
      <el-form ref="formRef" :model="form" :rules="rules" label-width="90px">
        <el-form-item label="礼物" prop="name">
          <el-input v-model="form.name" maxlength="100" placeholder="想送什么，如 羊绒围巾"/>
        </el-form-item>
        <el-form-item label="送给" prop="recipient">
          <el-input v-model="form.recipient" maxlength="50" placeholder="妈妈 / 她 / 同事（可选）"/>
        </el-form-item>
        <el-form-item label="纪念日" prop="commemorationId">
          <el-select v-model="form.commemorationId" placeholder="可选，关联后按纪念日的日期倒计时" clearable filterable
                     style="width: 100%" @change="onDayChange">
            <el-option v-for="day in days" :key="day.id" :label="day.name" :value="day.id"/>
          </el-select>
        </el-form-item>
        <el-form-item label="赠送日期" prop="occurrenceDate">
          <el-date-picker v-model="form.occurrenceDate" type="date" value-format="YYYY-MM-DD" placeholder="哪天送"
                          style="width: 100%"/>
        </el-form-item>
        <el-form-item label="预算（元）" prop="budgetAmount">
          <el-input-number v-model="form.budgetAmount" :min="0" :precision="2" :step="50" :controls="false"
                           placeholder="可选" style="width: 100%"/>
        </el-form-item>
        <el-form-item label="备注" prop="remark">
          <el-input v-model="form.remark" type="textarea" :rows="2" maxlength="500" placeholder="颜色、尺码、在哪买…（可选）"/>
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="formOpen = false">取消</el-button>
        <el-button type="primary" :loading="saving" @click="submitForm">保存</el-button>
      </template>
    </el-dialog>
  </div>
</template>

<script>
import { listGiftIdeas, addGiftIdea, updateGiftIdea, delGiftIdeas, updateGiftIdeaStatus } from '@/api/px/life/gift'
import { listDay } from '@/api/px/life/commemorationDay'
import { getBudgetStatus } from '@/api/px/life/bookkeeping/budget'
import { commitCommemorationPreparation, previewCommemorationPreparation } from '@/api/px/life/actionCenter'
import {
  daysUntil,
  giftBudgetTotal,
  giftCountdown,
  giftStatusLabel,
  groupGiftIdeas,
  isGiftOpen,
  nextGiftStatus,
  nextOccurrence,
  plainAmount,
  suggestedDueDate
} from '@/utils/giftIdeas'

export default {
  name: 'Gift',
  data() {
    return {
      loading: false,
      saving: false,
      total: 0,
      ideaList: [],
      days: [],
      budgetRemaining: null,
      formOpen: false,
      form: this.emptyForm(),
      statusOptions: [
        { value: '', label: '全部' },
        { value: 'idea', label: '想法' },
        { value: 'decided', label: '已定' },
        { value: 'purchased', label: '已购买' },
        { value: 'given', label: '已送出' }
      ],
      statusMeta: {
        idea: { label: '想法', type: 'info' },
        decided: { label: '已定', type: 'primary' },
        purchased: { label: '已购买', type: 'warning' },
        given: { label: '已送出', type: 'success' }
      },
      queryParams: {
        pageNum: 1,
        pageSize: 10,
        status: '',
        keyword: undefined,
        commemorationId: undefined
      },
      rules: {
        name: [{ required: true, message: '请填写礼物名称', trigger: 'blur' }],
        occurrenceDate: [{ required: true, message: '请选择赠送日期', trigger: 'change' }]
      }
    }
  },
  computed: {
    // 进行中的想法：还没送出的
    openIdeas() {
      return this.ideaList.filter(idea => isGiftOpen(idea.status))
    },
    overviewCards() {
      const soon = this.openIdeas.filter(idea => {
        const days = daysUntil(idea.occurrenceDate)
        return days !== null && days >= 0 && days <= 30
      })
      const budget = giftBudgetTotal(this.ideaList)
      let budgetText = '—'
      if (this.budgetRemaining === null) {
        budgetText = '未设置'
      } else if (this.budgetRemaining < 0) {
        budgetText = '超支 ' + plainAmount(Math.abs(this.budgetRemaining))
      } else {
        budgetText = plainAmount(this.budgetRemaining)
      }
      return [
        { key: 'open', label: '进行中的想法', value: this.openIdeas.length, tone: 'info' },
        { key: 'soon', label: '30 天内要送', value: soon.length, tone: 'warning' },
        { key: 'budget', label: '进行中预算合计（元）', value: budget === null ? '—' : plainAmount(budget), tone: 'muted' },
        { key: 'remaining', label: '本月预算剩余（元）', value: budgetText, tone: this.budgetRemaining !== null && this.budgetRemaining < 0 ? 'danger' : 'success' }
      ]
    },
    // 按纪念日分组（见 utils/giftIdeas.js）；分组基于当前页数据
    groups() {
      return groupGiftIdeas(this.ideaList)
    }
  },
  created() {
    this.getDays()
    this.getList()
    this.getBudget()
  },
  methods: {
    plain(value) {
      return plainAmount(value)
    },
    statusLabel(status) {
      return giftStatusLabel(status)
    },
    nextStatus(status) {
      return nextGiftStatus(status)
    },
    nextLabel(status) {
      return giftStatusLabel(nextGiftStatus(status))
    },
    getList() {
      this.loading = true
      listGiftIdeas(this.queryParams).then(res => {
        this.ideaList = res.rows || []
        this.total = res.total
        this.loading = false
      }).catch(() => {
        this.loading = false
      })
    },
    getDays() {
      listDay().then(res => {
        this.days = res.rows || []
      })
    },
    // 当月总预算剩余（只统计总预算行，分类预算不算）
    getBudget() {
      const now = new Date()
      const month = now.getFullYear() + '-' + String(now.getMonth() + 1).padStart(2, '0')
      getBudgetStatus(month).then(res => {
        const totals = (res.data || []).filter(budget => !budget.typeId)
        this.budgetRemaining = totals.length ? totals.reduce((sum, budget) => sum + Number(budget.remaining || 0), 0) : null
      }).catch(() => {
        this.budgetRemaining = null
      })
    },
    countdown(date) {
      return giftCountdown(date)
    },
    countdownClass(date) {
      const days = daysUntil(date)
      if (days === null) return ''
      if (days < 0) return 'is-past'
      return days <= 7 ? 'is-urgent' : days <= 30 ? 'is-soon' : ''
    },
    handleQuery() {
      this.queryParams.pageNum = 1
      this.getList()
    },
    resetQuery() {
      this.queryParams = { pageNum: 1, pageSize: 10, status: '', keyword: undefined, commemorationId: undefined }
      this.getList()
    },
    emptyForm() {
      return { id: null, name: '', recipient: '', commemorationId: null, occurrenceDate: '', budgetAmount: undefined, remark: '' }
    },
    openForm(row) {
      this.form = row
        ? {
            id: row.id,
            name: row.name,
            recipient: row.recipient || '',
            commemorationId: row.commemorationId || null,
            occurrenceDate: row.occurrenceDate,
            budgetAmount: row.budgetAmount === null || row.budgetAmount === undefined ? undefined : Number(row.budgetAmount),
            remark: row.remark || ''
          }
        : this.emptyForm()
      this.formOpen = true
      this.$nextTick(() => this.$refs.formRef && this.$refs.formRef.clearValidate())
    },
    // 选了纪念日：按纪念日的下一次出现带出赠送日期
    onDayChange(id) {
      if (!id) return
      const day = this.days.find(item => String(item.id) === String(id))
      // 每年重复的取下一次周年；一次性的取原日期（已过则不带出）
      const occurrence = day ? nextOccurrence(day) : null
      if (occurrence) this.form.occurrenceDate = occurrence
    },
    submitForm() {
      this.$refs.formRef.validate(async valid => {
        if (!valid) return
        this.saving = true
        const payload = {
          ...this.form,
          name: this.form.name.trim(),
          recipient: this.form.recipient === '' ? null : this.form.recipient.trim(),
          budgetAmount: this.form.budgetAmount === undefined || this.form.budgetAmount === null || this.form.budgetAmount === ''
            ? null
            : Number(this.form.budgetAmount),
          remark: this.form.remark === '' ? null : this.form.remark
        }
        try {
          await (payload.id ? updateGiftIdea(payload) : addGiftIdea(payload))
          this.formOpen = false
          this.$modal.msgSuccess(payload.id ? '修改成功' : '已加入礼物准备')
          this.getList()
        } catch (e) {
          this.$modal.msgError(e.msg || '保存失败')
        } finally {
          this.saving = false
        }
      })
    },
    // 推进一步：到「已购买」时可选关联一笔账单
    async advance(row) {
      const next = this.nextStatus(row.status)
      if (!next) return
      let recordId = null
      if (next === 'purchased') {
        try {
          const { value } = await this.$prompt('可以填一笔账单的编号（# 后面的数字）把这笔开销关联上，留空或点「不关联」跳过', '关联记账单（可选）', {
            inputPattern: /^\s*\d*\s*$/,
            inputErrorMessage: '账单编号是数字',
            confirmButtonText: '关联',
            cancelButtonText: '不关联'
          })
          recordId = value ? value.trim() : null
        } catch (e) {
          recordId = null
        }
      }
      try {
        await updateGiftIdeaStatus(row.id, { status: next, bookkeepingRecordId: recordId })
        this.$modal.msgSuccess('已更新为「' + this.statusMeta[next].label + '」')
        this.getList()
      } catch (e) {
        this.$modal.msgError(e.msg || '更新失败')
      }
    },
    // 转为筹备事项：复用纪念日筹备（预览后确认即创建准备待办）
    async prepare(row) {
      const content = '准备礼物：' + row.name + (row.recipient ? '（送' + row.recipient + '）' : '')
      try {
        const preview = await previewCommemorationPreparation(row.commemorationId, {
          occurrenceDate: row.occurrenceDate,
          content,
          dueDate: suggestedDueDate(row.occurrenceDate)
        })
        await this.$modal.confirm((preview.data.content || content) + '，完成日期：' + preview.data.dueDate, '确认创建准备待办')
        await commitCommemorationPreparation({ previewId: preview.data.previewId })
        this.$modal.msgSuccess('已创建准备待办')
      } catch (e) {
        if (e !== 'cancel' && e !== 'close') this.$modal.msgError(e.msg || '创建准备待办失败')
      }
    },
    handleDelete(row) {
      this.$modal.confirm('确认删除「' + row.name + '」？').then(() => {
        return delGiftIdeas(row.id)
      }).then(() => {
        this.getList()
        this.$modal.msgSuccess('删除成功')
      }).catch(() => {
      })
    },
    askAi() {
      this.$router.push('/ai/tools')
    }
  }
}
</script>

<style scoped lang="scss">
.overview-row {
  margin-bottom: 12px;
}

.overview-card {
  border-radius: 8px;
  padding: 14px 18px;
  background: var(--el-fill-color-light);
  border: 1px solid var(--el-border-color-lighter);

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
  &.info .overview-card__value { color: var(--el-color-primary); }
  &.danger .overview-card__value { color: var(--el-color-danger); font-size: 22px; }
  &.success .overview-card__value { color: var(--el-color-success); }
  &.muted .overview-card__value { color: var(--el-text-color-regular); }
}

.gift-group {
  margin-bottom: 16px;
  border: 1px solid var(--el-border-color-lighter);
  border-radius: 8px;
  overflow: hidden;

  &__header {
    display: flex;
    align-items: center;
    gap: 12px;
    padding: 10px 14px;
    background: var(--el-fill-color-light);
  }

  &__name {
    font-weight: 600;
  }

  &__meta {
    font-size: 12px;
    color: var(--el-text-color-secondary);
  }
}

.idea-name {
  font-weight: 500;
}

.idea-remark {
  font-size: 12px;
  color: var(--el-text-color-secondary);
}

.date-cell {
  display: flex;
  flex-direction: column;
  line-height: 1.4;

  &__days {
    font-size: 12px;
    color: var(--el-text-color-secondary);

    &.is-soon { color: var(--el-color-warning); }
    &.is-urgent { color: var(--el-color-danger); }
    &.is-past { color: var(--el-text-color-placeholder); }
  }
}
</style>
