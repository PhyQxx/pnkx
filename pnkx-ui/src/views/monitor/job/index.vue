<template>
    <div class="app-container pnkx-p1-page">
        <header class="pnkx-page-head">
            <div class="pnkx-page-head__copy">
                <h1 class="pnkx-page-head__title">定时任务</h1>
                <p class="pnkx-page-head__desc">管理后端 Cron 调度任务及启停状态；立即执行一次与启停变更均需二次确认</p>
            </div>
            <div class="pnkx-page-head__actions">
                <el-button icon="Operation" size="small" @click="handleJobLog" v-hasPermi="['monitor:job:query']">调度日志</el-button>
                <el-button type="primary" icon="Plus" size="small" @click="handleAdd" v-hasPermi="['monitor:job:add']">新增任务</el-button>
            </div>
        </header>

        <el-form :model="queryParams" ref="queryForm" :inline="true" v-show="showSearch" label-width="68px">
            <el-form-item label="任务名称" prop="jobName">
                <el-input
                    v-model="queryParams.jobName"
                    placeholder="请输入任务名称"
                    clearable
                    size="small"
                    @keyup.enter="handleQuery"
                />
            </el-form-item>
            <el-form-item label="任务组名" prop="jobGroup">
                <el-select v-model="queryParams.jobGroup" placeholder="请选择任务组名" clearable size="small">
                    <el-option
                        v-for="dict in jobGroupOptions"
                        :key="dict.dictValue"
                        :label="dict.dictLabel"
                        :value="dict.dictValue"
                    />
                </el-select>
            </el-form-item>
            <el-form-item label="任务状态" prop="status">
                <el-select v-model="queryParams.status" placeholder="请选择任务状态" clearable size="small">
                    <el-option
                        v-for="dict in statusOptions"
                        :key="dict.dictValue"
                        :label="dict.dictLabel"
                        :value="dict.dictValue"
                    />
                </el-select>
            </el-form-item>
            <el-form-item>
                <el-button type="primary" icon="Search" size="small" @click="handleQuery">搜索</el-button>
                <el-button icon="Refresh" size="small" @click="resetQuery">重置</el-button>
            </el-form-item>
        </el-form>

        <el-row :gutter="10" class="mb8">
            <el-col :span="1.5">
                <el-button
                    type="primary"
                                        icon="Plus"
                    size="small"
                    @click="handleAdd"
                    v-hasPermi="['monitor:job:add']"
                >新增
                </el-button>
            </el-col>
            <el-col :span="1.5">
                <el-button
                    type="success"
                                        icon="Edit"
                    size="small"
                    :disabled="single"
                    @click="handleUpdate"
                    v-hasPermi="['monitor:job:edit']"
                >修改
                </el-button>
            </el-col>
            <el-col :span="1.5">
                <el-button
                    type="danger"
                                        icon="Delete"
                    size="small"
                    :disabled="multiple"
                    @click="handleDelete"
                    v-hasPermi="['monitor:job:remove']"
                >删除
                </el-button>
            </el-col>
            <el-col :span="1.5">
                <el-button
                    type="warning"
                                        icon="Download"
                    size="small"
                    @click="handleExport"
                    v-hasPermi="['monitor:job:export']"
                >导出
                </el-button>
            </el-col>
            <el-col :span="1.5">
                <el-button
                    type="info"
                                        icon="Operation"
                    size="small"
                    @click="handleJobLog"
                    v-hasPermi="['monitor:job:query']"
                >日志
                </el-button>
            </el-col>
            <right-toolbar :showSearch="showSearch" @queryTable="getList"></right-toolbar>
        </el-row>

        <el-alert
            v-if="listError"
            :title="listError"
            type="error"
            show-icon
            :closable="false"
            class="pnkx-state-banner"
        >
            <template #default>
                <el-button size="small" type="primary" plain @click="getList">重试加载</el-button>
            </template>
        </el-alert>

        <div class="table-main-area">
            <el-table ref="jobTableRef" v-loading="loading" :data="jobList" @selection-change="handleSelectionChange">
                <el-table-column type="selection" width="50" align="center"/>
                <el-table-column v-if="!isNarrow" label="任务编号" align="center" prop="jobId" width="84"/>
                <el-table-column label="任务名称" align="center" prop="jobName" min-width="130" :show-overflow-tooltip="true"/>
                <el-table-column v-if="!isNarrow" label="任务组名" align="center" prop="jobGroup" :formatter="jobGroupFormat" width="90"/>
                <el-table-column v-if="!isNarrow" label="调用目标字符串" align="center" prop="invokeTarget" min-width="150" :show-overflow-tooltip="true"/>
                <el-table-column label="cron表达式" align="center" prop="cronExpression" min-width="120" :show-overflow-tooltip="true"/>
                <el-table-column label="状态" align="center" width="76">
                    <template v-slot="scope">
                        <el-switch
                            v-model="scope.row.status"
                            active-value="0"
                            inactive-value="1"
                            @change="handleStatusChange(scope.row)"
                        ></el-switch>
                    </template>
                </el-table-column>
                <el-table-column label="操作" align="center" width="166" class-name="small-padding fixed-width">
                    <template v-slot="scope">
                        <div class="pnkx-row-actions">
                            <el-button
                                size="small"
                                link
                                type="warning"
                                icon="CaretRight"
                                @click="handleRun(scope.row)"
                                v-hasPermi="['monitor:job:changeStatus']"
                            >执行一次</el-button>
                            <el-button
                                size="small"
                                link
                                type="primary"
                                icon="View"
                                @click="handleView(scope.row)"
                                v-hasPermi="['monitor:job:query']"
                            >详细</el-button>
                        </div>
                    </template>
                </el-table-column>
            </el-table>
        </div>

        <pagination
            v-show="total>queryParams.pageSize"
            :total="total"
            v-model:page="queryParams.pageNum"
            v-model:limit="queryParams.pageSize"
            @pagination="getList"
        />

        <!-- 添加或修改定时任务对话框 -->
        <el-dialog :title="title" v-model="open" width="700px" append-to-body>
            <el-form ref="form" :model="form" :rules="rules" label-width="120px">
                <el-row>
                    <el-col :span="12">
                        <el-form-item label="任务名称" prop="jobName">
                            <el-input v-model="form.jobName" placeholder="请输入任务名称"/>
                        </el-form-item>
                    </el-col>
                    <el-col :span="12">
                        <el-form-item label="任务分组" prop="jobGroup">
                            <el-select v-model="form.jobGroup" placeholder="请选择">
                                <el-option
                                    v-for="dict in jobGroupOptions"
                                    :key="dict.dictValue"
                                    :label="dict.dictLabel"
                                    :value="dict.dictValue"
                                ></el-option>
                            </el-select>
                        </el-form-item>
                    </el-col>
                    <el-col :span="24">
                        <el-form-item prop="invokeTarget">
                            <template #label>
                                调用方法
                                <el-tooltip placement="top">
                                    <template #content>
                                        <div>
                                            Bean调用示例：pxTask.pxParams('px')
                                            <br/>Class类调用示例：com.pnkx.quartz.task.PxTask.pxParams('px')
                                            <br/>参数说明：支持字符串，布尔类型，长整型，浮点型，整型
                                        </div>
                                    </template>
                                    <el-icon><QuestionFilled /></el-icon>
                                </el-tooltip>
                            </template>
                            <el-input v-model="form.invokeTarget" placeholder="请输入调用目标字符串"/>
                        </el-form-item>
                    </el-col>
                    <el-col :span="12">
                        <el-form-item label="cron表达式" prop="cronExpression">
                            <el-input v-model="form.cronExpression" placeholder="请输入cron执行表达式"/>
                        </el-form-item>
                    </el-col>
                    <el-col :span="12">
                        <el-form-item label="是否并发" prop="concurrent">
                            <el-radio-group v-model="form.concurrent" size="small">
                                <el-radio-button label="0">允许</el-radio-button>
                                <el-radio-button label="1">禁止</el-radio-button>
                            </el-radio-group>
                        </el-form-item>
                    </el-col>
                    <el-col :span="24">
                        <el-form-item label="错误策略" prop="misfirePolicy">
                            <el-radio-group v-model="form.misfirePolicy" size="small">
                                <el-radio-button label="1">立即执行</el-radio-button>
                                <el-radio-button label="2">执行一次</el-radio-button>
                                <el-radio-button label="3">放弃执行</el-radio-button>
                            </el-radio-group>
                        </el-form-item>
                    </el-col>
                    <el-col :span="24">
                        <el-form-item label="状态">
                            <el-radio-group v-model="form.status">
                                <el-radio
                                    v-for="dict in statusOptions"
                                    :key="dict.dictValue"
                                    :label="dict.dictValue"
                                >{{ dict.dictLabel }}
                                </el-radio>
                            </el-radio-group>
                        </el-form-item>
                    </el-col>
                </el-row>
            </el-form>
            <template #footer>
                <div class="dialog-footer">
                    <el-button type="primary" @click="submitForm">确 定</el-button>
                    <el-button @click="cancel">取 消</el-button>
                </div>
            </template>
        </el-dialog>

        <!-- 任务日志详细 -->
        <el-dialog title="任务详细" v-model="openView" width="700px" append-to-body>
            <el-form ref="form" :model="form" label-width="120px" size="small">
                <el-row>
                    <el-col :span="12">
                        <el-form-item label="任务编号：">{{ form.jobId }}</el-form-item>
                        <el-form-item label="任务名称：">{{ form.jobName }}</el-form-item>
                    </el-col>
                    <el-col :span="12">
                        <el-form-item label="任务分组：">{{ jobGroupFormat(form) }}</el-form-item>
                        <el-form-item label="创建时间：">{{ form.createTime }}</el-form-item>
                    </el-col>
                    <el-col :span="12">
                        <el-form-item label="cron表达式：">{{ form.cronExpression }}</el-form-item>
                    </el-col>
                    <el-col :span="12">
                        <el-form-item label="下次执行时间：">{{ parseTime(form.nextValidTime) }}</el-form-item>
                    </el-col>
                    <el-col :span="24">
                        <el-form-item label="调用目标方法：">{{ form.invokeTarget }}</el-form-item>
                    </el-col>
                    <el-col :span="12">
                        <el-form-item label="任务状态：">
                            <div v-if="form.status == 0">正常</div>
                            <div v-else-if="form.status == 1">失败</div>
                        </el-form-item>
                    </el-col>
                    <el-col :span="12">
                        <el-form-item label="是否并发：">
                            <div v-if="form.concurrent == 0">允许</div>
                            <div v-else-if="form.concurrent == 1">禁止</div>
                        </el-form-item>
                    </el-col>
                    <el-col :span="12">
                        <el-form-item label="执行策略：">
                            <div v-if="form.misfirePolicy == 0">默认策略</div>
                            <div v-else-if="form.misfirePolicy == 1">立即执行</div>
                            <div v-else-if="form.misfirePolicy == 2">执行一次</div>
                            <div v-else-if="form.misfirePolicy == 3">放弃执行</div>
                        </el-form-item>
                    </el-col>
                </el-row>
            </el-form>
            <template #footer>
                <div class="dialog-footer">
                    <el-button @click="openView = false">关 闭</el-button>
                </div>
            </template>
        </el-dialog>
    </div>
