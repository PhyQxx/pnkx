<template>
    <div class="app-container pnkx-p1-page">
        <header class="pnkx-page-head">
            <div class="pnkx-page-head__copy">
                <h1 class="pnkx-page-head__title">代码生成</h1>
                <p class="pnkx-page-head__desc">导入数据表结构、预览前后端模板代码并按需同步或生成代码包</p>
            </div>
            <div class="pnkx-page-head__actions">
                <el-button icon="Upload" size="small" @click="openImportTable" v-hasPermi="['tool:gen:import']">导入表</el-button>
                <el-button type="primary" icon="Download" size="small" @click="handleGenTable" v-hasPermi="['tool:gen:code']">生成代码</el-button>
            </div>
        </header>

        <el-form :model="queryParams" ref="queryForm" :inline="true" v-show="showSearch" label-width="68px">
            <el-form-item label="表名称" prop="tableName">
                <el-input
                    v-model="queryParams.tableName"
                    placeholder="请输入表名称"
                    clearable
                    size="small"
                    @keyup.enter="handleQuery"
                />
            </el-form-item>
            <el-form-item label="表描述" prop="tableComment">
                <el-input
                    v-model="queryParams.tableComment"
                    placeholder="请输入表描述"
                    clearable
                    size="small"
                    @keyup.enter="handleQuery"
                />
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
                                        icon="Download"
                    size="small"
                    @click="handleGenTable"
                    v-hasPermi="['tool:gen:code']"
                >生成
                </el-button>
            </el-col>
            <el-col :span="1.5">
                <el-button
                    type="info"
                                        icon="Upload"
                    size="small"
                    @click="openImportTable"
                    v-hasPermi="['tool:gen:import']"
                >导入
                </el-button>
            </el-col>
            <el-col :span="1.5">
                <el-button
                    type="success"
                                        icon="Edit"
                    size="small"
                    :disabled="single"
                    @click="handleEditTable"
                    v-hasPermi="['tool:gen:edit']"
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
                    v-hasPermi="['tool:gen:remove']"
                >删除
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
            <el-table ref="genTableRef" v-loading="loading" :data="tableList" @selection-change="handleSelectionChange">
                <el-table-column type="selection" align="center" width="50"></el-table-column>
                <el-table-column v-if="!isNarrow" label="序号" type="index" width="50" align="center">
                    <template v-slot="scope">
                        <span>{{ (queryParams.pageNum - 1) * queryParams.pageSize + scope.$index + 1 }}</span>
                    </template>
                </el-table-column>
                <el-table-column
                    label="表名称"
                    align="center"
                    prop="tableName"
                    :show-overflow-tooltip="true"
                    min-width="120"
                />
                <el-table-column
                    label="表描述"
                    align="center"
                    prop="tableComment"
                    :show-overflow-tooltip="true"
                    min-width="120"
                />
                <el-table-column
                    v-if="!isNarrow"
                    label="实体"
                    align="center"
                    prop="className"
                    :show-overflow-tooltip="true"
                    min-width="110"
                />
                <el-table-column v-if="!isNarrow" label="创建时间" align="center" prop="createTime" width="160"/>
                <el-table-column v-if="!isNarrow" label="更新时间" align="center" prop="updateTime" width="160"/>
                <el-table-column label="操作" align="center" width="300" class-name="small-padding fixed-width">
                    <template v-slot="scope">
                        <div class="pnkx-row-actions">
                            <el-button link type="primary" size="small" icon="View" @click="handlePreview(scope.row)" v-hasPermi="['tool:gen:preview']">预览</el-button>
                            <el-button link type="primary" size="small" icon="Edit" @click="handleEditTable(scope.row)" v-hasPermi="['tool:gen:edit']">编辑</el-button>
                            <el-button link type="danger" size="small" icon="Delete" @click="handleDelete(scope.row)" v-hasPermi="['tool:gen:remove']">删除</el-button>
                            <el-button link type="primary" size="small" icon="Refresh" @click="handleSynchDb(scope.row)" v-hasPermi="['tool:gen:edit']">同步</el-button>
                            <el-button link type="primary" size="small" icon="Download" @click="handleGenTable(scope.row)" v-hasPermi="['tool:gen:code']">生成</el-button>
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
        <!-- 预览界面 -->
        <el-dialog :title="preview.title" v-model="preview.open" width="80%" top="5vh" append-to-body>
            <el-tabs v-model="preview.activeName">
                <el-tab-pane
                    v-for="(value, key) in preview.data"
                    :label="key.substring(key.lastIndexOf('/')+1,key.indexOf('.vm'))"
                    :name="key.substring(key.lastIndexOf('/')+1,key.indexOf('.vm'))"
                    :key="key"
                >
                    <pre><code class="hljs" v-html="highlightedCode(value, key)"></code></pre>
                </el-tab-pane>
            </el-tabs>
        </el-dialog>
        <import-table ref="import" @ok="handleQuery"/>
    </div>
</template>

