<template>
    <div class="app-container pnkx-p1-page">
        <header class="pnkx-page-head">
            <div class="pnkx-page-head__copy">
                <h1 class="pnkx-page-head__title">登录日志</h1>
                <p class="pnkx-page-head__desc">审计账号登录成功与异常记录；合并展示登录 IP 与归属地，清空日志需二次确认</p>
            </div>
            <div class="pnkx-page-head__actions">
                <el-button type="danger" plain icon="Delete" size="small" @click="handleClean" v-hasPermi="['monitor:logininfor:remove']">清空日志</el-button>
            </div>
        </header>

        <el-form :model="queryParams" ref="queryForm" :inline="true" v-show="showSearch" label-width="68px">
            <el-form-item label="登录地址" prop="ipaddr">
                <el-input
                    v-model="queryParams.ipaddr"
                    placeholder="请输入登录地址"
                    clearable
                    style="width: 240px;"
                    size="small"
                    @keyup.enter="handleQuery"
                />
            </el-form-item>
            <el-form-item label="用户名称" prop="userName">
                <el-input
                    v-model="queryParams.userName"
                    placeholder="请输入用户名称"
                    clearable
                    style="width: 240px;"
                    size="small"
                    @keyup.enter="handleQuery"
                />
            </el-form-item>
            <el-form-item label="状态" prop="status">
                <el-select
                    v-model="queryParams.status"
                    placeholder="登录状态"
                    clearable
                    size="small"
                    style="width: 240px"
                >
                    <el-option
                        v-for="dict in statusOptions"
                        :key="dict.dictValue"
                        :label="dict.dictLabel"
                        :value="dict.dictValue"
                    />
                </el-select>
            </el-form-item>
            <el-form-item label="登录时间">
                <el-date-picker
                    v-model="dateRange"
                    size="small"
                    style="width: 240px"
                    value-format="YYYY-MM-DD"
                    type="daterange"
                    range-separator="-"
                    start-placeholder="开始日期"
                    end-placeholder="结束日期"
                ></el-date-picker>
            </el-form-item>
            <el-form-item>
                <el-button type="primary" icon="Search" size="small" @click="handleQuery">搜索</el-button>
                <el-button icon="Refresh" size="small" @click="resetQuery">重置</el-button>
            </el-form-item>
        </el-form>

        <el-row :gutter="10" class="mb8">
            <el-col :span="1.5">
                <el-button
                    type="danger"
                                        icon="Delete"
                    size="small"
                    :disabled="multiple"
                    @click="handleDelete"
                    v-hasPermi="['monitor:logininfor:remove']"
                >删除
                </el-button>
            </el-col>
            <el-col :span="1.5">
                <el-button
                    type="danger"
                                        icon="Delete"
                    size="small"
                    @click="handleClean"
                    v-hasPermi="['monitor:logininfor:remove']"
                >清空
                </el-button>
            </el-col>
            <el-col :span="1.5">
                <el-button
                    type="warning"
                                        icon="Download"
                    size="small"
                    @click="handleExport"
                    v-hasPermi="['system:logininfor:export']"
                >导出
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
            <el-table ref="logininforTableRef" v-loading="loading" :data="list" @selection-change="handleSelectionChange">
                <el-table-column type="selection" width="50" align="center"/>
                <el-table-column v-if="!isNarrow" label="访问编号" align="center" prop="infoId" width="84"/>
                <el-table-column label="用户名称" align="center" prop="userName" min-width="96"/>
                <el-table-column label="登录地址 / 归属地" align="center" min-width="170" :show-overflow-tooltip="true">
                    <template v-slot="scope">
                        <span>{{ scope.row.ipaddr }}</span>
                        <span v-if="scope.row.loginLocation" class="ip-loc"> · {{ scope.row.loginLocation }}</span>
                    </template>
                </el-table-column>
                <el-table-column v-if="!isNarrow" label="浏览器" align="center" prop="browser" width="110"/>
                <el-table-column v-if="!isNarrow" label="操作系统" align="center" prop="os" width="100"/>
                <el-table-column label="登录状态" align="center" prop="status" width="84">
                    <template v-slot="scope">
                        <el-tag size="small" :type="String(scope.row.status) === '0' ? 'success' : 'danger'">
                            {{ statusFormat(scope.row) || (String(scope.row.status) === '0' ? '成功' : '失败') }}
                        </el-tag>
                    </template>
                </el-table-column>
                <el-table-column v-if="!isNarrow" label="操作信息" align="center" prop="msg" min-width="120" show-overflow-tooltip/>
                <el-table-column label="登录日期" align="center" prop="loginTime" width="164">
                    <template v-slot="scope">
                        <span>{{ parseTime(scope.row.loginTime) }}</span>
                    </template>
                </el-table-column>
            </el-table>
        </div>

        <pagination
            v-show="total>0"
            :total="total"
            v-model:page="queryParams.pageNum"
            v-model:limit="queryParams.pageSize"
            @pagination="getList"
        />
    </div>
</template>

<script>
import {list, delLogininfor, cleanLogininfor, exportLogininfor} from "@/api/monitor/logininfor";
import {useNarrowScreen} from "@/composables/useNarrowScreen";

