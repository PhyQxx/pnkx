<template>
    <div class="app-container pnkx-p1-page pnkx-table-layout">
        <div class="pnkx-page-toolbar">
            <el-button type="primary" icon="Plus" size="small" @click="handleAdd" v-hasPermi="['system:dataGroup:add']">新增群组</el-button>
        </div>

        <el-form :model="queryParams" ref="queryForm" :inline="true" v-show="showSearch" label-width="68px">
            <el-form-item label="群组名称" prop="groupName">
                <el-input
                    v-model="queryParams.groupName"
                    placeholder="请输入群组名称"
                    clearable
                    size="small"
                    @keyup.enter="handleQuery"
                />
            </el-form-item>
            <el-form-item label="状态" prop="status">
                <el-select v-model="queryParams.status" placeholder="群组状态" clearable size="small">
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
                    v-hasPermi="['system:dataGroup:add']"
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
                    v-hasPermi="['system:dataGroup:edit']"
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
                    v-hasPermi="['system:dataGroup:remove']"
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

        <div class="table-main-area pnkx-table-region">
            <el-table ref="dataGroupTableRef" height="100%" v-loading="loading" :data="dataGroupList" @selection-change="handleSelectionChange">
                <el-table-column type="selection" width="50" align="center"/>
                <el-table-column v-if="!isNarrow" label="群组编号" align="center" prop="id" width="84"/>
                <el-table-column label="空间名称" align="center" prop="groupName" min-width="140"/>
                <el-table-column v-if="!isNarrow" label="群组编码" align="center" prop="groupCode" min-width="110"/>
                <el-table-column label="空间类型" align="center" prop="spaceType" width="100">
                    <template #default="scope">
                        <el-tag size="small" :type="scope.row.spaceType === 'couple' ? 'warning' : 'primary'">
                            {{ scope.row.spaceType === 'couple' ? '情侣空间' : '家庭空间' }}
                        </el-tag>
                    </template>
                </el-table-column>
                <el-table-column label="状态" align="center" prop="status" :formatter="statusFormat" width="80"/>
                <el-table-column v-if="!isNarrow" label="备注" align="center" prop="remark" min-width="120" :show-overflow-tooltip="true"/>
                <el-table-column v-if="!isNarrow" label="创建时间" align="center" prop="createTime" width="164">
                    <template v-slot="scope">
                        <span>{{ parseTime(scope.row.createTime) }}</span>
                    </template>
                </el-table-column>
                <el-table-column label="操作" align="center" width="180" class-name="small-padding fixed-width">
                    <template v-slot="scope">
                        <div class="pnkx-row-actions">
                            <el-button size="small" link type="primary" icon="Edit" @click="handleUpdate(scope.row)" v-hasPermi="['system:dataGroup:edit']">修改</el-button>
                            <el-button size="small" link type="danger" icon="Delete" @click="handleDelete(scope.row)" v-hasPermi="['system:dataGroup:remove']">删除</el-button>
                            <el-button v-if="String(scope.row.ownerUserId) !== String($store.state.user.id)" size="small" link type="warning" @click="handleLeave(scope.row)">退出</el-button>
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

        <!-- 添加或修改数据权限群组对话框 -->
        <el-dialog
            :title="title"
            v-model="open"
            width="min(900px, 94vw)"
            top="3vh"
            class="data-group-dialog"
            append-to-body
        >
            <el-form ref="form" :model="form" :rules="rules" label-width="90px">
                <el-form-item label="群组名称" prop="groupName">
                    <el-input v-model="form.groupName" placeholder="请输入群组名称"/>
                </el-form-item>
                <el-form-item label="群组编码" prop="groupCode">
                    <el-input v-model="form.groupCode" placeholder="请输入群组编码"/>
                </el-form-item>
                <el-form-item label="空间类型" prop="spaceType">
                    <el-radio-group v-model="form.spaceType">
                        <el-radio label="family">家庭空间</el-radio>
                        <el-radio label="couple">情侣空间</el-radio>
                    </el-radio-group>
                </el-form-item>
                <el-alert title="共享范围内的记录将对空间成员可见；私人日记、经期及账单明细不随购物或待办自动公开。退出后不再获得访问权，但已下载的内容无法收回。" type="info" :closable="false"/>
                <el-alert title="共享字段：待办内容/时间/状态/负责人；购物名称/数量/采购与认领状态；餐饮菜名/日期/份数；纪念日名称/日期。私人账单详情、日记正文不随成员身份开放；共享记录正文中的图片和链接引用会随内容显示，请先预览。" type="info" :closable="false"/>
                <el-form-item label="共享范围" prop="visibilityModules">
                    <el-checkbox-group v-model="form.visibilityModules">
                        <el-checkbox v-for="item in visibilityOptions" :key="item.value" :label="item.value">{{ item.label }}</el-checkbox>
                    </el-checkbox-group>
                    <div class="form-tip">日记、笔记、经期和 AI 日志始终仅本人可见。</div>
                </el-form-item>
                <share-preview
                    class="share-preview-entry"
                    :modules="form.visibilityModules || []"
                    :group-id="form.id"
                />
                <el-form-item label="群组成员" prop="userIds">
                    <el-select
                        v-model="form.userIds"
                        multiple
                        filterable
                        placeholder="请选择群组成员（成员间数据互见）"
                        style="width: 100%"
                        @change="syncMembers"
                    >
                        <el-option
                            v-for="u in userOptions"
                            :key="u.userId"
                            :label="u.userName + '（' + (u.nickName || u.userName) + '）'"
                            :value="u.userId"
                        />
                    </el-select>
                </el-form-item>
                <el-form-item v-for="member in form.members" :key="member.userId"
                              :label="memberName(member.userId)">
                    <el-select v-model="member.role" :disabled="String(member.userId) === String(form.ownerUserId)">
                        <el-option label="管理员" value="admin"/>
                        <el-option label="成员（可协作编辑）" value="member"/>
                        <el-option label="只读成员" value="viewer"/>
                        <el-option v-if="String(member.userId) === String(form.ownerUserId)" label="所有者" value="owner"/>
                    </el-select>
                    <el-button v-if="form.id && String(form.ownerUserId) === String($store.state.user.id)
                                         && String(member.userId) !== String(form.ownerUserId)"
                               type="text" @click="handleTransfer(member.userId)">转让所有权</el-button>
                </el-form-item>
                <el-form-item label="状态" prop="status">
                    <el-radio-group v-model="form.status">
                        <el-radio
                            v-for="dict in statusOptions"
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
import {
    listDataGroup,
    getDataGroup,
    addDataGroup,
    updateDataGroup,
    delDataGroup,
    leaveDataGroup,
    transferDataGroup
} from "@/api/system/dataGroup";
import {listUser} from "@/api/system/user";
import {useNarrowScreen} from "@/composables/useNarrowScreen";

