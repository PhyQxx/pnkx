<template>
    <div class="app-container pnkx-p1-page">
        <header class="pnkx-page-head">
            <div class="pnkx-page-head__copy">
                <h1 class="pnkx-page-head__title">用户管理</h1>
                <p class="pnkx-page-head__desc">按用户名、手机号、部门和状态查找用户，管理动作依现有授权</p>
            </div>
            <div class="pnkx-page-head__actions">
                <el-button
                    type="primary"
                    icon="Plus"
                    @click="handleAdd"
                    v-hasPermi="['system:user:add']"
                >新增</el-button>
                <el-button
                    type="success"
                    icon="Edit"
                    :disabled="single"
                    @click="handleUpdate"
                    v-hasPermi="['system:user:edit']"
                >修改</el-button>
                <el-button
                    type="danger"
                    icon="Delete"
                    :disabled="multiple"
                    @click="handleDelete"
                    v-hasPermi="['system:user:remove']"
                >删除</el-button>
                <el-button
                    icon="UploadFilled"
                    @click="handleImport"
                    v-hasPermi="['system:user:import']"
                >导入</el-button>
                <el-button
                    icon="Download"
                    @click="handleExport"
                    v-hasPermi="['system:user:export']"
                >导出</el-button>
                <right-toolbar :showSearch="showSearch" @queryTable="getList"
                               @update:showSearch="showSearch = $event"
                               :columns="columns"></right-toolbar>
            </div>
        </header>

        <div v-if="listForbidden && userList.length === 0" class="pnkx-state-panel pnkx-state-panel--warning">
            <h2 class="pnkx-state-panel__title">当前账号无用户列表权限</h2>
            <p class="pnkx-state-panel__desc">普通账号仅可访问个人资料；如需管理权限请联系管理员。</p>
            <div class="pnkx-state-panel__actions">
                <el-button type="primary" @click="$router.push('/user/profile')">我的资料</el-button>
                <el-button @click="$router.push('/index')">返回工作台</el-button>
            </div>
        </div>

        <el-row v-else :gutter="16" class="user-layout-row">
            <!--部门数据-->
            <el-col :span="4" :xs="24" class="dept-tree-col">
                <div class="dept-tree-card">
                    <div class="head-container">
                        <el-input
                            v-model="deptName"
                            placeholder="请输入部门名称"
                            clearable
                            prefix-icon="Search"
                        />
                    </div>
                    <div class="head-container dept-tree-scroll">
                        <el-tree
                            :data="deptOptions"
                            :props="defaultProps"
                            :expand-on-click-node="false"
                            :filter-node-method="filterNode"
                            ref="tree"
                            default-expand-all
                            highlight-current
                            @node-click="handleNodeClick"
                        />
                    </div>
                </div>
            </el-col>
            <!--用户数据-->
            <el-col :span="20" :xs="24" class="user-table-col">
                <el-form :model="queryParams" ref="queryForm" :inline="true" v-show="showSearch" class="pnkx-filter-form">
                    <el-form-item label="用户名称" prop="userName">
                        <el-input
                            v-model="queryParams.userName"
                            placeholder="请输入用户名称"
                            clearable
                            @keyup.enter="handleQuery"
                        />
                    </el-form-item>
                    <el-form-item label="手机号码" prop="phonenumber">
                        <el-input
                            v-model="queryParams.phonenumber"
                            placeholder="请输入手机号码"
                            clearable
                            @keyup.enter="handleQuery"
                        />
                    </el-form-item>
                    <el-form-item label="状态" prop="status">
                        <el-select
                            v-model="queryParams.status"
                            placeholder="用户状态"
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
                        {{ listError }}<template v-if="userList.length">，已保留上次加载结果</template>
                        <el-button link type="primary" :disabled="loading" @click="getList">重试</el-button>
                    </template>
                </el-alert>

                <div class="table-main-area">
                    <el-table ref="userTable" v-loading="loading" :data="userList" :empty-text="loading || listError ? ' ' : '当前范围没有匹配用户'" @selection-change="handleSelectionChange">
                        <el-table-column type="selection" width="44" align="center"/>
                        <el-table-column label="用户编号" align="center" key="userId" prop="userId" width="80" v-if="!isNarrow && columns[0].visible"/>
                        <el-table-column label="用户名称" key="userName" prop="userName" min-width="124"
                                         v-if="columns[1].visible" :show-overflow-tooltip="true">
                            <template v-slot="scope">
                                <div class="user-name-cell">
                                    <strong>{{ scope.row.nickName || scope.row.userName }}</strong>
                                    <span class="user-sub">{{ scope.row.userName }}</span>
                                </div>
                            </template>
                        </el-table-column>
                        <el-table-column label="用户昵称" align="center" key="nickName" prop="nickName" min-width="76"
                                         v-if="!isNarrow && columns[2].visible" :show-overflow-tooltip="true"/>
                        <el-table-column label="部门" align="center" key="deptName" prop="dept.deptName" min-width="84"
                                         v-if="columns[3].visible" :show-overflow-tooltip="true"/>
                        <el-table-column label="手机号码" align="center" key="phonenumber" prop="phonenumber"
                                         v-if="!isNarrow && columns[4].visible" width="128"/>
                        <el-table-column label="状态" align="center" key="status" width="72" v-if="columns[5].visible">
                            <template v-slot="scope">
                                <el-switch
                                    v-if="canEditUser"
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
                        <el-table-column label="创建时间" align="center" prop="createTime" v-if="!isNarrow && columns[6].visible"
                                         width="110">
                            <template v-slot="scope">
                                <span class="pnkx-tabular">{{ parseTime(scope.row.createTime) }}</span>
                            </template>
                        </el-table-column>
                        <el-table-column
                            label="操作"
                            align="center"
                            width="200"
                            class-name="small-padding fixed-width"
                        >
                            <template v-slot="scope">
                                <div class="pnkx-row-actions">
                                    <el-button
                                        size="small"
                                        type="text"
                                        icon="Edit"
                                        @click="handleUpdate(scope.row)"
                                        v-hasPermi="['system:user:edit']"
                                    >修改</el-button>
                                    <el-button
                                        v-if="scope.row.userId !== 1"
                                        size="small"
                                        type="text"
                                        icon="Delete"
                                        class="danger-link-btn"
                                        @click="handleDelete(scope.row)"
                                        v-hasPermi="['system:user:remove']"
                                    >删除</el-button>
                                    <el-button
                                        size="small"
                                        type="text"
                                        icon="Key"
                                        @click="handleResetPwd(scope.row)"
                                        v-hasPermi="['system:user:resetPwd']"
                                    >重置</el-button>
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
            </el-col>
        </el-row>

        <!-- 添加或修改参数配置对话框 -->
        <el-dialog :title="title" v-model="open" width="600px" append-to-body>
            <el-form ref="form" :model="form" :rules="rules" label-width="80px">
                <el-row>
                    <el-col :span="12">
                        <el-form-item label="用户昵称" prop="nickName">
                            <el-input v-model="form.nickName" placeholder="请输入用户昵称"/>
                        </el-form-item>
                    </el-col>
                    <el-col :span="12">
                        <el-form-item label="归属部门" prop="deptId">
                            <el-tree-select
                                v-model="form.deptId"
                                :data="deptOptions"
                                :render-after-expand="false"
                                :props="{value: 'id', label: 'label', children: 'children'}"
                                check-strictly
                                placeholder="请选择归属部门"
                                style="width: 100%"
                            />
                        </el-form-item>
                    </el-col>
                </el-row>
                <el-row>
                    <el-col :span="12">
                        <el-form-item label="手机号码" prop="phonenumber">
                            <el-input v-model="form.phonenumber" placeholder="请输入手机号码" maxlength="11"/>
                        </el-form-item>
                    </el-col>
                    <el-col :span="12">
                        <el-form-item label="邮箱" prop="email">
                            <el-input v-model="form.email" placeholder="请输入邮箱" maxlength="50"/>
                        </el-form-item>
                    </el-col>
                </el-row>
                <el-row>
                    <el-col :span="12">
                        <el-form-item v-if="form.userId == undefined" label="用户名称" prop="userName">
                            <el-input v-model="form.userName" placeholder="请输入用户名称"/>
                        </el-form-item>
                    </el-col>
                    <el-col :span="12">
                        <el-form-item v-if="form.userId == undefined" label="用户密码" prop="password">
                            <el-input v-model="form.password" placeholder="请输入用户密码" type="password"/>
                        </el-form-item>
                    </el-col>
                </el-row>
                <el-row>
                    <el-col :span="12">
                        <el-form-item label="用户性别">
                            <el-select v-model="form.sex" placeholder="请选择">
                                <el-option
                                    v-for="dict in sexOptions"
                                    :key="dict.dictValue"
                                    :label="dict.dictLabel"
                                    :value="dict.dictValue"
                                ></el-option>
                            </el-select>
                        </el-form-item>
                    </el-col>
                    <el-col :span="12">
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
                <el-row>
                    <el-col :span="12">
                        <el-form-item label="岗位">
                            <el-select v-model="form.postIds" multiple placeholder="请选择">
                                <el-option
                                    v-for="item in postOptions"
                                    :key="item.postId"
                                    :label="item.postName"
                                    :value="item.postId"
                                    :disabled="item.status == 1"
                                ></el-option>
                            </el-select>
                        </el-form-item>
                    </el-col>
                    <el-col :span="12">
                        <el-form-item label="角色">
                            <el-select v-model="form.roleIds" multiple placeholder="请选择">
                                <el-option
                                    v-for="item in roleOptions"
                                    :key="item.roleId"
                                    :label="item.roleName"
                                    :value="item.roleId"
                                    :disabled="item.status == 1"
                                ></el-option>
                            </el-select>
                        </el-form-item>
                    </el-col>
                </el-row>
                <el-row>
                    <el-col :span="24">
                        <el-form-item label="备注">
                            <el-input v-model="form.remark" type="textarea" placeholder="请输入内容"></el-input>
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

        <!-- 用户导入对话框 -->
        <el-dialog :title="upload.title" v-model="upload.open" width="400px" append-to-body>
            <el-upload
                ref="upload"
                :limit="1"
                accept=".xlsx, .xls"
                :headers="upload.headers"
                :action="upload.url + '?updateSupport=' + upload.updateSupport"
                :disabled="upload.isUploading"
                :on-progress="handleFileUploadProgress"
                :on-success="handleFileSuccess"
                :auto-upload="false"
                drag
            >
                <el-icon><Upload /></el-icon>
                <div class="el-upload__text">
                    将文件拖到此处，或
                    <em>点击上传</em>
                </div>
                <template #tip>
                    <div class="el-upload__tip">
                        <el-checkbox v-model="upload.updateSupport"/>
                        是否更新已经存在的用户数据
                        <el-link type="info" style="font-size:12px" @click="importTemplate">下载模板</el-link>
                    </div>
                    <div class="el-upload__tip upload-danger-tip">提示：仅允许导入"xls"或"xlsx"格式文件！</div>
                </template>
            </el-upload>
            <template #footer>
                <div class="dialog-footer">
                    <el-button type="primary" @click="submitFileForm">确 定</el-button>
                    <el-button @click="upload.open = false">取 消</el-button>
                </div>
            </template>
        </el-dialog>
    </div>
