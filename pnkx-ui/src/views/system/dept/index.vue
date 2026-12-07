<template>
    <div class="app-container pnkx-p1-page">
        <header class="pnkx-page-head">
            <div class="pnkx-page-head__copy">
                <h1 class="pnkx-page-head__title">部门管理</h1>
                <p class="pnkx-page-head__desc">维护组织架构树、负责人及部门启用状态</p>
            </div>
            <div class="pnkx-page-head__actions">
                <el-button type="primary" icon="Plus" size="small" @click="handleAdd" v-hasPermi="['system:dept:add']">新增部门</el-button>
            </div>
        </header>

        <el-form :model="queryParams" ref="queryForm" :inline="true" v-show="showSearch">
            <el-form-item label="部门名称" prop="deptName">
                <el-input
                    v-model="queryParams.deptName"
                    placeholder="请输入部门名称"
                    clearable
                    size="small"
                    @keyup.enter="handleQuery"
                />
            </el-form-item>
            <el-form-item label="状态" prop="status">
                <el-select v-model="queryParams.status" placeholder="部门状态" clearable size="small">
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
                    v-hasPermi="['system:dept:add']"
                >新增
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
            <el-table
                ref="deptTableRef"
                v-loading="loading"
                :data="deptList"
                row-key="deptId"
                default-expand-all
                :tree-props="{children: 'children', hasChildren: 'hasChildren'}"
            >
                <el-table-column prop="deptName" label="部门名称" min-width="180"></el-table-column>
                <el-table-column v-if="!isNarrow" prop="orderNum" label="排序" align="center" width="90"></el-table-column>
                <el-table-column prop="status" label="状态" align="center" :formatter="statusFormat" width="90"></el-table-column>
                <el-table-column v-if="!isNarrow" label="创建时间" align="center" prop="createTime" width="168">
                    <template v-slot="scope">
                        <span>{{ parseTime(scope.row.createTime) }}</span>
                    </template>
                </el-table-column>
                <el-table-column label="操作" align="center" width="196" class-name="small-padding fixed-width">
                    <template v-slot="scope">
                        <div class="pnkx-row-actions">
                            <el-button size="small" link type="primary" icon="Edit" @click="handleUpdate(scope.row)" v-hasPermi="['system:dept:edit']">修改</el-button>
                            <el-button size="small" link type="primary" icon="Plus" @click="handleAdd(scope.row)" v-hasPermi="['system:dept:add']">新增</el-button>
                            <el-button v-if="scope.row.parentId != 0" size="small" link type="danger" icon="Delete" @click="handleDelete(scope.row)" v-hasPermi="['system:dept:remove']">删除</el-button>
                        </div>
                    </template>
                </el-table-column>
            </el-table>
        </div>

        <!-- 添加或修改部门对话框 -->
        <el-dialog :title="title" v-model="open" width="600px" append-to-body>
            <el-form ref="form" :model="form" :rules="rules" label-width="80px">
                <el-row>
                    <el-col :span="24" v-if="form.parentId !== 0">
                        <el-form-item label="上级部门" prop="parentId">
                            <el-tree-select
                                v-model="form.parentId"
                                :data="deptOptions"
                                :render-after-expand="false"
                                :props="{value: 'id', label: 'label', children: 'children'}"
                                check-strictly
                                placeholder="选择上级部门"
                                style="width: 100%"
                            />
                        </el-form-item>
                    </el-col>
                    <el-col :span="12">
                        <el-form-item label="部门名称" prop="deptName">
                            <el-input v-model="form.deptName" placeholder="请输入部门名称"/>
                        </el-form-item>
                    </el-col>
                    <el-col :span="12">
                        <el-form-item label="显示排序" prop="orderNum">
                            <el-input-number v-model="form.orderNum" controls-position="right" :min="0"/>
                        </el-form-item>
                    </el-col>
                    <el-col :span="12">
                        <el-form-item label="负责人" prop="leader">
                            <el-input v-model="form.leader" placeholder="请输入负责人" maxlength="20"/>
                        </el-form-item>
                    </el-col>
                    <el-col :span="12">
                        <el-form-item label="联系电话" prop="phone">
                            <el-input v-model="form.phone" placeholder="请输入联系电话" maxlength="11"/>
                        </el-form-item>
                    </el-col>
                    <el-col :span="12">
                        <el-form-item label="邮箱" prop="email">
                            <el-input v-model="form.email" placeholder="请输入邮箱" maxlength="50"/>
                        </el-form-item>
                    </el-col>
                    <el-col :span="12">
                        <el-form-item label="部门状态">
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
    </div>
