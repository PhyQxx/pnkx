<template>
    <div class="app-container pnkx-p1-page">
        <header class="pnkx-page-head">
            <div class="pnkx-page-head__copy">
                <h1 class="pnkx-page-head__title">参数设置</h1>
                <p class="pnkx-page-head__desc">管理系统运行参数；密钥、口令等敏感参数值默认脱敏展示，清理缓存需二次确认</p>
            </div>
            <div class="pnkx-page-head__actions">
                <el-button type="primary" icon="Plus" size="small" @click="handleAdd" v-hasPermi="['system:config:add']">新增参数</el-button>
                <el-button type="danger" plain icon="Refresh" size="small" @click="handleClearCache" v-hasPermi="['system:config:remove']">清理缓存</el-button>
            </div>
        </header>

        <el-form :model="queryParams" ref="queryForm" :inline="true" v-show="showSearch" label-width="68px">
            <el-form-item label="参数名称" prop="configName">
                <el-input
                    v-model="queryParams.configName"
                    placeholder="请输入参数名称"
                    clearable
                    size="small"
                    style="width: 240px"
                    @keyup.enter="handleQuery"
                />
            </el-form-item>
            <el-form-item label="参数键名" prop="configKey">
                <el-input
                    v-model="queryParams.configKey"
                    placeholder="请输入参数键名"
                    clearable
                    size="small"
                    style="width: 240px"
                    @keyup.enter="handleQuery"
                />
            </el-form-item>
            <el-form-item label="系统内置" prop="configType">
                <el-select v-model="queryParams.configType" placeholder="系统内置" clearable size="small">
                    <el-option
                        v-for="dict in typeOptions"
                        :key="dict.dictValue"
                        :label="dict.dictLabel"
                        :value="dict.dictValue"
                    />
                </el-select>
            </el-form-item>
            <el-form-item label="创建时间">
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
                    type="primary"
                                        icon="Plus"
                    size="small"
                    @click="handleAdd"
                    v-hasPermi="['system:config:add']"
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
                    v-hasPermi="['system:config:edit']"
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
                    v-hasPermi="['system:config:remove']"
                >删除
                </el-button>
            </el-col>
            <el-col :span="1.5">
                <el-button
                    type="warning"
                                        icon="Download"
                    size="small"
                    @click="handleExport"
                    v-hasPermi="['system:config:export']"
                >导出
                </el-button>
            </el-col>
            <el-col :span="1.5">
                <el-button
                    type="danger"
                                        icon="Refresh"
                    size="small"
                    @click="handleClearCache"
                    v-hasPermi="['system:config:remove']"
                >清理缓存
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
            <el-table ref="configTableRef" v-loading="loading" :data="configList" @selection-change="handleSelectionChange">
                <el-table-column type="selection" width="50" align="center"/>
                <el-table-column v-if="!isNarrow" label="参数主键" align="center" prop="configId" width="84"/>
                <el-table-column label="参数名称" align="center" prop="configName" min-width="130" :show-overflow-tooltip="true"/>
                <el-table-column label="参数键名" align="center" prop="configKey" min-width="150" :show-overflow-tooltip="true"/>
                <el-table-column label="参数键值" align="center" prop="configValue" min-width="170">
                    <template v-slot="scope">
                        <div class="config-value-cell">
                            <span
                                class="config-value-text"
                                :class="{ 'is-masked': isSensitiveConfig(scope.row) && !isRowRevealed(scope.row) }"
                            >{{ formatConfigValue(scope.row) }}</span>
                            <el-button
                                v-if="isSensitiveConfig(scope.row)"
                                size="small"
                                link
                                type="primary"
                                class="config-reveal-btn"
                                :aria-label="isRowRevealed(scope.row) ? '隐藏明文' : '显示明文'"
                                @click="toggleRevealRow(scope.row)"
                            >{{ isRowRevealed(scope.row) ? '隐藏' : '明文' }}</el-button>
                        </div>
                    </template>
                </el-table-column>
                <el-table-column v-if="!isNarrow" label="参数类型" align="center" prop="configType" :formatter="typeFormat" width="90"/>
                <el-table-column v-if="!isNarrow" label="备注" align="center" prop="remark" min-width="120" :show-overflow-tooltip="true"/>
                <el-table-column v-if="!isNarrow" label="创建时间" align="center" prop="createTime" width="164">
                    <template v-slot="scope">
                        <span>{{ parseTime(scope.row.createTime) }}</span>
                    </template>
                </el-table-column>
                <el-table-column label="操作" align="center" width="136" class-name="small-padding fixed-width">
                    <template v-slot="scope">
                        <div class="pnkx-row-actions">
                            <el-button
                                size="small"
                                link
                                type="primary"
                                icon="Edit"
                                @click="handleUpdate(scope.row)"
                                v-hasPermi="['system:config:edit']"
                            >修改</el-button>
                            <el-button
                                size="small"
                                link
                                type="danger"
                                icon="Delete"
                                @click="handleDelete(scope.row)"
                                v-hasPermi="['system:config:remove']"
                            >删除</el-button>
                        </div>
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

        <!-- 添加或修改参数配置对话框 -->
        <el-dialog :close-on-click-modal="false" :title="title" v-model="open" append-to-body width="60vw">
            <el-form ref="form" :model="form" :rules="rules" label-width="80px">
                <el-form-item label="参数名称" prop="configName">
                    <el-input v-model="form.configName" placeholder="请输入参数名称"/>
                </el-form-item>
                <el-form-item label="参数键名" prop="configKey">
                    <el-input v-model="form.configKey" placeholder="请输入参数键名"/>
                </el-form-item>
                <el-form-item label="参数键值" prop="configValue">
                    <el-input v-model="form.configValue"
                              type="textarea"
                              :autosize="{ minRows: 2, maxRows: 4}"
                              placeholder="请输入参数键值"/>
                </el-form-item>
                <el-form-item label="参数类型" prop="configType">
                    <el-radio-group v-model="form.configType">
                        <el-radio
                            v-for="dict in typeOptions"
                            :key="dict.dictValue"
                            :label="dict.dictValue"
                        >{{ dict.dictLabel }}
                        </el-radio>
                    </el-radio-group>
                </el-form-item>
                <el-form-item label="备注" prop="remark">
                    <el-input v-model="form.remark" type="textarea" placeholder="请输入内容"/>
                </el-form-item>
            </el-form>
            <template #footer>
                <div class="dialog-footer">
                    <el-button type="primary" @click="submitForm">确 定</el-button>
                    <el-button @click="cancel">取 消</el-button>
                </div>
            </template>
        </el-dialog>
    </div>