</template>

<script>
import {
    listUser,
    getUser,
    delUser,
    addUser,
    updateUser,
    exportUser,
    resetUserPwd,
    changeUserStatus,
    importTemplate
} from "@/api/system/user";
import {getToken} from "@/utils/auth";
import {treeselect} from "@/api/system/dept";
import {isForbidden} from "@/utils/request";
import {hasWorkbenchPermission} from "@/views/homepage/workbench/routes";
import {useNarrowScreen} from "@/composables/useNarrowScreen";

export default {
    name: "User",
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
            // 用户表格数据
            userList: [],
            // 弹出层标题
            title: "",
            // 部门树选项
            deptOptions: undefined,
            // 是否显示弹出层
            open: false,
            // 部门名称
            deptName: undefined,
            // 默认密码
            initPassword: undefined,
            // 日期范围
            dateRange: [],
            // 状态数据字典
            statusOptions: [],
            // 性别状态字典
            sexOptions: [],
            // 岗位选项
            postOptions: [],
            // 角色选项
            roleOptions: [],
            // 表单参数
            form: {},
            defaultProps: {
                children: "children",
                label: "label"
            },
            // 用户导入参数
            upload: {
                // 是否显示弹出层（用户导入）
                open: false,
                // 弹出层标题（用户导入）
                title: "",
                // 是否禁用上传
                isUploading: false,
                // 是否更新已经存在的用户数据
                updateSupport: 0,
                // 设置上传的请求头部
                headers: {Authorization: "Bearer " + getToken()},
                // 上传的地址
                url: import.meta.env.VUE_APP_BASE_API + "/system/user/importData"
            },
            // 查询参数
            queryParams: {
                pageNum: 1,
                pageSize: 10,
                userName: undefined,
                phonenumber: undefined,
                status: undefined,
                deptId: undefined
            },
            // 列信息
            columns: [
                {key: 0, label: `用户编号`, visible: true},
                {key: 1, label: `用户名称`, visible: true},
                {key: 2, label: `用户昵称`, visible: true},
                {key: 3, label: `部门`, visible: true},
                {key: 4, label: `手机号码`, visible: true},
                {key: 5, label: `状态`, visible: true},
                {key: 6, label: `创建时间`, visible: true}
            ],
            // 表单校验
            rules: {
                userName: [
                    {required: true, message: "用户名称不能为空", trigger: "blur"}
                ],
                nickName: [
                    {required: true, message: "用户昵称不能为空", trigger: "blur"}
                ],
                password: [
                    {required: true, message: "用户密码不能为空", trigger: "blur"}
                ],
                email: [
                    {
                        type: "email",
                        message: "'请输入正确的邮箱地址",
                        trigger: ["blur", "change"]
                    }
                ],
                phonenumber: [
                    {
                        pattern: /^1[3|4|5|6|7|8|9][0-9]\d{8}$/,
                        message: "请输入正确的手机号码",
                        trigger: "blur"
                    }
                ]
            }
        };
    },
    watch: {
        // 根据名称筛选部门树
        deptName(val) {
            this.$refs.tree.filter(val);
        },
        isNarrow() {
            this.$nextTick(() => {
                this.$refs.userTable?.doLayout?.();
            });
        }
    },
    computed: {
        canEditUser() {
            return hasWorkbenchPermission(this.$store.getters.permissions, 'system:user:edit');
        }
    },
    created() {
        this.getList();
        this.getTreeselect();
        this.getDicts("sys_normal_disable").then(response => {
            this.statusOptions = response.data || [];
        }).catch(() => {});
        this.getDicts("sys_user_sex").then(response => {
            this.sexOptions = response.data || [];
        }).catch(() => {});
        this.getConfigKey("sys.user.initPassword").then(response => {
            this.initPassword = response.msg;
        }).catch(() => {});
    },
    methods: {
        /** 查询用户列表 */
        async getList() {
            const request = ++this.listRequest;
            this.loading = true;
            try {
                const response = await listUser(this.addDateRange(this.queryParams, this.dateRange));
                if (request !== this.listRequest) return;
                this.userList = response.rows || [];
                this.total = response.total || 0;
                this.listError = '';
                this.listForbidden = false;
            } catch (error) {
                if (request !== this.listRequest) return;
                this.listForbidden = isForbidden(error);
                this.listError = this.listForbidden ? '当前账号无用户列表查看权限' : '用户暂时无法加载';
            } finally {
                if (request === this.listRequest) {
                    this.loading = false;
                    this.$nextTick(() => {
                        this.$refs.userTable?.doLayout?.();
                    });
                }
            }
        },
        /** 查询部门下拉树结构 */
        getTreeselect() {
            treeselect().then(response => {
                this.deptOptions = response.data || [];
            }).catch(() => {});
        },
        // 筛选节点
        filterNode(value, data) {
            if (!value) return true;
            return data.label.indexOf(value) !== -1;
        },
        // 节点单击事件
        handleNodeClick(data) {
            this.queryParams.deptId = data.id;
            this.getList();
        },
        // 用户状态修改
        handleStatusChange(row) {
            let text = row.status === "0" ? "启用" : "停用";
            this.$confirm('确认要"' + text + '""' + row.userName + '"用户吗?', "警告", {
                confirmButtonText: "确定",
                cancelButtonText: "取消",
                type: "warning"
            }).then(function () {
                return changeUserStatus(row.userId, row.status);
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
        // 表单重置
        reset() {
            this.form = {
                userId: undefined,
                deptId: undefined,
                userName: undefined,
                nickName: undefined,
                password: undefined,
                phonenumber: undefined,
                email: undefined,
                sex: undefined,
                status: "0",
                remark: undefined,
                postIds: [],
                roleIds: []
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
            this.queryParams.deptId = undefined;
            this.resetForm("queryForm");
            this.handleQuery();
        },
        // 多选框选中数据
        handleSelectionChange(selection) {
            this.ids = selection.map(item => item.userId);
            this.single = selection.length != 1;
            this.multiple = !selection.length;
        },
        /** 新增按钮操作 */
        handleAdd() {
            this.reset();
            this.getTreeselect();
            getUser().then(response => {
                this.postOptions = response.posts;
                this.roleOptions = response.roles;
                this.open = true;
                this.title = "添加用户";
                this.form.password = this.initPassword;
            });
        },
        /** 修改按钮操作 */
        handleUpdate(row) {
            this.reset();
            this.getTreeselect();
            const userId = row.userId || this.ids;
            getUser(userId).then(response => {
                this.form = response.data;
                this.postOptions = response.posts;
                this.roleOptions = response.roles;
                this.form.postIds = response.postIds;
                this.form.roleIds = response.roleIds;
                this.open = true;
                this.title = "修改用户";
                this.form.password = "";
            });
        },
        /** 重置密码按钮操作 */
        handleResetPwd(row) {
            this.$prompt('请输入"' + row.userName + '"的新密码', "提示", {
                confirmButtonText: "确定",
                cancelButtonText: "取消"
            }).then(({value}) => {
                resetUserPwd(row.userId, value).then(response => {
                    this.msgSuccess("修改成功，新密码是：" + value);
                });
            }).catch(() => {
            });
        },
        /** 提交按钮 */
        submitForm: function () {
            this.$refs["form"].validate(valid => {
                if (valid) {
                    if (this.form.userId != undefined) {
                        updateUser(this.form).then(response => {
                            this.msgSuccess("修改成功");
                            this.open = false;
                            this.getList();
                        });
                    } else {
                        addUser(this.form).then(response => {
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
            const userIds = row.userId || this.ids;
            this.$confirm('是否确认删除用户编号为"' + userIds + '"的数据项?', "警告", {
                confirmButtonText: "确定",
                cancelButtonText: "取消",
                type: "warning"
            }).then(function () {
                return delUser(userIds);
            }).then(() => {
                this.getList();
                this.msgSuccess("删除成功");
            })
        },
        /** 导出按钮操作 */
        handleExport() {
            const queryParams = this.queryParams;
            this.$confirm('是否确认导出所有用户数据项?', "警告", {
                confirmButtonText: "确定",
                cancelButtonText: "取消",
                type: "warning"
            }).then(function () {
                return exportUser(queryParams);
            }).then(response => {
                this.download(response.msg);
            })
        },
        /** 导入按钮操作 */
        handleImport() {
            this.upload.title = "用户导入";
            this.upload.open = true;
        },
        /** 下载模板操作 */
        importTemplate() {
            importTemplate().then(response => {
                this.download(response.msg);
            });
        },
        // 文件上传中处理
        handleFileUploadProgress(event, file, fileList) {
            this.upload.isUploading = true;
        },
        // 文件上传成功处理
        handleFileSuccess(response, file, fileList) {
            this.upload.open = false;
            this.upload.isUploading = false;
            this.$refs.upload.clearFiles();
            this.$alert(response.msg, "导入结果", {dangerouslyUseHTMLString: true});
            this.getList();
        },
        // 提交上传文件
        submitFileForm() {
            this.$refs.upload.submit();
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

  .user-layout-row {
    flex: 1;
    display: flex;
    flex-wrap: nowrap;
    margin: 0 !important;
    min-height: 0;
    height: auto !important;
  }

  .dept-tree-col {
    display: flex;
    flex-direction: column;
    height: 100%;
    padding: 0 12px 0 0 !important;
    min-width: 192px;
  }

  .dept-tree-card {
    flex: 1;
    display: flex;
    flex-direction: column;
    min-height: 0;
    background: var(--pnkx-surface);
    border: 1px solid var(--pnkx-border);
    border-radius: var(--pnkx-radius-lg);
    padding: 14px;
  }

  .dept-tree-scroll {
    flex: 1;
    overflow-y: auto;
    min-height: 0;
    margin-bottom: 0;
  }

  .user-table-col {
    flex: 1;
    display: flex;
    flex-direction: column;
    height: 100%;
    padding: 0 !important;
    overflow: hidden;
    min-width: 0;

    .table-main-area {
      flex: 1;
      overflow: hidden;
      min-height: 0;
    }
  }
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

.user-name-cell {
  display: flex;
  flex-direction: column;
  line-height: 1.35;

  strong {
    color: var(--pnkx-text);
    font-weight: 600;
  }

  .user-sub {
    font-size: 12px;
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

.upload-danger-tip {
  color: var(--pnkx-danger);
}

.head-container {
  margin-bottom: 12px;
}

:deep(.el-tree) {
  background: transparent;
  border: none;
}

@media (max-width: 991.98px) {
  .app-container {
    padding: 16px;
    height: auto !important;

    .user-layout-row {
      flex-direction: column;
      gap: 12px;
    }

    .dept-tree-col {
      width: 100%;
      max-width: 100%;
      flex: 0 0 auto;
      padding: 0 !important;
      height: auto;
    }

    .dept-tree-card {
      max-height: 220px;
    }

    .user-table-col {
      width: 100%;
      max-width: 100%;
      height: auto;
      overflow: visible;
    }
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
