<!--
 * @File: statistics
 * @Author: QXX
 * @Date: 2021/12/01 13:12
 * @Description: 图表统计 - Modern UI Refactored
-->
<template>
  <div class="bookkeeping-statistics-container">
    <el-alert
      v-if="lineError"
      :type="lineForbidden ? 'warning' : 'error'"
      :closable="false"
      show-icon
      class="pnkx-state-banner"
    >
      <template #title>
        {{ lineError }}
        <el-button v-if="!lineForbidden" link type="primary" :disabled="lineLoading" @click="getLineChart">重试本月</el-button>
      </template>
    </el-alert>

    <!-- 月度汇总卡片（Direction C P4 统计看板） -->
    <div v-if="!lineForbidden" class="stats-summary-card" v-loading="lineLoading">
      <div class="summary-item income">
        <span class="summary-label">本月总收入</span>
        <span v-if="lineError" class="summary-value summary-placeholder">—</span>
        <bookkeeping-amount v-else class="summary-value" :value="total.income" type-difference="0" />
      </div>
      <div class="summary-item expenditure">
        <span class="summary-label">本月总支出</span>
        <span v-if="lineError" class="summary-value summary-placeholder">—</span>
        <bookkeeping-amount v-else class="summary-value" :value="total.expenditure" type-difference="1" />
      </div>
      <div class="summary-item net">
        <span class="summary-label">本月净收支</span>
        <span v-if="lineError" class="summary-value summary-placeholder">—</span>
        <bookkeeping-amount
          v-else
          class="summary-value"
          :value="Math.abs(netBalance)"
          :type-difference="netBalance > 0 ? '0' : netBalance < 0 ? '1' : '2'"
        />
      </div>
    </div>

    <!-- 预算面板 -->
    <budget-panel v-if="!lineForbidden" />

    <!-- 折线图卡片 -->
    <div v-if="!lineForbidden" class="stats-card" v-loading="lineLoading">
      <div class="card-header">
        <div>
          <h3 class="card-title">收支趋势</h3>
          <p class="card-subtitle">绿色为收入序列，红色为支出序列，转账不计入收支汇总</p>
        </div>
        <div class="month-nav">
          <button type="button" class="nav-btn" aria-label="上一个月" @click="handleChangeDate(0, 'all')">
            <el-icon><ArrowLeft /></el-icon>
          </button>
          <span class="month-display pnkx-tabular">{{ parseTime(new Date(lineDate), '{y}年{m}月') }}</span>
          <button type="button" class="nav-btn" aria-label="下一个月" @click="handleChangeDate(1, 'all')">
            <el-icon><ArrowRight /></el-icon>
          </button>
        </div>
      </div>
      <div class="card-body">
        <line-chart v-if="lineChart.dateData.length > 0" :chart-data="lineChart" data-type="flow" />
        <el-empty v-else-if="!lineLoading && !lineError" description="本月暂无收支趋势记录" />
      </div>
    </div>

    <!-- 饼图与分类统计明细区域 -->
    <div v-if="!lineForbidden" class="pie-charts-row">
      <!-- 支出分类统计 -->
      <div class="stats-card pie-card" v-loading="pieLoading.flowOut">
        <div class="card-header">
          <h3 class="card-title">支出分析</h3>
          <div class="month-nav">
            <button type="button" class="nav-btn" aria-label="支出上月" @click="handleChangeDate(0, 'flowOut')">
              <el-icon><ArrowLeft /></el-icon>
            </button>
            <span class="month-display pnkx-tabular">{{ parseTime(new Date(flowOutQuery.date), '{y}年{m}月') }}</span>
            <button type="button" class="nav-btn" aria-label="支出下月" @click="handleChangeDate(1, 'flowOut')">
              <el-icon><ArrowRight /></el-icon>
            </button>
          </div>
        </div>
        <div class="card-body">
          <el-tabs v-model="flowOut" class="modern-tabs" @tab-click="handleClick">
            <el-tab-pane label="分类支出" name="primaryFlowOut" />
            <el-tab-pane label="二级支出" name="secondaryFlowOut" />
            <el-tab-pane label="账户支出" name="accountFlowOut" />
          </el-tabs>
          <el-alert v-if="pieError.flowOut" type="error" :closable="false" show-icon class="pnkx-state-banner">
            <template #title>
              {{ pieError.flowOut }}
              <el-button link type="primary" @click="handleClick({ name: flowOut })">重试</el-button>
            </template>
          </el-alert>
          <div class="chart-wrapper">
            <pie-chart v-if="flowOutData.length > 0" title="" :data="flowOutData" />
            <el-empty v-else-if="!pieLoading.flowOut" description="本月暂无分类支出" />
          </div>
          <ul v-if="flowOutBreakdown.length > 0" class="category-breakdown">
            <li v-for="row in flowOutBreakdown" :key="row.name" class="breakdown-row">
              <div class="breakdown-info">
                <span class="breakdown-name">{{ row.name }}</span>
                <span class="breakdown-pct pnkx-tabular">{{ row.percent }}</span>
              </div>
              <div class="breakdown-bar">
                <span class="breakdown-bar__fill breakdown-bar__fill--expense" :style="{ width: row.barWidth }" />
              </div>
              <bookkeeping-amount class="breakdown-amount" :value="row.value" type-difference="1" />
            </li>
          </ul>
        </div>
      </div>

      <!-- 收入分类统计 -->
      <div class="stats-card pie-card" v-loading="pieLoading.inflow">
        <div class="card-header">
          <h3 class="card-title">收入分析</h3>
          <div class="month-nav">
            <button type="button" class="nav-btn" aria-label="收入上月" @click="handleChangeDate(0, 'inflow')">
              <el-icon><ArrowLeft /></el-icon>
            </button>
            <span class="month-display pnkx-tabular">{{ parseTime(new Date(inflowQuery.date), '{y}年{m}月') }}</span>
            <button type="button" class="nav-btn" aria-label="收入下月" @click="handleChangeDate(1, 'inflow')">
              <el-icon><ArrowRight /></el-icon>
            </button>
          </div>
        </div>
        <div class="card-body">
          <el-tabs v-model="inflow" class="modern-tabs" @tab-click="handleClick">
            <el-tab-pane label="分类收入" name="primaryInflow" />
            <el-tab-pane label="二级收入" name="secondaryInflow" />
            <el-tab-pane label="账户收入" name="accountInflow" />
          </el-tabs>
          <el-alert v-if="pieError.inflow" type="error" :closable="false" show-icon class="pnkx-state-banner">
            <template #title>
              {{ pieError.inflow }}
              <el-button link type="primary" @click="handleClick({ name: inflow })">重试</el-button>
            </template>
          </el-alert>
          <div class="chart-wrapper">
            <pie-chart v-if="inflowData.length > 0" title="" :data="inflowData" />
            <el-empty v-else-if="!pieLoading.inflow" description="本月暂无分类收入" />
          </div>
          <ul v-if="inflowBreakdown.length > 0" class="category-breakdown">
            <li v-for="row in inflowBreakdown" :key="row.name" class="breakdown-row">
              <div class="breakdown-info">
                <span class="breakdown-name">{{ row.name }}</span>
                <span class="breakdown-pct pnkx-tabular">{{ row.percent }}</span>
              </div>
              <div class="breakdown-bar">
                <span class="breakdown-bar__fill breakdown-bar__fill--income" :style="{ width: row.barWidth }" />
              </div>
              <bookkeeping-amount class="breakdown-amount" :value="row.value" type-difference="0" />
            </li>
          </ul>
        </div>
      </div>

      <!-- 资产负债 -->
      <div class="stats-card pie-card" v-loading="pieLoading.money">
        <div class="card-header">
          <h3 class="card-title">资产负债</h3>
        </div>
        <div class="card-body">
          <el-tabs v-model="money" class="modern-tabs" @tab-click="handleClick">
            <el-tab-pane label="资产" name="assetsInfo" />
            <el-tab-pane label="负债" name="liabilitiesInfo" />
          </el-tabs>
          <el-alert v-if="pieError.money" type="error" :closable="false" show-icon class="pnkx-state-banner">
            <template #title>
              {{ pieError.money }}
              <el-button link type="primary" @click="handleClick({ name: money })">重试</el-button>
            </template>
          </el-alert>
          <div class="chart-wrapper">
            <pie-chart v-if="moneyData.length > 0" title="" :data="moneyData" />
            <el-empty v-else-if="!pieLoading.money" description="暂无资产负债数据" />
          </div>
          <ul v-if="moneyBreakdown.length > 0" class="category-breakdown">
            <li v-for="row in moneyBreakdown" :key="row.name" class="breakdown-row">
              <div class="breakdown-info">
                <span class="breakdown-name">{{ row.name }}</span>
                <span class="breakdown-pct pnkx-tabular">{{ row.percent }}</span>
              </div>
              <div class="breakdown-bar">
                <span class="breakdown-bar__fill" :style="{ width: row.barWidth }" />
              </div>
              <bookkeeping-amount class="breakdown-amount" :value="row.value" type-difference="2" />
            </li>
          </ul>
        </div>
      </div>
    </div>
  </div>
