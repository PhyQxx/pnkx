<!--
 * @File: index
 * @Author: PHY
 * @Date: 2021-11-28 10:53
 * @Description: 姨妈助手
-->
<template>
    <div class="menstruation-assistant">
        <header class="pnkx-page-head">
            <div class="pnkx-page-head__copy">
                <h1 class="pnkx-page-head__title">姨妈助手</h1>
                <p class="pnkx-page-head__desc">柔和 Direction C 周期追踪与排卵日历，颜色、文字标签与边框虚实线三重区分</p>
            </div>
            <div class="pnkx-page-head__actions">
                <span class="state-chip">
                    当前状态：<strong>{{ currentStateLabel }}</strong>
                </span>
                <div class="tip" v-if="queryParams.state === 'whyl'">
                    孕 <span class="tip-num tip-num--danger">{{ pregnancy[0] }}</span> 周
                    <span class="tip-num tip-num--primary">{{ pregnancy[1] }}</span> 天
                    <span class="tip-sub">— {{ pregnancy[2] }}</span>
                </div>
                <el-button type="primary" @click="showTable = !showTable">
                    {{ showTable ? '切换时间线' : '切换日历' }}
                </el-button>
            </div>
        </header>

        <el-alert v-if="loadError" :title="loadError" type="error" :closable="false" show-icon class="pnkx-state-banner">
            <template #default>
                <el-button link type="primary" @click="reloadAll">重试</el-button>
            </template>
        </el-alert>

        <!-- 三重区分图例（颜色 + 标签文字 + 虚实线边框/★标记） -->
        <div class="menstruation-legend" role="note" aria-label="经期日历图例">
            <span class="legend-item legend-item--actual">
                <i class="legend-swatch legend-swatch--actual" aria-hidden="true"></i>
                <span class="legend-label">实测经期（实线框）</span>
            </span>
            <span class="legend-item legend-item--estimate">
                <i class="legend-swatch legend-swatch--estimate" aria-hidden="true"></i>
                <span class="legend-label">预测经期（虚线框）</span>
            </span>
            <span class="legend-item legend-item--ovulation">
                <span class="legend-star" aria-hidden="true">★</span>
                <span class="legend-label">排卵日（★ 标记）</span>
            </span>
        </div>

        <el-calendar v-if="showTable" v-model="day" v-loading="loading" class="menstruation-calendar">
            <template #date-cell="{ data }">
                <div class="one-day" :class="background(data)" @click="handleOpen(data)">
                    <div class="top">
                        <span class="date">{{ data.day.slice(5) }}</span>
                        <span v-if="background(data) === 'actual'" class="phase-tag phase-tag--actual">实测</span>
                        <span v-else-if="background(data) === 'estimate'" class="phase-tag phase-tag--estimate">预测</span>
                    </div>
                    <div class="bottom">
                        <span
                            v-if="ovulation(data).actual || ovulation(data).estimate"
                            class="ovulation-badge"
                            :class="{ 'is-estimate': ovulation(data).estimate }"
                            title="从下次月经第一天倒推第14天为排卵日"
                        >
                            ★ 排卵
                        </span>
                        <div class="icon one-box" v-if="start(data).actual || start(data).estimate">
                            <el-tooltip effect="light" :content="start(data).estimate ? '预计姨妈开始' : '姨妈开始'" placement="top">
                                <svg-icon :style="start(data).estimate ? 'opacity:0.6;' : ''" icon-class="播放"/>
                            </el-tooltip>
                        </div>
                        <div class="icon one-box" v-if="end(data).actual || end(data).estimate">
                            <el-tooltip effect="light" :content="end(data).estimate ? '预计姨妈结束' : '姨妈结束'" placement="top">
                                <svg-icon :style="end(data).estimate ? 'opacity:0.6;' : ''" icon-class="暂停"/>
                            </el-tooltip>
                        </div>
                        <div class="icon one-box" v-if="findMenstruationRecord(data).makeLove">
                            <el-tooltip effect="light" content="亲密记录" placement="top">
                                <svg-icon icon-class="x-色"/>
                            </el-tooltip>
                        </div>
                        <div class="icon one-box" v-if="findMenstruationRecord(data).items || findMenstruationRecord(data).results">
                            <el-tooltip effect="light" content="孕检/健康记录" placement="top">
                                <svg-icon icon-class="picture"/>
                            </el-tooltip>
                        </div>
                    </div>
                </div>
            </template>
        </el-calendar>
        <div v-if="!showTable" class="timeline-wrap">
            <el-empty v-if="!loading && timelineRecord.length === 0" description="暂无经期时间线记录" />
            <el-timeline v-else v-infinite-scroll="loadMore">
                <el-timeline-item :timestamp="parseTime(item.date)"
                                  placement="bottom"
                                  v-for="item in timelineRecord"
                                  :key="item.id">
                    <el-card shadow="never">
                        <div class="menstruation-assistant-info">
                            <div class="left">
                                <span>心情：</span>
                                <svg-icon
                                    v-if="item.mood"
                                    :icon-class="item.mood"
                                    class="el-input__icon"
                                    style="height: 24px;width: 16px;"/>
                                <span v-else>—</span>
                            </div>
                            <el-button link type="primary" size="small" @click="handleOpen(null, item)">编辑</el-button>
                        </div>
                        <div class="timeline-fields">
                            <p><span>检查项目：</span><span>{{ item.items || '—' }}</span></p>
                            <p><span>检查结果：</span><span>{{ item.results || '—' }}</span></p>
                            <p><span>备注：</span><span>{{ item.remark || '—' }}</span></p>
                        </div>
                    </el-card>
                </el-timeline-item>
            </el-timeline>
        </div>
        <el-drawer
            title="记录美好一天"
            size="min(480px, 94vw)"
            destroy-on-close
            v-model="dayDialogVisible"
            :before-close="handleSaveDay">
            <el-form v-loading="saveDayLoading" class="day-form" ref="dayForm" :model="dayForm" label-width="10rem">
                <el-form-item label="时间" prop="date">
                    <el-date-picker
                        v-model="dayForm.date"
                        type="date"
                        placeholder="选择日期">
                    </el-date-picker>
                </el-form-item>
                <el-form-item label="检查项目" prop="items">
                    <el-input v-model="dayForm.items" placeholder="请输入检查项目"/>
                </el-form-item>
                <el-form-item label="检查结果" prop="results">
                    <el-input v-model="dayForm.results"
                              type="textarea"
                              :rows="3"
                              placeholder="请输入检查结果"/>
                </el-form-item>
                <el-form-item label="大姨妈来喽" prop="come">
                    <el-switch v-model="dayForm.come" @change="value => { if (value) dayForm.go = false }"/>
                </el-form-item>
                <el-form-item label="大姨妈走喽" prop="go">
                    <el-switch v-model="dayForm.go" @change="value => { if (value) dayForm.come = false }"/>
                </el-form-item>
                <el-form-item label="是否爱爱" prop="makeLove">
                    <el-switch v-model="dayForm.makeLove"/>
                </el-form-item>
                <el-form-item label="体温（摄氏度）" prop="temperature">
                    <el-input v-model="dayForm.temperature" type="number" placeholder="请输入体温"/>
                </el-form-item>
                <el-form-item label="体重（千克）" prop="weight">
                    <el-input v-model="dayForm.weight" type="number" placeholder="请输入体重"/>
                </el-form-item>
                <el-form-item label="心情">
                    <el-popover
                        placement="bottom-start"
                        width="460"
                        trigger="click"
                        @show="$refs['iconSelect'].reset()"
                    >
                        <icon-select ref="iconSelect" @selected="selected" prefix="x-"/>
                        <template #reference>
                            <el-input v-model="dayForm.mood" placeholder="点击选择心情" readonly>
                                <template #prefix>
                                    <svg-icon
                                        v-if="dayForm.mood"
                                        :icon-class="dayForm.mood"
                                        class="el-input__icon"
                                        style="height: 32px;width: 16px;"
                                    />
                                    <el-icon v-else>
                                        <Search/>
                                    </el-icon>
                                </template>
                            </el-input>
                        </template>
                    </el-popover>
                </el-form-item>
                <el-form-item label="备注" prop="remark">
                    <el-input v-model="dayForm.remark"
                              type="textarea"
                              :rows="3"
                              placeholder="请输入备注"/>
                </el-form-item>
                <el-button class="del-btn" type="danger" @click="handleDelete" :loading="deleteDayLoading">删 除
                </el-button>
            </el-form>
        </el-drawer>
    </div>
