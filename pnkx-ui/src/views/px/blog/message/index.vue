<template>
    <div class="app-container pnkx-p3-page">
        <header class="pnkx-page-head">
            <div class="pnkx-page-head__copy">
                <h1 class="pnkx-page-head__title">留言管理</h1>
                <p class="pnkx-page-head__desc">按来源查找留言，展示原文并沿用查阅与删除</p>
            </div>
            <div class="pnkx-page-head__actions">
                <right-toolbar :showSearch="showSearch" @queryTable="getList" @update:showSearch="showSearch = $event"/>
            </div>
        </header>

        <el-form :model="queryParams" ref="queryForm" :inline="true" v-show="showSearch" class="pnkx-filter-form">
            <el-form-item label="文章标题" prop="articleTitle">
                <el-input
                    v-model="queryParams.articleTitle"
                    placeholder="请输入文章标题"
                    clearable
                    @keyup.enter="handleQuery"
                />
            </el-form-item>
            <el-form-item label="留言人名称" prop="authorName">
                <el-input
                    v-model="queryParams.authorName"
                    placeholder="请输入留言人名称"
                    clearable
                    @keyup.enter="handleQuery"
                />
            </el-form-item>
            <el-form-item label="留言类型" prop="messageBoard">
                <el-select v-model="queryParams.messageBoard" placeholder="请选择留言类型" clearable>
                    <el-option
                        v-for="(dict, index) in messageTypeList"
                        :key="dict.dictValue + index"
                        :label="dict.dictLabel"
                        :value="dict.dictValue"
                    />
                </el-select>
            </el-form-item>
            <el-form-item>
                <el-button type="primary" icon="Search" @click="handleQuery">搜索</el-button>
                <el-button icon="Refresh" @click="resetQuery">重置</el-button>
            </el-form-item>
        </el-form>

        <el-alert v-if="listError" :type="listForbidden ? 'warning' : 'error'" :closable="false" show-icon class="pnkx-state-banner">
            <template #title>
                {{ listError }}<template v-if="messageList.length">，仍显示上次加载的留言</template>
                <el-button link type="primary" :disabled="loading" @click="getList()">重试</el-button>
            </template>
        </el-alert>
        <el-alert v-if="reviewError" type="error" :closable="false" show-icon class="pnkx-state-banner">
            <template #title>
                {{ reviewError }}
                <el-button v-if="lastFailedReview" link type="primary" :disabled="reviewing" @click="retryLastReview">重试本条</el-button>
            </template>
        </el-alert>

        <div class="table-main-area">
            <el-table ref="messageTable" v-loading="loading" :data="messageList" :empty-text="loading || listError ? ' ' : '暂无数据'"
                      row-key="id" height="100%">
                <el-table-column type="expand" width="40">
                    <template v-slot="scope">
                        <div class="message-source-detail">
                            <div class="header-photo">
                                <el-image
                                    class="header-picture"
                                    :src="scope.row.avatar"
                                    fit="cover">
                                    <template #error>
                                        <div class="image-slot invalid-svg">
                                            <svg-icon icon-class="已失效2"/>
                                        </div>
                                    </template>
                                </el-image>
                            </div>
                            <div class="source-meta">
                                <div><strong>留言人：</strong>{{ scope.row.authorName || scope.row.nickName || '匿名访客' }}</div>
                                <div><strong>来源信息：</strong>IP {{ scope.row.ip || '—' }} · {{ [scope.row.country, scope.row.province, scope.row.city].filter(Boolean).join(' / ') || '未知地区' }}</div>
                                <div v-if="scope.row.createTime"><strong>时间：</strong>{{ scope.row.createTime }}</div>
                            </div>
                        </div>
                    </template>
                </el-table-column>
                <el-table-column label="留言类型" align="center" width="92">
                    <template v-slot="scope">
                        <span>{{ articleTitle(scope.row, true) }}</span>
                    </template>
                </el-table-column>
                <el-table-column label="文章标题" min-width="120">
                    <template v-slot="scope">
                        <span class="theme-blue-text" @click="goToArticle(scope.row)">{{
                                articleTitle(scope.row, false)
                            }}</span>
                    </template>
                </el-table-column>
                <el-table-column label="留言内容" min-width="160" prop="content">
                    <template v-slot="scope">
                        <div class="content" v-html="sanitizeHtml(scope.row.content)"></div>
                    </template>
                </el-table-column>
                <el-table-column label="留言人名称" align="center" width="96">
                    <template v-slot="scope">
                        <span>{{ scope.row.authorName ? scope.row.authorName : scope.row.nickName }}</span>
                    </template>
                </el-table-column>
                <el-table-column v-if="!isNarrow" label="留言人头像图片" align="center" width="68">
                    <template v-slot="scope">
                        <div class="header-photo">
                            <el-image
                                class="header-picture"
                                :src="scope.row.avatar"
                                fit="cover">
                                <template #error>
                                    <div class="image-slot invalid-svg">
                                        <svg-icon icon-class="已失效2"/>
                                    </div>
                                </template>
                            </el-image>
                        </div>
                    </template>
                </el-table-column>
                <el-table-column label="留言状态" align="center" width="84">
                    <template v-slot="scope">
                        <span class="pnkx-badge" :class="scope.row.state === '0' ? 'pnkx-badge--warning' : 'pnkx-badge--success'">
                            {{ translationDic(scope.row.state, messageStatusList) }}
                        </span>
                    </template>
                </el-table-column>
                <el-table-column v-if="!isNarrow" label="ip" align="center" prop="ip" width="108"/>
                <el-table-column v-if="!isNarrow" label="国家" align="center" prop="country" width="60"/>
                <el-table-column v-if="!isNarrow" label="省份" align="center" prop="province" width="60"/>
                <el-table-column v-if="!isNarrow" label="城市" align="center" prop="city" width="60"/>
                <el-table-column label="操作" align="center" width="104" :fixed="isNarrow ? false : 'right'" class-name="small-padding fixed-width">
                    <template v-slot="scope">
                        <div class="pnkx-row-actions">
                            <el-button
                                size="small"
                                type="text"
                                icon="SuccessFilled"
                                :disabled="listForbidden || reviewing"
                                v-if="scope.row.state === '0'"
                                @click="updateMessage(scope.row, '1')"
                            >查阅</el-button>
                            <el-button
                                size="small"
                                type="text"
                                icon="CircleCloseFilled"
                                class="danger-link-btn"
                                :disabled="listForbidden || reviewing"
                                v-if="scope.row.state === '1' || scope.row.state === '2'"
                                @click="updateMessage(scope.row, '3')"
                            >删除</el-button>
                        </div>
                    </template>
                </el-table-column>
            </el-table>
        </div>

        <pagination
            v-if="total>0"
            :total="total"
            v-model:page="queryParams.pageNum"
            v-model:limit="queryParams.pageSize"
            @pagination="getList"
        />

    </div>