</template>

<script>
import BookkeepingAmount from '@/components/BookkeepingAmount/index.vue'
import LineChart from '@/views/dashboard/LineChart.vue'
import BudgetPanel from './BudgetPanel.vue'
import PieChart from '@/views/dashboard/PieChart.vue'
import { colorArray } from '@/assets/js/common'
import { isForbidden } from '@/utils/request'
import {
  getAccountStatistics,
  getAssetsStatistics,
  getLineChart,
  getPrimaryStatistics,
  getSecondaryStatistics
} from '@/api/px/life/bookkeeping/statistics'

function buildBreakdown(items) {
  const list = (items || []).filter(item => Number(item.value) > 0)
  const sum = list.reduce((acc, item) => acc + Number(item.value || 0), 0)
  return list
    .slice()
    .sort((a, b) => Number(b.value || 0) - Number(a.value || 0))
    .slice(0, 6)
    .map(item => {
      const val = Number(item.value || 0)
      const pct = sum > 0 ? (val / sum) * 100 : 0
      return {
        name: item.name,
        value: val,
        percent: sum > 0 ? `${pct.toFixed(1)}%` : '—',
        barWidth: `${Math.max(4, Math.min(100, pct))}%`
      }
    })
}

export default {
  name: 'Statistics',
  components: {
    BookkeepingAmount,
    LineChart,
    PieChart,
    BudgetPanel
  },
  data() {
    return {
      lineLoading: false,
      lineError: '',
      lineForbidden: false,
      pieLoading: {
        flowOut: false,
        inflow: false,
        money: false
      },
      pieError: {
        flowOut: '',
        inflow: '',
        money: ''
      },
      // 折线图
      lineDate: this.parseTime(new Date()),
      lineChart: {
        dateData: [],
        oneData: [],
        twoData: []
      },
      // 支出图表查询参数
      flowOutQuery: {
        dimension: 'primaryFlowOut',
        date: this.parseTime(new Date()),
        typeDifference: '1'
      },
      // 收入图表查询参数
      inflowQuery: {
        dimension: 'primaryInflow',
        date: this.parseTime(new Date()),
        typeDifference: '0'
      },
      // 颜色
      colorArray: colorArray,
      // 支出图表统计数据
      flowOutData: [],
      // 收入图表统计数据
      inflowData: [],
      // 资产图表统计数据
      moneyData: [],
      flowOut: 'primaryFlowOut',
      inflow: 'primaryInflow',
      money: 'assetsInfo',
      // 初始化统计相关数据
      initArray: [
        { name: 'primaryFlowOut' },
        { name: 'primaryInflow' },
        { name: 'assetsInfo' }
      ],
      // 月统计
      total: {
        income: 0,
        expenditure: 0
      }
    }
  },
  computed: {
    netBalance() {
      return Number(this.total.income || 0) - Number(this.total.expenditure || 0)
    },
    flowOutBreakdown() {
      return buildBreakdown(this.flowOutData)
    },
    inflowBreakdown() {
      return buildBreakdown(this.inflowData)
    },
    moneyBreakdown() {
      return buildBreakdown(this.moneyData)
    }
  },
  mounted() {
    this.getLineChart()
    this.initArray.forEach(item => {
      this.handleClick(item)
    })
  },
  methods: {
    /**
     * 获取折线图
     */
    getLineChart() {
      this.lineLoading = true
      this.lineError = ''
      this.lineForbidden = false
      getLineChart({ payTime: this.lineDate }).then(res => {
        this.lineChart = {
          dateData: [],
          oneData: [],
          twoData: []
        }
        this.total = {
          income: 0,
          expenditure: 0
        }
        ;(res.data || []).forEach(item => {
          this.lineChart.dateData.push(item.date)
          this.lineChart.oneData.push(item.inflowMoney)
          this.lineChart.twoData.push(item.flowOutMoney)
          this.total.income += Number(item.inflowMoney || 0)
          this.total.expenditure += Number(item.flowOutMoney || 0)
        })
      }).catch(error => {
        this.lineForbidden = isForbidden(error)
        this.lineError = this.lineForbidden ? '当前账号无法查看账本统计数据' : '本月账目统计加载失败，请重试'
      }).finally(() => {
        this.lineLoading = false
      })
    },
    /**
     * 图表点击 tab（兼容 Element Plus tab-click 参数）
     */
    handleClick(tab) {
      const name = tab?.paneName || tab?.props?.name || tab?.name
      if (!name) return
      if (['primaryFlowOut', 'secondaryFlowOut', 'accountFlowOut'].includes(name)) {
        this.pieLoading.flowOut = true
        this.pieError.flowOut = ''
        const req = name === 'primaryFlowOut'
          ? getPrimaryStatistics(this.flowOutQuery)
          : name === 'secondaryFlowOut'
            ? getSecondaryStatistics(this.flowOutQuery)
            : getAccountStatistics(this.flowOutQuery)
        req.then(res => {
          this.flowOutData = res.data || []
        }).catch(error => {
          this.pieError.flowOut = isForbidden(error) ? '当前账号无权查看支出分类明细' : '分类支出加载失败'
        }).finally(() => {
          this.pieLoading.flowOut = false
        })
        return
      }
      if (['primaryInflow', 'secondaryInflow', 'accountInflow'].includes(name)) {
        this.pieLoading.inflow = true
        this.pieError.inflow = ''
        const req = name === 'primaryInflow'
          ? getPrimaryStatistics(this.inflowQuery)
          : name === 'secondaryInflow'
            ? getSecondaryStatistics(this.inflowQuery)
            : getAccountStatistics(this.inflowQuery)
        req.then(res => {
          this.inflowData = res.data || []
        }).catch(error => {
          this.pieError.inflow = isForbidden(error) ? '当前账号无权查看收入分类明细' : '分类收入加载失败'
        }).finally(() => {
          this.pieLoading.inflow = false
        })
        return
      }
      if (name === 'assetsInfo' || name === 'liabilitiesInfo') {
        this.pieLoading.money = true
        this.pieError.money = ''
        getAssetsStatistics().then(res => {
          const rows = res.data || []
          this.moneyData = name === 'assetsInfo'
            ? rows.filter(item => item.value > 0)
            : rows.filter(item => item.value < 0).map(item => ({ ...item, value: item.value * -1 }))
        }).catch(error => {
          this.pieError.money = isForbidden(error) ? '当前账号无权查看资产负债明细' : '资产负债加载失败'
        }).finally(() => {
          this.pieLoading.money = false
        })
      }
    },
    /**
     * 饼形图与总览改变时间
     */
    handleChangeDate(flag, type) {
      switch (type) {
        case 'flowOut':
          this.flowOutQuery.date = this.changeDate(flag, this.flowOutQuery.date)
          this.handleClick({ name: this.flowOut })
          break
        case 'inflow':
          this.inflowQuery.date = this.changeDate(flag, this.inflowQuery.date)
          this.handleClick({ name: this.inflow })
          break
        case 'all':
          this.lineDate = this.changeDate(flag, this.lineDate)
          this.flowOutQuery.date = this.lineDate
          this.inflowQuery.date = this.lineDate
          this.getLineChart()
          this.handleClick({ name: this.flowOut })
          this.handleClick({ name: this.inflow })
          break
      }
    },
    changeDate(flag, date) {
      date = new Date(date)
      switch (flag) {
        case 0:
          date = date.setMonth(date.getMonth() - 1)
          break
        case 1:
          date = date.setMonth(date.getMonth() + 1)
          break
        case 2:
          date = date.setFullYear(date.getFullYear() - 1)
          break
        case 3:
          date = date.setFullYear(date.getFullYear() + 1)
          break
      }
      return this.parseTime(new Date(date))
    }
  }
}
</script>