</template>

<script>
import {listConfig, getConfig, delConfig, addConfig, updateConfig, exportConfig, clearCache} from "@/api/system/config";
import {useNarrowScreen} from "@/composables/useNarrowScreen";

const SENSITIVE_KEY_PATTERN = /(secret|token|password|passwd|pwd|apikey|api_key|accesskey|access_key|private|credential|signkey|auth|密钥|口令|密码)/i;

export default {
    name: "Config",
    setup() {
        const { isNarrow } = useNarrowScreen(992);
        return { isNarrow };
    },
    watch: {
        isNarrow() {
            this.$nextTick(() => {
                this.$refs.configTableRef?.doLayout?.();
            });
        }
    },
    data() {
        return {
            // 遮罩层
            loading: true,
            listError: "",
            revealedRowIds: {},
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
            // 参数表格数据
            configList: [],
            // 弹出层标题
            title: "",
            // 是否显示弹出层
            open: false,
            // 类型数据字典
            typeOptions: [],
            // 日期范围
            dateRange: [],
            // 查询参数
            queryParams: {
                pageNum: 1,
                pageSize: 10,
                configName: undefined,
                configKey: undefined,
                configType: undefined
            },
            // 表单参数
            form: {},
            // 表单校验
            rules: {
                configName: [
                    {required: true, message: "参数名称不能为空", trigger: "blur"}
                ],
                configKey: [
                    {required: true, message: "参数键名不能为空", trigger: "blur"}
                ],
                configValue: [
                    {required: true, message: "参数键值不能为空", trigger: "blur"}
                ]
            }
        };
    },
    created() {
        this.getList();
        this.getDicts("sys_config_type").then(response => {
            this.typeOptions = response.data;
        });
    },
    methods: {
        isSensitiveConfig(row) {
            if (!row) return false;
            const text = `${row.configKey || ''} ${row.configName || ''}`;
            return SENSITIVE_KEY_PATTERN.test(text);
        },
        isRowRevealed(row) {
            return Boolean(row && this.revealedRowIds[row.configId]);
        },
        toggleRevealRow(row) {
            if (!row) return;
            this.revealedRowIds = {
                ...this.revealedRowIds,
                [row.configId]: !this.revealedRowIds[row.configId]
            };
        },
        formatConfigValue(row) {
            const raw = row && row.configValue != null ? String(row.configValue) : '';
            if (!raw) return '-';
            if (!this.isSensitiveConfig(row) || this.isRowRevealed(row)) return raw;
            if (raw.length <= 6) return '••••••';
            return `${raw.slice(0, 3)}••••••${raw.slice(-3)}`;
        },
        /** 查询参数列表 */
        getList() {
            this.loading = true;
            this.listError = "";
            listConfig(this.addDateRange(this.queryParams, this.dateRange)).then(response => {
                    this.configList = response.rows || [];
                    this.total = response.total || 0;
                    this.loading = false;
                }
            ).catch(() => {
                this.loading = false;
                this.listError = "参数列表加载失败，请稍后重试";
            });
        },
        // 参数系统内置字典翻译
        typeFormat(row, column) {
            return this.selectDictLabel(this.typeOptions, row.configType);
        },
        // 取消按钮
        cancel() {
            this.open = false;
            this.reset();
        },
        // 表单重置
        reset() {
            this.form = {
                configId: undefined,
                configName: undefined,
                configKey: undefined,
                configValue: undefined,
                configType: "Y",
                remark: undefined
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
            this.dateRange = [];
            this.resetForm("queryForm");
            this.handleQuery();
        },
        /** 新增按钮操作 */
        handleAdd() {
            this.reset();
            this.open = true;
            this.title = "添加参数";
        },
        // 多选框选中数据
        handleSelectionChange(selection) {
            this.ids = selection.map(item => item.configId)
            this.single = selection.length != 1
            this.multiple = !selection.length
        },
        /** 修改按钮操作 */
        handleUpdate(row) {
            this.reset();
            setTimeout(() => {
            }, 500)
            const configId = row.configId || this.ids
            getConfig(configId).then(response => {
                this.form = response.data;
                this.open = true;
                this.title = "修改参数";
            });
        },
        /** 提交按钮 */
        submitForm: function () {
            this.$refs["form"].validate(valid => {
                if (valid) {
                    if (this.form.configId !== undefined) {
                        updateConfig(this.form).then(response => {
                            this.msgSuccess("修改成功");
                            this.open = false;
                            this.getList();
                        });
                    } else {
                        addConfig(this.form).then(response => {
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
            const configIds = row.configId || this.ids;
            this.$confirm('是否确认删除参数编号为"' + configIds + '"的数据项?', "警告", {
                confirmButtonText: "确定",
                cancelButtonText: "取消",
                type: "warning"
            }).then(function () {
                return delConfig(configIds);
            }).then(() => {
                this.getList();
                this.msgSuccess("删除成功");
            })
        },
        /** 导出按钮操作 */
        handleExport() {
            const queryParams = this.queryParams;
            this.$confirm('是否确认导出所有参数数据项?', "警告", {
                confirmButtonText: "确定",
                cancelButtonText: "取消",
                type: "warning"
            }).then(function () {
                return exportConfig(queryParams);
            }).then(response => {
                this.download(response.msg);
            })
        },
        /** 清理缓存按钮操作 */
        handleClearCache() {
            this.$confirm('高危操作：确认清理系统参数缓存吗？清理后将立即重新从数据库加载全部系统参数。', '清理缓存确认', {
                confirmButtonText: '确认清理',
                cancelButtonText: '取消',
                type: 'warning',
                confirmButtonClass: 'el-button--danger'
            }).then(() => clearCache()).then(() => {
                this.msgSuccess("清理成功");
            }).catch(() => {});
        }
    }
};
</script>

<style lang="scss" scoped>
.app-container {
  padding: var(--space-5);
  background: var(--pnkx-bg);
}

.config-value-cell {
  display: inline-flex;
  align-items: center;
  justify-content: center;
  gap: 6px;
  max-width: 100%;
}

.config-value-text {
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
  max-width: 160px;

  &.is-masked {
    font-family: var(--font-mono, monospace);
    color: var(--pnkx-text-secondary);
    letter-spacing: 0.04em;
  }
}

.config-reveal-btn {
  flex-shrink: 0;
  padding: 0 2px;
}

::v-deep .el-form--inline .el-form-item {
  margin-right: var(--space-4);
}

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

  .el-table__row:hover > td {
    background: var(--bg-hover);
    transition: background var(--duration-fast) var(--ease-default);
  }
}

::v-deep .el-table::before {
  display: none;
}

::v-deep .cell {
  display: -webkit-box;
  -webkit-box-orient: vertical;
  -webkit-line-clamp: 3;
  overflow: hidden;
}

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

::v-deep .el-button {
  border-radius: var(--radius-md);
  font-size: var(--text-sm);
  transition: all var(--duration-fast) var(--ease-default);

  &:hover {
    transform: translateY(-1px);
    box-shadow: var(--shadow-sm);
  }
}

::v-deep .el-input__inner,
::v-deep .el-textarea__inner {
  border-radius: var(--radius-md);
  border-color: var(--border-primary);
  transition: border-color var(--duration-fast) var(--ease-default),
              box-shadow var(--duration-fast) var(--ease-default);

  &:focus {
    border-color: var(--color-primary);
    box-shadow: 0 0 0 3px rgba(var(--color-primary), 0.1);
  }
}

.mb8 {
  margin-bottom: var(--space-2);
}
</style>
