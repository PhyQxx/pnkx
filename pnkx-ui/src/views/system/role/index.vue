<template>
    <div class="app-container pnkx-p1-page">
        <header class="pnkx-page-head">
            <div class="pnkx-page-head__copy">
                <h1 class="pnkx-page-head__title">角色管理</h1>
                <p class="pnkx-page-head__desc">分开显示角色、权限标识和数据范围，授权动作依当前权限显示</p>
            </div>
            <div class="pnkx-page-head__actions">
                <el-button
                    type="primary"
                    icon="Plus"
                    @click="handleAdd"
                    v-hasPermi="['system:role:add']"
                >新增</el-button>
                <el-button
                    type="success"
                    icon="Edit"
                    :disabled="single"
                    @click="handleUpdate"
                    v-hasPermi="['system:role:edit']"
                >修改</el-button>
                <el-button
                    type="danger"
                    icon="Delete"
                    :disabled="multiple"
                    @click="handleDelete"
                    v-hasPermi="['system:role:remove']"
                >删除</el-button>
                <el-button
                    icon="Download"
                    @click="handleExport"
                    v-hasPermi="['system:role:export']"
                >导出</el-button>
                <right-toolbar :showSearch="showSearch" @queryTable="getList" @update:showSearch="showSearch = $event"></right-toolbar>
            </div>
        </header>

        <div v-if="listForbidden && roleList.length === 0" class="pnkx-state-panel pnkx-state-panel--warning">
            <h2 class="pnkx-state-panel__title">当前账号无角色列表权限</h2>
            <p class="pnkx-state-panel__desc">普通账号仅可在个人资料查看本人角色，不提供角色管理入口。</p>
            <div class="pnkx-state-panel__actions">
                <el-button type="primary" @click="$router.push('/index')">返回工作台</el-button>
                <el-button @click="$router.push('/user/profile')">我的资料</el-button>
            </div>
        </div>

        <template v-else>
        <el-form :model="queryParams" ref="queryForm" v-show="showSearch" :inline="true" class="pnkx-filter-form">
            <el-form-item label="角色名称" prop="roleName">
                <el-input
                    v-model="queryParams.roleName"
                    placeholder="请输入角色名称"
                    clearable
                    @keyup.enter="handleQuery"
                />
            </el-form-item>
            <el-form-item label="权限字符" prop="roleKey">
                <el-input
                    v-model="queryParams.roleKey"
                    placeholder="请输入权限字符"
                    clearable
                    @keyup.enter="handleQuery"
                />
            </el-form-item>
            <el-form-item label="状态" prop="status">
                <el-select
                    v-model="queryParams.status"
                    placeholder="角色状态"
                    clearable
                >
                    <el-option
                        v-for="dict in statusOptions"
                        :key="dict.dictValue"
                        :label="dict.dictLabel"
                        :value="dict.dictValue"
                    />
                </el-select>
            </el-form-item>
            <el-form-item label="创建时间">
                <el-date-picker
                    v-model="dateRange"
                    value-format="YYYY-MM-DD"
                    type="daterange"
                    range-separator="-"
                    start-placeholder="开始日期"
                    end-placeholder="结束日期"
                ></el-date-picker>
            </el-form-item>
            <el-form-item>
                <el-button type="primary" icon="Search" @click="handleQuery">搜索</el-button>
                <el-button icon="Refresh" @click="resetQuery">重置</el-button>
            </el-form-item>
        </el-form>

        <el-alert
            v-if="listError"
            :type="listForbidden ? 'warning' : 'error'"
            :closable="false"
            show-icon
            class="pnkx-state-banner"
        >
            <template #title>
                {{ listError }}<template v-if="roleList.length">，已保留上次列表</template>
                <el-button link type="primary" :disabled="loading" @click="getList">重试</el-button>
            </template>
        </el-alert>

        <div class="table-main-area">
            <el-table ref="roleTable" v-loading="loading" :data="roleList" :empty-text="loading || listError ? ' ' : '没有符合条件的角色'" @selection-change="handleSelectionChange">
                <el-table-column type="selection" width="46" align="center"/>
                <el-table-column v-if="!isNarrow" label="角色编号" prop="roleId" width="84" align="center"/>
                <el-table-column label="角色名称 / 标识" prop="roleName" min-width="150">
                    <template v-slot="scope">
                        <div class="role-name-cell">
                            <strong>{{ scope.row.roleName }}</strong>
                            <span class="role-key">{{ scope.row.roleKey }}</span>
                        </div>
                    </template>
                </el-table-column>
                <el-table-column label="数据范围" min-width="140">
                    <template v-slot="scope">
                        <span class="pnkx-badge pnkx-badge--primary">{{ dataScopeLabel(scope.row.dataScope) }}</span>
                    </template>
                </el-table-column>
                <el-table-column v-if="!isNarrow" label="显示顺序" prop="roleSort" width="84" align="center"/>
                <el-table-column label="状态" align="center" width="80">
                    <template v-slot="scope">
                        <el-switch
                            v-if="canEditRole"
                            v-model="scope.row.status"
                            active-value="0"
                            inactive-value="1"
                            @change="handleStatusChange(scope.row)"
                        ></el-switch>
                        <span v-else class="pnkx-badge" :class="scope.row.status === '0' ? 'pnkx-badge--success' : ''">
                            {{ scope.row.status === '0' ? '启用' : '停用' }}
                        </span>
                    </template>
                </el-table-column>
                <el-table-column v-if="!isNarrow" label="创建时间" align="center" prop="createTime" width="160">
                    <template v-slot="scope">
                        <span class="pnkx-tabular">{{ parseTime(scope.row.createTime) }}</span>
                    </template>
                </el-table-column>
                <el-table-column label="操作" align="center" width="224" class-name="small-padding fixed-width">
                    <template v-slot="scope">
                        <div class="pnkx-row-actions">
                            <el-button
                                size="small"
                                type="text"
                                icon="Edit"
                                @click="handleUpdate(scope.row)"
                                v-hasPermi="['system:role:edit']"
                            >修改</el-button>
                            <el-button
                                size="small"
                                type="text"
                                icon="CircleCheck"
                                @click="handleDataScope(scope.row)"
                                v-hasPermi="['system:role:edit']"
                            >数据权限</el-button>
                            <el-button
                                size="small"
                                type="text"
                                icon="Delete"
                                class="danger-link-btn"
                                @click="handleDelete(scope.row)"
                                v-hasPermi="['system:role:remove']"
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
        </template>

        <!-- 添加或修改角色配置对话框 -->
        <el-dialog :title="title" v-model="open" width="500px" append-to-body>
            <el-form ref="form" :model="form" :rules="rules" label-width="80px">
                <el-form-item label="角色名称" prop="roleName">
                    <el-input v-model="form.roleName" placeholder="请输入角色名称"/>
                </el-form-item>
                <el-form-item label="权限字符" prop="roleKey">
                    <el-input v-model="form.roleKey" placeholder="请输入权限字符"/>
                </el-form-item>
                <el-form-item label="角色顺序" prop="roleSort">
                    <el-input-number v-model="form.roleSort" controls-position="right" :min="0"/>
                </el-form-item>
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
                <el-form-item label="菜单权限">
                    <el-checkbox v-model="menuExpand" @change="handleCheckedTreeExpand($event, 'menu')">展开/折叠
                    </el-checkbox>
                    <el-checkbox v-model="menuNodeAll" @change="handleCheckedTreeNodeAll($event, 'menu')">全选/全不选
                    </el-checkbox>
                    <el-checkbox v-model="form.menuCheckStrictly" @change="handleCheckedTreeConnect($event, 'menu')">
                        父子联动
                    </el-checkbox>
                    <el-tree
                        class="tree-border"
                        :data="menuOptions"
                        show-checkbox
                        ref="menu"
                        node-key="id"
                        :check-strictly="!form.menuCheckStrictly"
                        empty-text="加载中，请稍后"
                        :props="defaultProps"
                    ></el-tree>
                </el-form-item>
                <el-form-item label="备注">
                    <el-input v-model="form.remark" type="textarea" placeholder="请输入内容"></el-input>
                </el-form-item>
            </el-form>
            <template #footer>
                <div class="dialog-footer">
                    <el-button type="primary" @click="submitForm">确 定</el-button>
                    <el-button @click="cancel">取 消</el-button>
                </div>
            </template>
        </el-dialog>

        <!-- 分配角色数据权限对话框 -->
        <el-dialog :title="title" v-model="openDataScope" width="500px" append-to-body>
            <el-form :model="form" label-width="80px">
                <el-form-item label="角色名称">
                    <el-input v-model="form.roleName" :disabled="true"/>
                </el-form-item>
                <el-form-item label="权限字符">
                    <el-input v-model="form.roleKey" :disabled="true"/>
                </el-form-item>
                <el-form-item label="权限范围">
                    <el-select v-model="form.dataScope">
                        <el-option
                            v-for="item in dataScopeOptions"
                            :key="item.value"
                            :label="item.label"
                            :value="item.value"
                        ></el-option>
                    </el-select>
                </el-form-item>
                <el-form-item label="数据权限" v-show="form.dataScope == 2">
                    <el-checkbox v-model="deptExpand" @change="handleCheckedTreeExpand($event, 'dept')">展开/折叠
                    </el-checkbox>
                    <el-checkbox v-model="deptNodeAll" @change="handleCheckedTreeNodeAll($event, 'dept')">全选/全不选
                    </el-checkbox>
                    <el-checkbox v-model="form.deptCheckStrictly" @change="handleCheckedTreeConnect($event, 'dept')">
                        父子联动
                    </el-checkbox>
                    <el-tree
                        class="tree-border"
                        :data="deptOptions"
                        show-checkbox
                        default-expand-all
                        ref="dept"
                        node-key="id"
                        :check-strictly="!form.deptCheckStrictly"
                        empty-text="加载中，请稍后"
                        :props="defaultProps"
                    ></el-tree>
                </el-form-item>
            </el-form>
            <template #footer>
                <div class="dialog-footer">
                    <el-button type="primary" @click="submitDataScope">确 定</el-button>
                    <el-button @click="cancelDataScope">取 消</el-button>
                </div>
            </template>
        </el-dialog>
    </div>