</template>

<script>
import {listJob, getJob, delJob, addJob, updateJob, exportJob, runJob, changeJobStatus} from "@/api/monitor/job";
import {useNarrowScreen} from "@/composables/useNarrowScreen";

export default {
    name: "Job",
    setup() {
        const { isNarrow } = useNarrowScreen(992);
        return { isNarrow };
    },
    watch: {
        isNarrow() {
            this.$nextTick(() => {
                this.$refs.jobTableRef?.doLayout?.();
            });
        }
    },
    data() {
        return {
            // 遮罩层
            loading: true,
            listError: "",
            // 选中数组
            ids: [],
            // 非单个禁用
            single: true,
            // 非多个禁用
            multiple: true,
            // 显示搜索条件
            showSearch: true,
            // 总条数
            total: 0,
            // 定时任务表格数据
            jobList: [],
            // 弹出层标题
            title: "",
            // 是否显示弹出层
            open: false,
            // 是否显示详细弹出层
            openView: false,
            // 任务组名字典
            jobGroupOptions: [],
            // 状态字典
            statusOptions: [],
            // 查询参数
            queryParams: {
                pageNum: 1,
                pageSize: 10,
                jobName: undefined,
                jobGroup: undefined,
                status: undefined
            },
            // 表单参数
            form: {},
            // 表单校验
            rules: {
                jobName: [
                    {required: true, message: "任务名称不能为空", trigger: "blur"}
                ],
                invokeTarget: [
                    {required: true, message: "调用目标字符串不能为空", trigger: "blur"}
                ],
                cronExpression: [
                    {required: true, message: "cron执行表达式不能为空", trigger: "blur"}
                ]
            }
        };
    },
    created() {
        this.getList();
        this.getDicts("sys_job_group").then(response => {
            this.jobGroupOptions = response.data;
        });
        this.getDicts("sys_job_status").then(response => {
            this.statusOptions = response.data;
        });
    },
    methods: {
        /** 查询定时任务列表 */
        getList() {
            this.loading = true;
            this.listError = "";
            listJob(this.queryParams).then(response => {
                this.jobList = response.rows || [];
                this.total = response.total || 0;
                this.loading = false;
            }).catch(() => {
                this.loading = false;
                this.listError = "定时任务列表加载失败，请稍后重试";
            });
        },
        // 任务组名字典翻译
        jobGroupFormat(row, column) {
            return this.selectDictLabel(this.jobGroupOptions, row.jobGroup);
        },
        // 状态字典翻译
        statusFormat(row, column) {
            return this.selectDictLabel(this.statusOptions, row.status);
        },
        // 取消按钮
        cancel() {
            this.open = false;
            this.reset();
        },
        // 表单重置
        reset() {
            this.form = {
                jobId: undefined,
                jobName: undefined,
                jobGroup: undefined,
                invokeTarget: undefined,
                cronExpression: undefined,
                misfirePolicy: 1,
                concurrent: 1,
                status: "0"
            };
            this.resetForm("form");
        },
        /** 搜索按钮操作 */
        handleQuery() {
            this.queryParams.pageNum = 1;
            this.getList();
        },
        /** 重置按钮操作 */
        resetQuery() {
            this.resetForm("queryForm");
            this.handleQuery();
        },
        // 多选框选中数据
        handleSelectionChange(selection) {
            this.ids = selection.map(item => item.jobId);
            this.single = selection.length != 1;
            this.multiple = !selection.length;
        },
        // 任务状态修改
        handleStatusChange(row) {
            let text = row.status === "0" ? "启用" : "停用";
            this.$confirm('确认要"' + text + '""' + row.jobName + '"任务吗?', "警告", {
                confirmButtonText: "确定",
                cancelButtonText: "取消",
                type: "warning"
            }).then(function () {
                return changeJobStatus(row.jobId, row.status);
            }).then(() => {
                this.msgSuccess(text + "成功");
            }).catch(function () {
                row.status = row.status === "0" ? "1" : "0";
            });
        },
        /* 立即执行一次 */
        handleRun(row) {
            this.$confirm('高危操作：确认要立即执行一次「' + row.jobName + '」定时任务吗？将立即触发后端任务逻辑。', "立即执行任务确认", {
                confirmButtonText: "确认执行",
                cancelButtonText: "取消",
                type: "warning",
                confirmButtonClass: "el-button--danger"
            }).then(function () {
                return runJob(row.jobId, row.jobGroup);
            }).then(() => {
                this.msgSuccess("执行成功");
            }).catch(() => {});
        },
        /** 任务详细信息 */
        handleView(row) {
            getJob(row.jobId).then(response => {
                this.form = response.data;
                this.openView = true;
            });
        },
        /** 任务日志列表查询 */
        handleJobLog() {
            this.$router.push("/job/log");
        },
        /** 新增按钮操作 */
        handleAdd() {
            this.reset();
            this.open = true;
            this.title = "添加任务";
        },
        /** 修改按钮操作 */
        handleUpdate(row) {
            this.reset();
            const jobId = row.jobId || this.ids;
            getJob(jobId).then(response => {
                this.form = response.data;
                this.open = true;
                this.title = "修改任务";
            });
        },
        /** 提交按钮 */
        submitForm: function () {
            this.$refs["form"].validate(valid => {
                if (valid) {
                    if (this.form.jobId != undefined) {
                        updateJob(this.form).then(response => {
                            this.msgSuccess("修改成功");
                            this.open = false;
                            this.getList();
                        });
                    } else {
                        addJob(this.form).then(response => {
                            this.msgSuccess("新增成功");
                            this.open = false;
                            this.getList();
                        });
                    }
                }
            });
        },
        /** 删除按钮操作 */
        handleDelete(row) {
            const jobIds = row.jobId || this.ids;
            this.$confirm('是否确认删除定时任务编号为"' + jobIds + '"的数据项?', "警告", {
                confirmButtonText: "确定",
                cancelButtonText: "取消",
                type: "warning"
            }).then(function () {
                return delJob(jobIds);
            }).then(() => {
                this.getList();
                this.msgSuccess("删除成功");
            })
        },
        /** 导出按钮操作 */
        handleExport() {
            const queryParams = this.queryParams;
            this.$confirm("是否确认导出所有定时任务数据项?", "警告", {
                confirmButtonText: "确定",
                cancelButtonText: "取消",
                type: "warning"
            }).then(function () {
                return exportJob(queryParams);
            }).then(response => {
                this.download(response.msg);
            })
        }
    }
};
</script>