<style lang="scss" scoped>
.bookkeeping-statistics-container {
  padding: 20px 24px 28px;
  background: var(--pnkx-bg);
  color: var(--pnkx-text);
  font-family: var(--font-family-base);
  min-height: 100%;
  overflow-y: auto;
}

// 月度汇总 KPI 卡片组（12px 圆角、1px 边框、等宽数字）
.stats-summary-card {
  display: grid;
  grid-template-columns: repeat(3, minmax(0, 1fr));
  gap: 16px;
  margin-bottom: 20px;

  .summary-item {
    display: flex;
    flex-direction: column;
    gap: 8px;
    padding: 18px 20px;
    background: var(--pnkx-surface);
    border: 1px solid var(--pnkx-border);
    border-radius: var(--pnkx-radius-lg);
    min-width: 0;

    .summary-label {
      font-size: 13px;
      color: var(--pnkx-text-secondary);
      font-weight: 600;
    }

    .summary-value {
      font-size: 26px;
      font-weight: 700;
      line-height: 1.25;
      font-variant-numeric: tabular-nums;
      overflow-wrap: anywhere;
    }

    .summary-placeholder {
      color: var(--pnkx-text-secondary);
    }
  }
}

// 通用卡片（Direction C：1px 边框，无重阴影）
.stats-card {
  background: var(--pnkx-surface);
  border: 1px solid var(--pnkx-border);
  border-radius: var(--pnkx-radius-lg);
  overflow: hidden;
  margin-bottom: 20px;

  .card-header {
    display: flex;
    flex-wrap: wrap;
    align-items: center;
    justify-content: space-between;
    gap: 10px 16px;
    padding: 16px 20px;
    border-bottom: 1px solid var(--pnkx-border);

    .card-title {
      font-size: 16px;
      font-weight: 650;
      color: var(--pnkx-text);
      margin: 0;
    }

    .card-subtitle {
      margin: 4px 0 0;
      font-size: 12px;
      color: var(--pnkx-text-secondary);
    }
  }

  .card-body {
    padding: 16px 20px 20px;
  }
}