</template>

<script>
import {
    listRole,
    getRole,
    delRole,
    addRole,
    updateRole,
    exportRole,
    dataScope,
    changeRoleStatus
} from "@/api/system/role";
import {treeselect as menuTreeselect, roleMenuTreeselect} from "@/api/system/menu";
import {treeselect as deptTreeselect, roleDeptTreeselect} from "@/api/system/dept";
import {isForbidden} from "@/utils/request";
import {hasWorkbenchPermission} from "@/views/homepage/workbench/routes";
import {useNarrowScreen} from "@/composables/useNarrowScreen";

export default {
    name: "Role",
    setup() {
        const { isNarrow } = useNarrowScreen(992);
        return { isNarrow };
    },
    data() {
        return {
            // 遮罩层
            loading: true,
            listRequest: 0,
            listError: '',
            listForbidden: false,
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
            // 角色表格数据
            roleList: [],
            // 弹出层标题
            title: "",
            // 是否显示弹出层
            open: false,
            // 是否显示弹出层（数据权限）
            openDataScope: false,
            menuExpand: false,
            menuNodeAll: false,
            deptExpand: true,
            deptNodeAll: false,
            // 日期范围
            dateRange: [],
            // 状态数据字典
            statusOptions: [],
            // 数据范围选项
            dataScopeOptions: [
                {
                    value: "1",
                    label: "全部数据权限"
                },
                {
                    value: "2",
                    label: "自定数据权限"
                },
                {
                    value: "3",
                    label: "本部门数据权限"
                },
                {
                    value: "4",
                    label: "本部门及以下数据权限"
                },
                {
                    value: "5",
                    label: "仅本人数据权限"
                }
            ],
            // 菜单列表
            menuOptions: [],
            // 部门列表
            deptOptions: [],
            // 查询参数
            queryParams: {
                pageNum: 1,
                pageSize: 10,
                roleName: undefined,
                roleKey: undefined,
                status: undefined
            },
            // 表单参数
            form: {},
            defaultProps: {
                children: "children",
                label: "label"
            },
            // 表单校验
            rules: {
                roleName: [
                    {required: true, message: "角色名称不能为空", trigger: "blur"}
                ],
                roleKey: [
                    {required: true, message: "权限字符不能为空", trigger: "blur"}
                ],
                roleSort: [
                    {required: true, message: "角色顺序不能为空", trigger: "blur"}
                ]
            }
        };
    },
    computed: {
        canEditRole() {
            return hasWorkbenchPermission(this.$store.getters.permissions, 'system:role:edit');
        }
    },
    watch: {
        isNarrow() {
            this.$nextTick(() => {
                this.$refs.roleTable?.doLayout?.();
            });
        }
    },
    created() {
        this.getList();
        this.getDicts("sys_normal_disable").then(response => {
            this.statusOptions = response.data || [];
        }).catch(() => {});
    },
    methods: {
        dataScopeLabel(value) {
            const matched = this.dataScopeOptions.find(item => String(item.value) === String(value));
            return matched ? matched.label : '按角色授权范围';
        },
        /** 查询角色列表 */
        async getList() {
            const request = ++this.listRequest;
            this.loading = true;
            try {
                const response = await listRole(this.addDateRange(this.queryParams, this.dateRange));
                if (request !== this.listRequest) return;
                this.roleList = response.rows || [];
                this.total = response.total || 0;
                this.listError = '';
                this.listForbidden = false;
            } catch (error) {
                if (request !== this.listRequest) return;
                this.listForbidden = isForbidden(error);
                this.listError = this.listForbidden ? '当前账号无角色列表权限' : '角色暂时无法刷新';
            } finally {
                if (request === this.listRequest) {
                    this.loading = false;
                    this.$nextTick(() => {
                        this.$refs.roleTable?.doLayout?.();
                    });
                }
            }
        },
        /** 查询菜单树结构 */
        getMenuTreeselect() {
            menuTreeselect().then(response => {
                this.menuOptions = response.data;
            });
        },
        /** 查询部门树结构 */
        getDeptTreeselect() {
            deptTreeselect().then(response => {
                this.deptOptions = response.data;
            });
        },
        // 所有菜单节点数据
        getMenuAllCheckedKeys() {
            // 目前被选中的菜单节点
            let checkedKeys = this.$refs.menu.getCheckedKeys();
            // 半选中的菜单节点
            let halfCheckedKeys = this.$refs.menu.getHalfCheckedKeys();
            checkedKeys.unshift.apply(checkedKeys, halfCheckedKeys);
            return checkedKeys;
        },
        // 所有部门节点数据
        getDeptAllCheckedKeys() {
            // 目前被选中的部门节点
            let checkedKeys = this.$refs.dept.getCheckedKeys();
            // 半选中的部门节点
            let halfCheckedKeys = this.$refs.dept.getHalfCheckedKeys();
            checkedKeys.unshift.apply(checkedKeys, halfCheckedKeys);
            return checkedKeys;
        },
        /** 根据角色ID查询菜单树结构 */
        getRoleMenuTreeselect(roleId) {
            return roleMenuTreeselect(roleId).then(response => {
                this.menuOptions = response.menus;
                return response;
            });
        },
        /** 根据角色ID查询部门树结构 */
        getRoleDeptTreeselect(roleId) {
            return roleDeptTreeselect(roleId).then(response => {
                this.deptOptions = response.depts;
                return response;
            });
        },
        // 角色状态修改
        handleStatusChange(row) {
            let text = row.status === "0" ? "启用" : "停用";
            this.$confirm('确认要"' + text + '""' + row.roleName + '"角色吗?', "警告", {
                confirmButtonText: "确定",
                cancelButtonText: "取消",
                type: "warning"
            }).then(function () {
                return changeRoleStatus(row.roleId, row.status);
            }).then(() => {
                this.msgSuccess(text + "成功");
            }).catch(function () {
                row.status = row.status === "0" ? "1" : "0";
            });
        },
        // 取消按钮
        cancel() {
            this.open = false;
            this.reset();
        },
        // 取消按钮（数据权限）
        cancelDataScope() {
            this.openDataScope = false;
            this.reset();
        },
        // 表单重置
        reset() {
            if (this.$refs.menu != undefined) {
                this.$refs.menu.setCheckedKeys([]);
            }
            this.menuExpand = false,
                this.menuNodeAll = false,
                this.deptExpand = true,
                this.deptNodeAll = false,
                this.form = {
                    roleId: undefined,
                    roleName: undefined,
                    roleKey: undefined,
                    roleSort: 0,
                    status: "0",
                    menuIds: [],
                    deptIds: [],
                    menuCheckStrictly: true,
                    deptCheckStrictly: true,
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
        // 多选框选中数据
        handleSelectionChange(selection) {
            this.ids = selection.map(item => item.roleId)
            this.single = selection.length != 1
            this.multiple = !selection.length
        },
        // 树权限（展开/折叠）
        handleCheckedTreeExpand(value, type) {
            if (type == 'menu') {
                let treeList = this.menuOptions;
                for (let i = 0; i < treeList.length; i++) {
                    this.$refs.menu.store.nodesMap[treeList[i].id].expanded = value;
                }
            } else if (type == 'dept') {
                let treeList = this.deptOptions;
                for (let i = 0; i < treeList.length; i++) {
                    this.$refs.dept.store.nodesMap[treeList[i].id].expanded = value;
                }
            }
        },
        // 树权限（全选/全不选）
        handleCheckedTreeNodeAll(value, type) {
            if (type == 'menu') {
                this.$refs.menu.setCheckedNodes(value ? this.menuOptions : []);
            } else if (type == 'dept') {
                this.$refs.dept.setCheckedNodes(value ? this.deptOptions : []);
            }
        },
        // 树权限（父子联动）
        handleCheckedTreeConnect(value, type) {
            if (type == 'menu') {
                this.form.menuCheckStrictly = value ? true : false;
            } else if (type == 'dept') {
                this.form.deptCheckStrictly = value ? true : false;
            }
        },
        /** 新增按钮操作 */
        handleAdd() {
            this.reset();
            this.getMenuTreeselect();
            this.open = true;
            this.title = "添加角色";
        },
        /** 修改按钮操作 */
        handleUpdate(row) {
            this.reset();
            const roleId = row.roleId || this.ids
            const roleMenu = this.getRoleMenuTreeselect(roleId);
            getRole(roleId).then(response => {
                this.form = response.data;
                this.open = true;
                this.$nextTick(() => {
                    roleMenu.then(res => {
                        this.$refs.menu.setCheckedKeys(res.checkedKeys);
                    });
                });
                this.title = "修改角色";
            });
        },
        /** 分配数据权限操作 */
        handleDataScope(row) {
            this.reset();
            const roleDeptTreeselect = this.getRoleDeptTreeselect(row.roleId);
            getRole(row.roleId).then(response => {
                this.form = response.data;
                this.openDataScope = true;
                this.$nextTick(() => {
                    roleDeptTreeselect.then(res => {
                        this.$refs.dept.setCheckedKeys(res.checkedKeys);
                    });
                });
                this.title = "分配数据权限";
            });
        },
        /** 提交按钮 */
        submitForm: function () {
            this.$refs["form"].validate(valid => {
                if (valid) {
                    if (this.form.roleId != undefined) {
                        this.form.menuIds = this.getMenuAllCheckedKeys();
                        updateRole(this.form).then(response => {
                            this.msgSuccess("修改成功");
                            this.open = false;
                            this.getList();
                        });
                    } else {
                        this.form.menuIds = this.getMenuAllCheckedKeys();
                        addRole(this.form).then(response => {
                            this.msgSuccess("新增成功");
                            this.open = false;
                            this.getList();
                        });
                    }
                }
            });
        },
        /** 提交按钮（数据权限） */
        submitDataScope: function () {
            if (this.form.roleId != undefined) {
                this.form.deptIds = this.getDeptAllCheckedKeys();
                dataScope(this.form).then(response => {
                    this.msgSuccess("修改成功");
                    this.openDataScope = false;
                    this.getList();
                });
            }
        },
        /** 删除按钮操作 */
        handleDelete(row) {
            const roleIds = row.roleId || this.ids;
            this.$confirm('是否确认删除角色编号为"' + roleIds + '"的数据项?', "警告", {
                confirmButtonText: "确定",
                cancelButtonText: "取消",
                type: "warning"
            }).then(function () {
                return delRole(roleIds);
            }).then(() => {
                this.getList();
                this.msgSuccess("删除成功");
            })
        },
        /** 导出按钮操作 */
        handleExport() {
            const queryParams = this.queryParams;
            this.$confirm('是否确认导出所有角色数据项?', "警告", {
                confirmButtonText: "确定",
                cancelButtonText: "取消",
                type: "warning"
            }).then(function () {
                return exportRole(queryParams);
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
  padding: 24px;
  background: var(--pnkx-bg);
}

.pnkx-filter-form {
  display: flex;
  flex-wrap: wrap;
  align-items: flex-end;
  gap: 8px 12px;
  background: var(--pnkx-surface);
  padding: 14px 16px;
  border: 1px solid var(--pnkx-border);
  border-radius: var(--pnkx-radius-lg);
  margin-bottom: 14px;

  :deep(.el-form-item) {
    margin-bottom: 0;
    margin-right: 0;
  }

  :deep(.el-input),
  :deep(.el-select) {
    width: 170px;
  }

  :deep(.el-date-editor) {
    width: 220px;
  }
}

.role-name-cell {
  display: flex;
  flex-direction: column;
  line-height: 1.35;

  strong {
    color: var(--pnkx-text);
    font-weight: 600;
  }

  .role-key {
    font-size: 12px;
    font-family: var(--font-family-mono);
    color: var(--pnkx-text-secondary);
  }
}

.danger-link-btn {
  color: var(--pnkx-danger);

  &:hover,
  &:focus {
    color: var(--pnkx-danger);
    background: var(--pnkx-danger-soft);
  }
}

:deep(.tree-border) {
  border-radius: var(--pnkx-radius-md);
  border: 1px solid var(--pnkx-border);
  padding: 10px;
  margin-top: 8px;
}

@media (max-width: 991.98px) {
  .app-container {
    padding: 16px;
  }

  .pnkx-filter-form {
    padding: 12px;

    :deep(.el-input),
    :deep(.el-select) {
      width: 150px;
    }

    :deep(.el-date-editor) {
      width: 200px;
    }
  }
}
</style>