</template>

<script>
import IconSelect from "@/components/IconSelect/index.vue";
import {
    addMenstruationRecord,
    delMenstruationRecord,
    getLastStartDate,
    getPxMenstruationRecordList,
    listMenstruationRecord,
    updateMenstruationRecord
} from "@/api/px/life/menstruationRecord";

export default {
    name: "MenstruationAssistant",
    components: {
        IconSelect
    },
    data() {
        return {
            queryParams: {
                // 当前状态
                state: '',
                pageSize: 10,
                pageNum: 1
            },
            // 展现形式：true-日期，false-时间线
            showTable: true,
            loading: false,
            loadError: '',
            pregnancy: [0, 0, ''],
            // 当前状态字典
            stateOptions: [],
            // 选择时间
            day: new Date(),
            // 姨妈记录
            menstruationRecord: [],
            // 姨妈记录时间线格式
            timelineRecord: [],
            // 时间线数据条数
            timelineTotal: 0,
            // 每天弹框标志
            dayDialogVisible: false,
            // 保存每天按钮loading
            saveDayLoading: false,
            // 删除每天按钮loading
            deleteDayLoading: false,
            // 每天表单
            dayForm: {
                date: '',
                come: undefined,
                go: undefined,
                mood: '',
                makeLove: false,
            },
            // 经期设置表单
            menstruationAssistantSetting: {
                cycle: undefined,
                duration: undefined
            },
            // 每天表单缓存
            dayFormCache: ''
        }
    },
    computed: {
        currentStateLabel() {
            const hit = (this.stateOptions || []).find(item => item.dictValue === this.queryParams.state);
            return hit ? hit.dictLabel : '经期追踪';
        }
    },
    mounted() {
        this.getConfigKey("ymzq").then(response => {
            this.menstruationAssistantSetting.cycle = response.msg;
        });
        this.getConfigKey("ymsc").then(response => {
            this.menstruationAssistantSetting.duration = response.msg;
        });
        this.getConfigKey("ymdqzt").then(response => {
            this.queryParams.state = response.msg;
        });
        this.getDicts("px_life_menstruation").then(response => {
            this.stateOptions = response.data;
        });
        this.getLastStartDate();
    },
    watch: {
        day: {
            handler(newDay, oldDay) {
                if (this.parseTime(newDay, '{y}-{m}') !== this.parseTime(oldDay, '{y}-{m}')) {
                    this.getMenstruationRecord();
                }
            },
            immediate: true
        },
        showTable(newValue) {
            if (newValue) {
                this.menstruationRecord = [];
                this.getMenstruationRecord();
            } else {
                this.timelineRecord = [];
                this.getPxMenstruationRecordList()
            }
        }
    },
    methods: {
        /**
         * 背景颜色
         */
        background(data) {
            if (this.menstruationRecord.length > 0) {
                const list = this.menstruationRecord.filter(item => {
                    return item.type === '0' || item.type === '1'
                })
                const recentlyStarted = list.find(item => this.parseTime(item.date) <= this.parseTime(data.day));
                if ((data.day <= this.parseTime(new Date()) && recentlyStarted && recentlyStarted.type === '0') || (this.menstruationRecord.find(item => this.parseTime(item.date) === this.parseTime(data.day)) && this.menstruationRecord.find(item => this.parseTime(item.date) === this.parseTime(data.day)).type === '1')) {
                    return 'actual'
                }
                if (data.day > this.parseTime(new Date())) {
                    const startData = this.menstruationRecord.filter(item => {
                        return item.type === '0'
                    })
                    const cycle = Number(this.menstruationAssistantSetting?.cycle) || 28
                    const duration = Number(this.menstruationAssistantSetting?.duration) || 5
                    if (!startData.length) return ''
                    const offset = this.$getDaysBetween(this.parseTime(startData[0].date, '{y}-{m}-{d}'), data.day) % cycle
                    if (offset >= 0 && offset < duration) {
                        return 'estimate'
                    }
                }
            }
            return ''
        },
        /**
         * 查询姨妈记录
         * @param data
         * @returns {*|(function(*))|boolean}
         */
        findMenstruationRecord(data) {
            // 获取当前记录
            const findRecord = this.menstruationRecord.find(item => this.parseTime(item.date) === this.parseTime(data.day))
            return findRecord || {}
        },
        /**
         * 开始标志
         */
        start(data) {
            let estimate = false;
            let actual = this.menstruationRecord.find(item => this.parseTime(item.date) === this.parseTime(data.day)) && this.menstruationRecord.find(item => this.parseTime(item.date) === this.parseTime(data.day)).type === '0'
            const startData = this.menstruationRecord.filter(item => {
                return item.type === '0'
            })
            estimate = data.day > this.parseTime(new Date()) && startData.length > 0 && this.$getDaysBetween(this.parseTime(startData[0].date, '{y}-{m}-{d}'), data.day) % this.menstruationAssistantSetting?.cycle === 0
            return {
                estimate: estimate,
                actual: actual
            }
        },
        /**
         * 结束标志
         */
        end(data) {
            let estimate = false;
            let actual = this.menstruationRecord.find(item => this.parseTime(item.date) === this.parseTime(data.day)) && this.menstruationRecord.find(item => this.parseTime(item.date) === this.parseTime(data.day)).type === '1';
            const startData = this.menstruationRecord.filter(item => {
                return item.type === '0'
            })
            estimate = data.day > this.parseTime(new Date()) && startData.length > 0 && (this.$getDaysBetween(this.parseTime(startData[0].date, '{y}-{m}-{d}'), data.day) - this.menstruationAssistantSetting?.duration + 1) % this.menstruationAssistantSetting?.cycle === 0
            return {
                estimate: estimate,
                actual: actual
            }
        },
        /**
         * 计算排卵日
         */
        ovulation(data) {
            const startData = this.menstruationRecord.filter(item => {
                return item.type === '0'
            }).map(item => {
                return {
                    ...item,
                    date: this.$dateChange(-14, item.date)
                }
            })
            return {
                estimate: data.day > this.parseTime(new Date()) && startData.length > 0 && this.$getDaysBetween(this.parseTime(startData[0].date, '{y}-{m}-{d}'), data.day) % this.menstruationAssistantSetting?.cycle === 0,
                actual: startData.some(item => this.parseTime(item.date, '{y}-{m}-{d}') === this.parseTime(data.day, '{y}-{m}-{d}'))
            }
        },
        /**
         * 保存每天的内容
         */
        handleSaveDay(done) {
            // 如果没有改变，则直接关闭
            if (this.dayFormCache === JSON.stringify(this.dayForm)) {
                done();
                return;
            }
            ;
            this.$refs["dayForm"].validate(valid => {
                if (valid) {
                    if (this.dayForm.come) {
                        this.dayForm.type = '0';
                    } else if (this.dayForm.go) {
                        this.dayForm.type = '1';
                    } else {
                        this.dayForm.type = null;
                    }
                    this.dayForm.state = this.queryParams.state;
                    this.dayForm.date = this.parseTime(this.dayForm.date);
                    this.saveDayLoading = true;
                    if (this.dayForm.id !== undefined) {
                        updateMenstruationRecord(this.dayForm).then(res => {
                            this.saveDayLoading = false;
                            this.$notify.success('修改经期记录成功');
                            this.dayDialogVisible = false;
                            this.menstruationRecord = [];
                            this.getMenstruationRecord();
                        })
                    } else {
                        addMenstruationRecord(this.dayForm).then(res => {
                            this.saveDayLoading = false;
                            this.$notify.success('新增经期记录成功');
                            this.dayDialogVisible = false;
                            this.menstruationRecord = [];
                            this.getMenstruationRecord();
                        })
                    }
                }
            })
        },
        /**
         * 删除记录
         */
        handleDelete() {
            this.$confirm('确认删除该记录？', '删除提示').then(() => {
                this.deleteDayLoading = true;
                delMenstruationRecord(this.dayForm.id).then(res => {
                    this.deleteDayLoading = false;
                    this.$notify.success('删除成功');
                    this.dayDialogVisible = false;
                    this.menstruationRecord = [];
                    this.getMenstruationRecord();
                })
            }).catch(() => {
            });
        },
        /**
         * 打开弹框
         */
        handleOpen(data, item) {
            if (item) {
                this.dayForm = item;
            } else if (this.menstruationRecord.find(item => this.parseTime(item.date) === this.parseTime(data.day))) {
                this.dayForm = {
                    ...this.dayForm,
                    ...JSON.parse(JSON.stringify(this.menstruationRecord.find(item => this.parseTime(item.date) === this.parseTime(data.day))))
                }
                if (this.dayForm.type === '0') {
                    this.dayForm.come = true;
                }
                if (this.dayForm.type === '1') {
                    this.dayForm.go = true;
                }
            } else {
                this.dayForm = {
                    date: data.day,
                    come: undefined,
                    go: undefined,
                    mood: '',
                    makeLove: false,
                }
            }
            // 缓存
            this.dayFormCache = JSON.stringify(this.dayForm);
            this.dayDialogVisible = true;
        },
        /**
         * 选择图标
         */
        selected(name) {
            this.dayForm.mood = name;
        },
        reloadAll() {
            this.loadError = '';
            this.menstruationRecord = [];
            this.getMenstruationRecord();
        },
        /**
         * 获取姨妈记录
         */
        getMenstruationRecord() {
            this.loading = true;
            this.loadError = '';
            listMenstruationRecord({date: this.parseTime(this.day)}).then(res => {
                const rows = res.rows || [];
                this.menstruationRecord = this.menstruationRecord.concat(rows.map(item => {
                    return {
                        ...item,
                        date: this.parseTime(item.date, '{y}-{m}-{d}'),
                    }
                }));
            }).catch(() => {
                this.loadError = '经期记录加载失败，请重试';
            }).finally(() => {
                this.loading = false;
            });
        },
        /**
         * 获取时间线数据
         */
        getPxMenstruationRecordList() {
            getPxMenstruationRecordList(this.queryParams).then(res => {
                this.timelineRecord = this.timelineRecord.concat(res.rows.map(item => {
                    return {
                        ...item,
                        date: this.parseTime(item.date, '{y}-{m}-{d}'),
                    }
                }));
            })
        },
        /**
         * 加载更多
         */
        loadMore() {
            if (this.timelineRecord.length < this.timelineTotal) {
                this.queryParams.pageNum++;
                this.getPxMenstruationRecordList();
            }
        },
        /**
         * 获取最后一次开始信息
         */
        getLastStartDate() {
            getLastStartDate().then(res => {
                let timeDifference = this.getTimeDifference(res.data.date);
                let day = timeDifference.slice(0, timeDifference.indexOf('天'));
                this.pregnancy = [Math.floor(day / 7), day % 7, timeDifference];
            })
        }
    }
}
</script>