// 月份导航
.month-nav {
  display: inline-flex;
  align-items: center;
  gap: 8px;

  .nav-btn {
    width: 34px;
    height: 34px;
    border: 1px solid var(--pnkx-border);
    border-radius: var(--pnkx-radius-md);
    background: var(--pnkx-surface-muted);
    color: var(--pnkx-text);
    display: inline-flex;
    align-items: center;
    justify-content: center;
    cursor: pointer;
    transition: border-color 0.16s ease, color 0.16s ease, background-color 0.16s ease;

    &:hover {
      border-color: var(--pnkx-primary);
      background: var(--pnkx-primary-soft);
      color: var(--pnkx-primary);
    }
  }

  .month-display {
    font-size: 14px;
    font-weight: 600;
    color: var(--pnkx-text);
    min-width: 96px;
    text-align: center;
  }
}

// 饼图行
.pie-charts-row {
  display: grid;
  grid-template-columns: repeat(3, minmax(0, 1fr));
  gap: 16px;
  margin-bottom: 20px;
}

.pie-card {
  margin-bottom: 0;

  .chart-wrapper {
    min-height: 250px;
    display: flex;
    align-items: center;
    justify-content: center;
  }
}

.category-breakdown {
  list-style: none;
  margin: 12px 0 0;
  padding: 12px 0 0;
  border-top: 1px solid var(--pnkx-border-soft);
  display: grid;
  gap: 10px;
}