<style lang="scss" scoped>
@import "@/assets/styles/mixin.scss";

.app-container {
    @include adaptive-table-layout(130px);
    padding: var(--space-4);
    background: var(--bg-body);
}

/* Search form */
::v-deep .el-form--inline .el-form-item {
    margin-right: var(--space-4);
}

/* Toolbar buttons */
.mb8 {
    margin-bottom: var(--space-2);
}

/* Table styling */
::v-deep .el-table {
    background: var(--bg-card);
    border-radius: var(--radius-lg);
    overflow: hidden;
    box-shadow: var(--shadow-sm);
    border: 1px solid var(--border-primary);

    th {
        background: var(--bg-hover);
        color: var(--text-primary);
        font-weight: var(--font-semibold);
        font-size: var(--text-sm);
    }

    td {
        color: var(--text-secondary);
        font-size: var(--text-sm);
    }
}

/* Dialog styling */
::v-deep .el-dialog {
    border-radius: var(--radius-xl);
    box-shadow: var(--shadow-lg);

    .el-dialog__header {
        border-bottom: 1px solid var(--border-primary);
        padding: var(--space-4) var(--space-6);
    }

    .el-dialog__body {
        padding: var(--space-6);
    }

    .el-dialog__footer {
        border-top: 1px solid var(--border-primary);
        padding: var(--space-4) var(--space-6);
    }
}
</style>