<style lang='scss' scoped>
.menstruation-assistant {
    padding: 24px;
    background: var(--pnkx-bg);
    min-height: calc(100vh - 84px);
}

.state-chip {
    display: inline-flex;
    align-items: center;
    gap: 4px;
    padding: 6px 12px;
    border-radius: var(--pnkx-radius-md);
    background: var(--pnkx-surface);
    border: 1px solid var(--pnkx-border);
    color: var(--pnkx-text-secondary);
    font-size: 13px;

    strong {
        color: var(--pnkx-primary);
        font-weight: 600;
    }
}

.tip {
    font-size: 15px;
    font-weight: 600;
    color: var(--pnkx-text);

    .tip-num {
        font-variant-numeric: tabular-nums;
        &--danger { color: var(--pnkx-danger); }
        &--primary { color: var(--pnkx-primary); }
    }

    .tip-sub {
        font-size: 13px;
        color: var(--pnkx-text-secondary);
    }
}

.menstruation-legend {
    display: flex;
    flex-wrap: wrap;
    align-items: center;
    gap: 14px 20px;
    padding: 12px 16px;
    margin-bottom: 16px;
    background: var(--pnkx-surface);
    border: 1px solid var(--pnkx-border);
    border-radius: var(--pnkx-radius-lg);
}