.breakdown-row {
  display: grid;
  grid-template-columns: minmax(0, 1fr) auto;
  gap: 4px 12px;
  align-items: center;
}

.breakdown-info {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 8px;
  font-size: 13px;
}

.breakdown-name {
  color: var(--pnkx-text);
  font-weight: 600;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.breakdown-pct {
  color: var(--pnkx-text-secondary);
  font-size: 12px;
}

.breakdown-amount {
  grid-row: 1 / span 2;
  grid-column: 2;
  font-size: 14px;
  font-weight: 650;
  text-align: right;
  font-variant-numeric: tabular-nums;
  white-space: nowrap;
}

.breakdown-bar {
  height: 6px;
  border-radius: 999px;
  background: var(--pnkx-surface-muted);
  overflow: hidden;

  &__fill {
    display: block;
    height: 100%;
    border-radius: 999px;
    background: var(--pnkx-primary);

    &--income {
      background: var(--pnkx-amount-income);
    }

    &--expense {
      background: var(--pnkx-amount-expense);
    }
  }
}

::v-deep .modern-tabs {
  .el-tabs__header {
    margin-bottom: 12px;
  }

  .el-tabs__nav-wrap::after {
    height: 1px;
    background: var(--pnkx-border);
  }

  .el-tabs__item {
    font-size: 13px;
    color: var(--pnkx-text-secondary);

    &.is-active,
    &:hover {
      color: var(--pnkx-primary);
      font-weight: 600;
    }
  }

  .el-tabs__active-bar {
    background-color: var(--pnkx-primary);
  }
}

@media (max-width: 1199.98px) {
  .pie-charts-row {
    grid-template-columns: repeat(2, minmax(0, 1fr));
  }
}

@media (max-width: 991.98px) {
  .bookkeeping-statistics-container {
    padding: 16px;
  }

  .stats-summary-card {
    grid-template-columns: repeat(2, minmax(0, 1fr));
    gap: 12px;

    .summary-item:last-child {
      grid-column: 1 / -1;
    }
  }

  .pie-charts-row {
    grid-template-columns: minmax(0, 1fr);
  }
}
</style>