export default {
    name: "Logininfor",
    setup() {
        const { isNarrow } = useNarrowScreen(992);
        return { isNarrow };
    },
    watch: {
        isNarrow() {
            this.$nextTick(() => {
                this.$refs.logininforTableRef?.doLayout?.();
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
            // 非多个禁用
            multiple: true,
            // 显示搜索条件
            showSearch: true,
            // 总条数
            total: 0,
            // 表格数据
            list: [],
            // 状态数据字典
            statusOptions: [],
            // 日期范围
            dateRange: [],
            // 查询参数
            queryParams: {
                pageNum: 1,
                pageSize: 10,
                ipaddr: undefined,
                userName: undefined,
                status: undefined
            }
        };
    },
    created() {
        this.getList();
        this.getDicts("sys_common_status").then(response => {
            this.statusOptions = response.data;
        });
    },
    methods: {
        /** 查询登录日志列表 */
        getList() {
            this.loading = true;
            this.listError = "";
            list(this.addDateRange(this.queryParams, this.dateRange)).then(response => {
                    this.list = response.rows || [];
                    this.total = response.total || 0;
                    this.loading = false;
                }
            ).catch(() => {
                this.loading = false;
                this.listError = "登录日志加载失败，请稍后重试";
            });
        },
        // 登录状态字典翻译
        statusFormat(row, column) {
            return this.selectDictLabel(this.statusOptions, row.status);
        },
        /** 搜索按钮操作 */
        handleQuery() {
            this.queryParams.pageNum = 1;
            this.getList();
        },
        /** 重置按钮操作 */
        resetQuery() {
            this.dateRange = [];
            this.resetForm("queryForm");
            this.handleQuery();
        },
        // 多选框选中数据
        handleSelectionChange(selection) {
            this.ids = selection.map(item => item.infoId)
            this.multiple = !selection.length
        },
        /** 删除按钮操作 */
        handleDelete(row) {
            const infoIds = row.infoId || this.ids;
            this.$confirm('是否确认删除访问编号为"' + infoIds + '"的数据项?', "警告", {
                confirmButtonText: "确定",
                cancelButtonText: "取消",
                type: "warning"
            }).then(function () {
                return delLogininfor(infoIds);
            }).then(() => {
                this.getList();
                this.msgSuccess("删除成功");
            })
        },
        /** 清空按钮操作 */
        handleClean() {
            this.$confirm('高危操作：是否确认清空全部登录日志？此操作不可撤销。', "清空日志确认", {
                confirmButtonText: "确认清空",
                cancelButtonText: "取消",
                type: "warning",
                confirmButtonClass: "el-button--danger"
            }).then(function () {
                return cleanLogininfor();
            }).then(() => {
                this.getList();
                this.msgSuccess("清空成功");
            }).catch(() => {});
        },
        /** 导出按钮操作 */
        handleExport() {
            const queryParams = this.queryParams;
            this.$confirm('是否确认导出所有操作日志数据项?', "警告", {
                confirmButtonText: "确定",
                cancelButtonText: "取消",
                type: "warning"
            }).then(function () {
                return exportLogininfor(queryParams);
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
  background: var(--bg-body);
}

/* Search form */
::v-deep .el-form--inline .el-form-item {
    margin-right: var(--space-4);
    margin-bottom: var(--space-4);
}

::v-deep .el-form--inline .el-form-item__label {
    font-size: var(--text-sm);
    color: var(--text-secondary);
}

::v-deep .el-form--inline .el-input__inner,
::v-deep .el-select .el-input__inner {
    border-radius: var(--radius-sm);
    border-color: var(--border-primary);
    transition: border-color var(--duration-fast) var(--ease-default),
                box-shadow var(--duration-fast) var(--ease-default);
}

::v-deep .el-form--inline .el-input__inner:focus,
::v-deep .el-select .el-input__inner:focus {
    border-color: var(--color-primary);
    box-shadow: 0 0 0 2px rgba(var(--color-primary), 0.1);
}

/* Toolbar buttons */
.mb8 {
    margin-bottom: var(--space-4);
}

::v-deep .el-button {
    border-radius: var(--radius-sm);
    font-size: var(--text-sm);
    transition: all var(--duration-fast) var(--ease-default);
}

/* Table styling */
::v-deep .el-table {
    border-radius: var(--radius-md);
    overflow: hidden;
    border: 1px solid var(--border-primary);
}

::v-deep .el-table th {
    background: var(--bg-body);
    color: var(--text-primary);
    font-weight: var(--font-semibold);
    font-size: var(--text-sm);
    padding: var(--space-3) 0;
}

::v-deep .el-table td {
    color: var(--text-secondary);
    font-size: var(--text-sm);
    padding: var(--space-3) 0;
}

::v-deep .el-table--enable-row-hover .el-table__body tr:hover > td {
    background: var(--bg-hover);
    transition: background-color var(--duration-fast) var(--ease-default);
}

::v-deep .el-table__body tr {
    transition: background-color var(--duration-fast) var(--ease-default);
}

/* Pagination */
::v-deep .el-pagination {
    margin-top: var(--space-4);
    padding: var(--space-2) 0;
}
</style>