</template>

<script>
import {listDept, getDept, delDept, addDept, updateDept, listDeptExcludeChild} from "@/api/system/dept";
import {useNarrowScreen} from "@/composables/useNarrowScreen";

export default {
    name: "Dept",
    setup() {
        const { isNarrow } = useNarrowScreen(992);
        return { isNarrow };
    },
    watch: {
        isNarrow() {
            this.$nextTick(() => {
                this.$refs.deptTableRef?.doLayout?.();
            });
        }
    },
    data() {
        return {
            // 遮罩层
            loading: true,
            listError: "",
            // 显示搜索条件
            showSearch: true,
            // 表格树数据
            deptList: [],
            // 部门树选项
            deptOptions: [],
            // 弹出层标题
            title: "",
            // 是否显示弹出层
            open: false,
            // 状态数据字典
            statusOptions: [],
            // 查询参数
            queryParams: {
                deptName: undefined,
                status: undefined
            },
            // 表单参数
            form: {},
            // 表单校验
            rules: {
                parentId: [
                    {required: true, message: "上级部门不能为空", trigger: "blur"}
                ],
                deptName: [
                    {required: true, message: "部门名称不能为空", trigger: "blur"}
                ],
                orderNum: [
                    {required: true, message: "显示排序不能为空", trigger: "blur"}
                ],
                email: [
                    {
                        type: "email",
                        message: "'请输入正确的邮箱地址",
                        trigger: ["blur", "change"]
                    }
                ],
                phone: [
                    {
                        pattern: /^1[3|4|5|6|7|8|9][0-9]\d{8}$/,
                        message: "请输入正确的手机号码",
                        trigger: "blur"
                    }
                ]
            }
        };
    },
    created() {
        this.getList();
        this.getDicts("sys_normal_disable").then(response => {
            this.statusOptions = response.data;
        });
    },
    methods: {
        /** 查询部门列表 */
        getList() {
            this.loading = true;
            this.listError = "";
            listDept(this.queryParams).then(response => {
                this.deptList = this.handleTree(response.data || [], "deptId");
                this.loading = false;
            }).catch(() => {
                this.loading = false;
                this.listError = "部门列表加载失败，请稍后重试";
            });
        },
        /** 转换部门数据结构 */
        normalizer(node) {
            if (node.children && !node.children.length) {
                delete node.children;
            }
            return {
                id: node.deptId,
                label: node.deptName,
                children: node.children
            };
        },
        // 字典状态字典翻译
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
                deptId: undefined,
                parentId: undefined,
                deptName: undefined,
                orderNum: undefined,
                leader: undefined,
                phone: undefined,
                email: undefined,
                status: "0"
            };
            this.resetForm("form");
        },
        /** 搜索按钮操作 */
        handleQuery() {
            this.getList();
        },
        /** 重置按钮操作 */
        resetQuery() {
            this.resetForm("queryForm");
            this.handleQuery();
        },
        /** 新增按钮操作 */
        handleAdd(row) {
            this.reset();
            if (row != undefined) {
                this.form.parentId = row.deptId;
            }
            this.open = true;
            this.title = "添加部门";
            listDept().then(response => {
                this.deptOptions = this.handleTree(response.data, "deptId");
            });
        },
        /** 修改按钮操作 */
        handleUpdate(row) {
            this.reset();
            getDept(row.deptId).then(response => {
                this.form = response.data;
                this.open = true;
                this.title = "修改部门";
            });
            listDeptExcludeChild(row.deptId).then(response => {
                this.deptOptions = this.handleTree(response.data, "deptId");
            });
        },
        /** 提交按钮 */
        submitForm: function () {
            this.$refs["form"].validate(valid => {
                if (valid) {
                    if (this.form.deptId != undefined) {
                        updateDept(this.form).then(response => {
                            this.msgSuccess("修改成功");
                            this.open = false;
                            this.getList();
                        });
                    } else {
                        addDept(this.form).then(response => {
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
            this.$confirm('是否确认删除名称为"' + row.deptName + '"的数据项?', "警告", {
                confirmButtonText: "确定",
                cancelButtonText: "取消",
                type: "warning"
            }).then(function () {
                return delDept(row.deptId);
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
  background: var(--bg-body);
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
