<template>
    <div class="app-container pnkx-p1-page">
        <header class="pnkx-page-head">
            <div class="pnkx-page-head__copy">
                <h1 class="pnkx-page-head__title">在线用户</h1>
                <p class="pnkx-page-head__desc">查看当前活跃登录会话并按需强退异常终端；强退当前账号将弹出高危警示确认</p>
            </div>
            <div class="pnkx-page-head__actions">
                <el-button icon="Refresh" size="small" :loading="loading" @click="getList">刷新会话</el-button>
            </div>
        </header>

        <el-form :model="queryParams" ref="queryForm" :inline="true" label-width="68px">
            <el-form-item label="登录地址" prop="ipaddr">
                <el-input
                    v-model="queryParams.ipaddr"
                    placeholder="请输入登录地址"
                    clearable
                    size="small"
                    @keyup.enter="handleQuery"
                />
            </el-form-item>
            <el-form-item label="用户名称" prop="userName">
                <el-input
                    v-model="queryParams.userName"
                    placeholder="请输入用户名称"
                    clearable
                    size="small"
                    @keyup.enter="handleQuery"
                />
            </el-form-item>
            <el-form-item>
                <el-button type="primary" icon="Search" size="small" @click="handleQuery">搜索</el-button>
                <el-button icon="Refresh" size="small" @click="resetQuery">重置</el-button>
            </el-form-item>
        </el-form>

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
                ref="onlineTableRef"
                v-loading="loading"
                :data="list.slice((pageNum - 1) * pageSize, pageNum * pageSize)"
                style="width: 100%;"
            >
                <el-table-column v-if="!isNarrow" label="序号" type="index" width="60" align="center">
                    <template v-slot="scope">
                        <span>{{ (pageNum - 1) * pageSize + scope.$index + 1 }}</span>
                    </template>
                </el-table-column>
                <el-table-column v-if="!isNarrow" label="会话编号" align="center" prop="tokenId" min-width="140" :show-overflow-tooltip="true"/>
                <el-table-column label="登录名称" align="center" prop="userName" min-width="110" :show-overflow-tooltip="true">
                    <template v-slot="scope">
                        <span>{{ scope.row.userName }}</span>
                        <el-tag v-if="isCurrentUser(scope.row)" size="small" type="warning" style="margin-left: 6px">当前账号</el-tag>
                    </template>
                </el-table-column>
                <el-table-column v-if="!isNarrow" label="部门名称" align="center" prop="deptName" min-width="120"/>
                <el-table-column label="主机" align="center" prop="ipaddr" min-width="125" :show-overflow-tooltip="true"/>
                <el-table-column label="登录地点" align="center" prop="loginLocation" min-width="110" :show-overflow-tooltip="true"/>
                <el-table-column v-if="!isNarrow" label="浏览器" align="center" prop="browser" width="110"/>
                <el-table-column v-if="!isNarrow" label="操作系统" align="center" prop="os" width="100"/>
                <el-table-column label="登录时间" align="center" prop="loginTime" width="164">
                    <template v-slot="scope">
                        <span>{{ parseTime(scope.row.loginTime) }}</span>
                    </template>
                </el-table-column>
                <el-table-column label="操作" align="center" width="100" class-name="small-padding fixed-width">
                    <template v-slot="scope">
                        <div class="pnkx-row-actions">
                            <el-button
                                size="small"
                                link
                                type="danger"
                                icon="Delete"
                                @click="handleForceLogout(scope.row)"
                                v-hasPermi="['monitor:online:forceLogout']"
                            >强退</el-button>
                        </div>
                    </template>
                </el-table-column>
            </el-table>
        </div>

        <pagination v-show="total > pageSize" :total="total" v-model:page="pageNum" v-model:limit="pageSize"/>
    </div>
</template>

<script>
import { list, forceLogout } from '@/api/monitor/online'
import { useNarrowScreen } from '@/composables/useNarrowScreen'

export default {
    name: 'Online',
    setup() {
        const { isNarrow } = useNarrowScreen(992)
        return { isNarrow }
    },
    watch: {
        isNarrow() {
            this.$nextTick(() => {
                this.$refs.onlineTableRef?.doLayout?.()
            })
        }
    },
    data() {
        return {
            loading: true,
            listError: '',
            total: 0,
            list: [],
            pageNum: 1,
            pageSize: 10,
            queryParams: {
                ipaddr: undefined,
                userName: undefined
            }
        }
    },
    computed: {
        currentUserName() {
            return this.$store?.state?.user?.name || ''
        }
    },
    created() {
        this.getList()
    },
    methods: {
        isCurrentUser(row) {
            return Boolean(this.currentUserName && row && row.userName === this.currentUserName)
        },
        getList() {
            this.loading = true
            this.listError = ''
            list(this.queryParams).then(response => {
                this.list = response.rows || []
                this.total = response.total || 0
                this.loading = false
            }).catch(() => {
                this.loading = false
                this.listError = '在线用户列表加载失败，请稍后重试'
            })
        },
        handleQuery() {
            this.pageNum = 1
            this.getList()
        },
        resetQuery() {
            this.resetForm('queryForm')
            this.handleQuery()
        },
        handleForceLogout(row) {
            const selfWarning = this.isCurrentUser(row)
                ? `高危警告：您正在强退当前登录账号「${row.userName}」，确认后您将立即退出登录并跳转至登录页，是否继续？`
                : `是否确认强退名称为「${row.userName}」的在线会话？该终端将立即失去登录态。`
            this.$confirm(selfWarning, this.isCurrentUser(row) ? '强退当前账号警示' : '强退会话确认', {
                confirmButtonText: '确认强退',
                cancelButtonText: '取消',
                type: 'warning',
                confirmButtonClass: 'el-button--danger'
            }).then(() => forceLogout(row.tokenId)).then(() => {
                this.getList()
                this.msgSuccess('强退成功')
            }).catch(() => {})
        }
    }
}
</script>

<style lang="scss" scoped>
@import "@/assets/styles/mixin.scss";

.app-container {
    @include adaptive-table-layout(130px);
    padding: var(--space-6);
    background: var(--pnkx-bg);
}
</style>