.legend-item {
    display: inline-flex;
    align-items: center;
    gap: 8px;
    font-size: 13px;
    color: var(--pnkx-text);
}

.legend-swatch {
    display: inline-block;
    width: 18px;
    height: 14px;
    border-radius: 4px;

    &--actual {
        background: var(--pnkx-danger-soft);
        border: 1.5px solid var(--pnkx-danger);
    }

    &--estimate {
        background: var(--pnkx-warning-soft);
        border: 1.5px dashed var(--pnkx-warning);
    }
}

.legend-star {
    display: inline-flex;
    align-items: center;
    justify-content: center;
    width: 20px;
    height: 18px;
    border-radius: 4px;
    background: var(--pnkx-primary-soft);
    border: 1px solid var(--pnkx-primary);
    color: var(--pnkx-primary);
    font-size: 12px;
    font-weight: 700;
}

.menstruation-calendar {
    background: var(--pnkx-surface);
    border: 1px solid var(--pnkx-border);
    border-radius: var(--pnkx-radius-lg);
    overflow: hidden;
}

.one-day {
    display: flex;
    flex-direction: column;
    justify-content: space-between;
    height: 100%;
    padding: 6px 8px;
    box-sizing: border-box;
    border-radius: 6px;
    border: 1px solid transparent;
    color: var(--pnkx-text);
    transition: background-color var(--duration-fast) var(--ease-default),
        border-color var(--duration-fast) var(--ease-default);

    .top {
        display: flex;
        align-items: center;
        justify-content: space-between;
        gap: 4px;
    }

    .date {
        font-size: 13px;
        font-weight: 600;
        color: var(--pnkx-text);
        font-variant-numeric: tabular-nums;
    }

    .phase-tag {
        font-size: 11px;
        line-height: 1.2;
        padding: 1px 5px;
        border-radius: 4px;
        font-weight: 600;

        &--actual {
            color: var(--pnkx-danger);
            background: var(--pnkx-surface);
            border: 1px solid var(--pnkx-danger);
        }

        &--estimate {
            color: var(--pnkx-warning);
            background: var(--pnkx-surface);
            border: 1px dashed var(--pnkx-warning);
        }
    }

    .bottom {
        display: flex;
        flex-wrap: wrap;
        align-items: center;
        gap: 4px;
        margin-top: 4px;
    }

    .ovulation-badge {
        display: inline-flex;
        align-items: center;
        padding: 1px 6px;
        border-radius: 4px;
        font-size: 11px;
        font-weight: 600;
        color: var(--pnkx-primary);
        background: var(--pnkx-primary-soft);
        border: 1px solid var(--pnkx-primary);

        &.is-estimate {
            border-style: dashed;
        }
    }

    .icon {
        display: inline-flex;
        align-items: center;
        justify-content: center;
        font-size: 14px;
        color: var(--pnkx-text-secondary);
    }
}