<script>
import {listTable, previewTable, delTable, genCode, synchDb} from "@/api/tool/gen";
import importTable from "./importTable.vue";
import {downLoadZip} from "@/utils/zipdownload";
import {useNarrowScreen} from "@/composables/useNarrowScreen";
import hljs from "highlight.js/lib/core";
import java from "highlight.js/lib/languages/java";
import xml from "highlight.js/lib/languages/xml";
import javascript from "highlight.js/lib/languages/javascript";
import sql from "highlight.js/lib/languages/sql";
import "highlight.js/styles/github.css";

hljs.registerLanguage("java", java);
hljs.registerLanguage("xml", xml);
hljs.registerLanguage("html", xml);
hljs.registerLanguage("vue", xml);
hljs.registerLanguage("javascript", javascript);
hljs.registerLanguage("sql", sql);

export default {
    name: "Gen",
    components: {importTable},
    setup() {
        const { isNarrow } = useNarrowScreen(992);
        return { isNarrow };
    },
    watch: {
        isNarrow() {
            this.$nextTick(() => {
                this.$refs.genTableRef?.doLayout?.();
            });
        }
    },
    data() {
        return {
            // 遮罩层
            loading: true,
            listError: "",
            // 唯一标识符
            uniqueId: "",
            // 选中数组
            ids: [],
            // 选中表数组
            tableNames: [],
            // 非单个禁用
            single: true,
            // 非多个禁用
            multiple: true,
            // 显示搜索条件
            showSearch: true,
            // 总条数
            total: 0,
            // 表数据
            tableList: [],
            // 日期范围
            dateRange: "",
            // 查询参数
            queryParams: {
                pageNum: 1,
                pageSize: 10,
                tableName: undefined,
                tableComment: undefined
            },
            // 预览参数
            preview: {
                open: false,
                title: "代码预览",
                data: {},
                activeName: "domain.java"
            }
        };
    },
    created() {
        this.getList();
    },
    activated() {
        const time = this.$route.query.t;
        if (time != null && time != this.uniqueId) {
            this.uniqueId = time;
            this.resetQuery();
        }
    },
    methods: {
        /** 查询表集合 */
        getList() {
            this.loading = true;
            this.listError = "";
            listTable(this.addDateRange(this.queryParams, this.dateRange)).then(response => {
                    this.tableList = response.rows || [];
                    this.total = response.total || 0;
                    this.loading = false;
                }
            ).catch(() => {
                this.loading = false;
                this.listError = "代码生成表列表加载失败，请稍后重试";
            });
        },
        /** 搜索按钮操作 */
        handleQuery() {
            this.queryParams.pageNum = 1;
            this.getList();
        },
        /** 生成代码操作 */
        handleGenTable(row) {
            const tableNames = row.tableName || this.tableNames;
            if (tableNames == "") {
                this.msgError("请选择要生成的数据");
                return;
            }
            if (row.genType === "1") {
                genCode(row.tableName).then(response => {
                    this.msgSuccess("成功生成到自定义路径：" + row.genPath);
                });
            } else {
                downLoadZip("/tool/gen/batchGenCode?tables=" + tableNames, "pnkx");
            }
        },
        /** 同步数据库操作 */
        handleSynchDb(row) {
            const tableName = row.tableName;
            this.$confirm('确认要强制同步"' + tableName + '"表结构吗？', "警告", {
                confirmButtonText: "确定",
                cancelButtonText: "取消",
                type: "warning"
            }).then(function () {
                return synchDb(tableName);
            }).then(() => {
                this.msgSuccess("同步成功");
            })
        },
        /** 打开导入表弹窗 */
        openImportTable() {
            this.$refs.import.show();
        },
        /** 重置按钮操作 */
        resetQuery() {
            this.dateRange = [];
            this.resetForm("queryForm");
            this.handleQuery();
        },
        /** 预览按钮 */
        handlePreview(row) {
            previewTable(row.tableId).then(response => {
                this.preview.data = response.data;
                this.preview.open = true;
            });
        },
        /** 高亮显示 */
        highlightedCode(code, key) {
            const vmName = key.substring(key.lastIndexOf("/") + 1, key.indexOf(".vm"));
            var language = vmName.substring(vmName.indexOf(".") + 1, vmName.length);
            const result = hljs.highlight(language, code || "", true);
            return result.value || '&nbsp;';
        },
        // 多选框选中数据
        handleSelectionChange(selection) {
            this.ids = selection.map(item => item.tableId);
            this.tableNames = selection.map(item => item.tableName);
            this.single = selection.length != 1;
            this.multiple = !selection.length;
        },
        /** 修改按钮操作 */
        handleEditTable(row) {
            const tableId = row.tableId || this.ids[0];
            this.$router.push("/gen/edit/" + tableId);
        },
        /** 删除按钮操作 */
        handleDelete(row) {
            const tableIds = row.tableId || this.ids;
            this.$confirm('是否确认删除表编号为"' + tableIds + '"的数据项?', "警告", {
                confirmButtonText: "确定",
                cancelButtonText: "取消",
                type: "warning"
            }).then(function () {
                return delTable(tableIds);
            }).then(() => {
                this.getList();
                this.msgSuccess("删除成功");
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
}

::v-deep pre {
    background: var(--bg-body);
    border: 1px solid var(--border-primary);
    border-radius: var(--radius-md);
    padding: var(--space-4);
    overflow: auto;
    max-height: 60vh;
    font-size: var(--text-sm);
    line-height: 1.6;
}
</style>