</template>

<script>
import {getMessageExamine, updateMessage} from "@/api/px/blog/message";
import {sanitizeHtml} from '@/utils/sanitizeHtml';
import {isForbidden} from '@/utils/request';
import {useNarrowScreen} from '@/composables/useNarrowScreen';

export default {
    name: "Message",
    setup() {
        const { isNarrow } = useNarrowScreen(992);
        return { isNarrow };
    },
    data() {
        return {
            //留言类型列表
            messageTypeList: [],
            // 遮罩层
            loading: true,
            listRequest: 0,
            listError: '',
            listForbidden: false,
            reviewing: false,
            reviewError: '',
            lastFailedReview: null,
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
            // 留言表格数据
            messageList: [],
            // 弹出层标题
            title: "",
            // 是否显示弹出层
            open: false,
            // 查询参数
            queryParams: {
                pageNum: 1,
                pageSize: 10,
                version: null,
                articleId: null,
                content: null,
                state: null,
                articleTitle: null,
                authorName: null,
                authorMailbox: null,
                authorHeader: null,
                messageBoard: null
            },
            //相册字典项
            albumList: [],
            //留言状态字典项
            messageStatusList: [],
        };
    },
    watch: {
        isNarrow() {
            this.$nextTick(() => {
                this.$refs.messageTable?.doLayout?.();
            });
        }
    },
    created() {
        this.getDictsData();
        this.getList();
    },
    methods: {
        /**
         * 获取相册字典项
         */
        getDictsData() {
            this.getDicts('px_message_type').then(response => {
                this.messageTypeList = response.data || [];
            }).catch(() => {});
            this.getDicts('px_album_name').then(response => {
                this.albumList = response.data || [];
            }).catch(() => {});
            this.getDicts('px_message_status').then(response => {
                this.messageStatusList = response.data || [];
                // 获取留言详情
                const id = this.$route.params.id;
                if (id) {
                    this.updateMessage({id}, '1');
                }
            }).catch(() => {});
        },
        /**
         * 文章标题
         */
        articleTitle(row, flag) {
            if (!row || !this.messageTypeList) return '';
            const type = this.messageTypeList.find(item => row.messageBoard === item.dictValue);
            if (!type) return '';

            if (flag) {
                return type.dictLabel + '留言';
            } else {
                if (row.messageBoard === '0') {
                    return row.articleTitle || '';
                } else if (row.messageBoard === '2' && this.albumList) {
                    const album = this.albumList.find(dict => dict.dictValue === row.articleId);
                    return album ? album.dictLabel : (type.dictLabel + '留言');
                } else {
                    return type.dictLabel + '留言';
                }
            }
        },
        /**
         * 跳转到文章详情
         */
        goToArticle(message) {
            this.messageTypeList.forEach(item => {
                if (message.messageBoard === item.dictValue) {
                    this.$router.push({
                        path: item.remark,
                        query: {
                            adminArticleId: message.articleId,
                            type: message.articleId,
                            messageId: message.id,
                            noticeId: message.articleId
                        }
                    });
                }
            });
        },
        /** 查询留言列表 */
        async getList() {
            const request = ++this.listRequest;
            this.loading = true;
            try {
                const response = await getMessageExamine({...this.queryParams});
                if (request !== this.listRequest) return;
                this.messageList = response.rows || [];
                this.total = response.total || 0;
                this.listError = '';
                this.listForbidden = false;
            } catch (error) {
                if (request !== this.listRequest) return;
                this.listForbidden = isForbidden(error);
                this.listError = this.listForbidden ? '没有权限查看留言列表' : '留言列表加载失败';
            } finally {
                if (request === this.listRequest) {
                    this.loading = false;
                    this.$nextTick(() => {
                        this.$refs.messageTable?.doLayout?.();
                    });
                }
            }
        },
        sanitizeHtml,
        // 表单重置
        reset() {
            this.form = {
                id: null,
                version: null,
                createBy: null,
                createTime: null,
                updateBy: null,
                updateTime: null,
                articleTitle: null,
                articleId: null,
                content: null,
                authorName: null,
                authorMailbox: null,
                authorHeader: null,
                messageBoard: null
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
        retryLastReview() {
            if (!this.lastFailedReview) return;
            const { row, state } = this.lastFailedReview;
            this.updateMessage(row, state);
        },
        /** 操作按钮操作（严格仅查阅与删除，无驳回） */
        async updateMessage(row, state) {
            if (this.listForbidden || this.reviewing) return;
            const action = state === '1' ? '查阅' : '删除';
            const author = row.authorName || row.nickName;
            const subject = author ? `${author}的留言` : `留言 #${row.id}`;
            this.reviewing = true;
            try {
                try {
                    await this.$confirm(`确认将${subject}标为${state === '1' ? '已查阅' : '已删除'}？`, '操作', {
                        confirmButtonText: '确定',
                        cancelButtonText: '取消',
                        type: 'warning'
                    });
                } catch {
                    return;
                }
                this.reviewError = '';
                this.lastFailedReview = null;
                await updateMessage({id: row.id, state});
                this.msgSuccess(`${action}成功`);
                await this.getList();
            } catch (error) {
                this.lastFailedReview = { row, state };
                this.reviewError = isForbidden(error) ? `没有权限${action}这条留言` : `${action}失败，可重新操作`;
            } finally {
                this.reviewing = false;
            }
        },
    }
};
</script>

<style lang='scss' scoped>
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
    padding: 16px;
    border: 1px solid var(--pnkx-border);
    border-radius: var(--pnkx-radius-lg);
    margin-bottom: 16px;

    :deep(.el-form-item) {
        margin-bottom: 0;
        margin-right: 0;
    }

    :deep(.el-select),
    :deep(.el-input) {
        width: 176px;
    }
}

.header-photo {
    display: inline-flex;
    align-items: center;
    justify-content: center;

    .el-image {
        width: 36px;
        height: 36px;
        border-radius: var(--radius-full);
        overflow: hidden;
        border: 1px solid var(--pnkx-border);
    }
}

.message-source-detail {
    display: flex;
    align-items: center;
    gap: 14px;
    padding: 12px 16px;
    background: var(--pnkx-surface-muted);
    border-radius: var(--pnkx-radius-md);

    .source-meta {
        display: grid;
        gap: 4px;
        font-size: 13px;
        color: var(--pnkx-text-secondary);

        strong {
            color: var(--pnkx-text);
        }
    }
}

.theme-blue-text {
    color: var(--pnkx-primary);
    cursor: pointer;
    transition: color var(--duration-fast) var(--ease-default);

    &:hover {
        color: var(--pnkx-primary-hover);
        text-decoration: underline;
    }
}

.content {
    color: var(--pnkx-text);
    font-size: 14px;
    line-height: 1.5;
    word-break: break-word;
}

.danger-link-btn {
    color: var(--pnkx-danger);

    &:hover,
    &:focus {
        color: var(--pnkx-danger);
        background: var(--pnkx-danger-soft);
    }
}

@media (max-width: 991.98px) {
    .app-container {
        padding: 16px;
    }

    .pnkx-filter-form {
        padding: 12px;

        :deep(.el-select),
        :deep(.el-input) {
            width: 150px;
        }
    }
}
</style>