.actual {
    background-color: var(--pnkx-danger-soft);
    border: 1.5px solid var(--pnkx-danger);
}

.estimate {
    background-color: var(--pnkx-warning-soft);
    border: 1.5px dashed var(--pnkx-warning);
}

.timeline-wrap {
    background: var(--pnkx-surface);
    border: 1px solid var(--pnkx-border);
    border-radius: var(--pnkx-radius-lg);
    padding: 20px;
}

.menstruation-assistant-info {
    display: flex;
    align-items: center;
    justify-content: space-between;
    padding-bottom: 8px;
    margin-bottom: 8px;
    border-bottom: 1px solid var(--pnkx-border-soft);

    .left {
        display: flex;
        align-items: center;
        gap: 6px;
        color: var(--pnkx-text);
    }
}

.timeline-fields p {
    margin: 4px 0;
    font-size: 13px;
    color: var(--pnkx-text-secondary);
}

:deep(.el-calendar-table .el-calendar-day) {
    padding: 4px !important;
    height: 88px;
}

.day-form {
    padding: 16px;
}

.del-btn {
    float: right;
}

@media (max-width: 991.98px) {
    .menstruation-assistant {
        padding: 14px;
    }

    :deep(.el-calendar-table .el-calendar-day) {
        height: 76px;
        padding: 2px !important;
    }

    .one-day {
        padding: 4px;

        .phase-tag,
        .ovulation-badge {
            font-size: 10px;
            padding: 0 3px;
        }
    }
}
</style>