export default {
    name: "DataGroup",
    setup() {
        const { isNarrow } = useNarrowScreen(992);
        return { isNarrow };
    },
    watch: {
        isNarrow() {
            this.$nextTick(() => {
                this.$refs.dataGroupTableRef?.doLayout?.();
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
            // 群组表格数据
            dataGroupList: [],
            // 可选用户列表
            userOptions: [],
            visibilityOptions: [
                {label: '待办', value: 'todo'}, {label: '购物', value: 'shopping'},
                {label: '餐饮', value: 'meal'}, {label: '纪念日', value: 'commemoration'},
                {label: '共同预算', value: 'budget'}, {label: '库存', value: 'inventory'},
                {label: '礼物', value: 'gift'}
            ],
            // 弹出层标题
            title: "",
            // 是否显示弹出层
            open: false,
            // 状态数据字典
            statusOptions: [],
            // 查询参数
            queryParams: {
                pageNum: 1,
                pageSize: 10,
                groupName: undefined,
                status: undefined
            },
            // 表单参数
            form: {},
            // 表单校验
            rules: {
                groupName: [
                    {required: true, message: "群组名称不能为空", trigger: "blur"}
                ]
            }
        };
    },
    created() {
        this.getList();
        this.getDicts("sys_normal_disable").then(response => {
            this.statusOptions = response.data;
        });
        this.getUserOptions();
    },
    methods: {
        /** 查询群组列表 */
        getList() {
            this.loading = true;
            this.listError = "";
            listDataGroup(this.queryParams).then(response => {
                this.dataGroupList = response.rows || [];
                this.total = response.total || 0;
                this.loading = false;
            }).catch(() => {
                this.loading = false;
                this.listError = "群组列表加载失败，请稍后重试";
            });
        },
        /** 查询可选用户列表 */
        getUserOptions() {
            listUser({pageNum: 1, pageSize: 1000}).then(response => {
                this.userOptions = response.rows;
            });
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
                id: undefined,
                groupName: undefined,
                groupCode: undefined,
                userIds: [],
                members: [],
                spaceType: "family",
                visibilityModules: ['todo', 'shopping', 'meal', 'commemoration', 'budget'],
                status: "0",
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
            this.resetForm("queryForm");
            this.handleQuery();
        },
        // 多选框选中数据
        handleSelectionChange(selection) {
            this.ids = selection.map(item => item.id)
            this.single = selection.length != 1
            this.multiple = !selection.length
        },
        /** 新增按钮操作 */
        handleAdd() {
            this.reset();
            this.open = true;
            this.title = "添加数据权限群组";
        },
        /** 修改按钮操作 */
        handleUpdate(row) {
            this.reset();
            const id = row.id || this.ids
            getDataGroup(id).then(response => {
                this.form = response.data;
                if (!this.form.userIds) {
                    this.form.userIds = [];
                }
                this.form.visibilityModules = this.parseVisibility(this.form.visibilityJson);
                this.form.members = (this.form.members || []).filter(item => item.status === 'active');
                this.syncMembers();
                this.open = true;
                this.title = "修改数据权限群组";
            });
        },
        /** 提交按钮 */
        submitForm: function () {
            this.$refs["form"].validate(valid => {
                if (valid) {
                    this.form.visibilityJson = JSON.stringify(this.form.visibilityModules || []);
                    this.syncMembers();
                    if (this.form.id != undefined) {
                        updateDataGroup(this.form).then(response => {
                            this.msgSuccess("修改成功");
                            this.open = false;
                            this.getList();
                        });
                    } else {
                        addDataGroup(this.form).then(response => {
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
            const ids = row.id || this.ids;
            this.$confirm('是否确认删除数据权限群组编号为"' + ids + '"的数据项?', "警告", {
                confirmButtonText: "确定",
                cancelButtonText: "取消",
                type: "warning"
            }).then(function () {
                return delDataGroup(ids);
            }).then(() => {
                this.getList();
                this.msgSuccess("删除成功");
            })
        },
        handleLeave(row) {
            this.$confirm(`退出“${row.groupName}”后，将失去共享数据访问权；本人创建的数据仍归本人。`, '确认退出', {
                type: 'warning'
            }).then(() => leaveDataGroup(row.id)).then(() => {
                this.msgSuccess('已退出空间');
                this.getList();
            });
        },
        handleTransfer(userId) {
            this.$confirm(`确认将空间所有权转让给“${this.memberName(userId)}”？你将变为管理员，历史数据归属不变。`, '转让所有权', {
                type: 'warning'
            }).then(() => transferDataGroup(this.form.id, userId)).then(() => {
                this.msgSuccess('所有权已转让');
                this.open = false;
                this.getList();
            });
        },
        parseVisibility(value) {
            if (!value) return ['todo', 'shopping', 'meal', 'commemoration', 'budget'];
            try { return typeof value === 'string' ? JSON.parse(value) : value; } catch (e) { return []; }
        },
        syncMembers() {
            const existing = new Map((this.form.members || []).map(item => [String(item.userId), item]));
            this.form.members = (this.form.userIds || []).map(userId => {
                const current = existing.get(String(userId));
                const owner = String(userId) === String(this.form.ownerUserId);
                return current || {userId, role: owner ? 'owner' : 'member', status: 'active'};
            });
        },
        memberName(userId) {
            const user = this.userOptions.find(item => String(item.userId) === String(userId));
            return user ? (user.nickName || user.userName) : `用户 ${userId}`;
        }
    }
};
</script>

<style lang="scss" scoped>
.app-container {
    padding: var(--space-6);
}

.dialog-footer {
    display: flex;
    justify-content: flex-end;
    gap: var(--space-2);
}

::v-deep .el-table {
    border-radius: var(--radius-lg);
    overflow: hidden;

    th {
        background: var(--bg-body);
        color: var(--text-primary);
        font-weight: var(--font-semibold);
        font-size: var(--text-sm);
    }

    td {
        color: var(--text-secondary);
        font-size: var(--text-sm);
    }

    .el-button--text {
        transition: color var(--duration-fast) var(--ease-default);
    }
}

::v-deep .el-dialog {
    border-radius: var(--radius-lg);

    .el-dialog__header {
        border-bottom: 1px solid var(--border-primary);
        padding: var(--space-4) var(--space-6);
    }

    .el-dialog__body {
        padding: var(--space-6);
    }
}
</style>

<!-- 非 scoped：弹框 append-to-body 后仍需命中，用于加宽、上移和压缩纵向间距 -->
<style lang="scss">
.el-overlay .el-overlay-dialog .data-group-dialog {
    margin-top: 3vh;

    .el-dialog__header {
        padding: 14px 24px;
    }

    .el-dialog__body {
        padding: 16px 24px;
        // 正常高度下内容不超出、不显示滚动条；仅矮屏/成员过多时在主体内滚动，保证底部按钮可达
        max-height: calc(100vh - 160px);
        overflow-y: auto;
    }

    .el-dialog__footer {
        padding: 12px 24px 16px;
    }

    .el-form .el-form-item {
        margin-bottom: 12px;
    }

    .el-alert {
        padding: 7px 12px;
    }

    .el-alert + .el-alert {
        margin-top: 8px;
    }

    .form-tip {
        margin-top: 4px;
        font-size: 12px;
        line-height: 1.5;
    }

    .share-preview-entry {
        margin-bottom: 12px;
    }
}
</style>
