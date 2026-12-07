<template>
    <div id="messageBoard" class="pnkx-message-board">
        <!-- 筛选条 -->
        <el-form :model="filterForm" :inline="true" class="pnkx-filter-form" @submit.prevent>
            <el-form-item label="关键词">
                <el-input
                    v-model="filterForm.keyword"
                    placeholder="留言人或正文关键词"
                    clearable
                    size="small"
                />
            </el-form-item>
            <el-form-item label="状态">
                <el-select v-model="filterForm.state" placeholder="全部状态" clearable size="small">
                    <el-option label="待查阅" value="0" />
                    <el-option label="已查阅" value="1" />
                </el-select>
            </el-form-item>
            <el-form-item>
                <el-button size="small" icon="Refresh" @click="resetFilter">重置</el-button>
                <el-button size="small" type="primary" plain icon="RefreshRight" :loading="loading" @click="getLeaveMessage">刷新</el-button>
            </el-form-item>
        </el-form>

        <!-- 状态提示条（加载/权限/操作失败，失败保留原行与筛选） -->
        <el-alert
            v-if="listError"
            :type="listForbidden ? 'warning' : 'error'"
            :closable="false"
            show-icon
            class="pnkx-state-banner"
        >
            <template #title>
                {{ listError }}<template v-if="leaveMessageList.length">，仍保留上次加载的记录</template>
                <el-button link type="primary" :disabled="loading" @click="getLeaveMessage">重试</el-button>
            </template>
        </el-alert>

        <el-alert
            v-if="actionError"
            type="error"
            :closable="false"
            show-icon
            class="pnkx-state-banner"
        >
            <template #title>
                {{ actionError }}
                <el-button v-if="lastFailedAction" link type="primary" :disabled="acting" @click="retryLastAction">重试本条</el-button>
            </template>
        </el-alert>

        <!-- P3 统一留言/评论表格（严格仅查阅与删除，无驳回、无作者通知） -->
        <div class="table-main-area">
            <el-table
                ref="messageTableRef"
                v-loading="loading"
                :data="filteredList"
                row-key="id"
                :empty-text="loading || listError ? ' ' : ''"
            >
                <el-table-column type="expand" width="40">
                    <template #default="scope">
                        <div class="message-source-detail">
                            <div class="header-photo">
                                <el-image class="header-picture" :src="scope.row.avatar" fit="cover">
                                    <template #error>
                                        <div class="image-slot invalid-svg">
                                            <svg-icon icon-class="已失效2" />
                                        </div>
                                    </template>
                                </el-image>
                            </div>
                            <div class="source-meta">
                                <div><strong>留言人：</strong>{{ scope.row.authorName || scope.row.nickName || '匿名访客' }}</div>
                                <div><strong>来源信息：</strong>IP {{ scope.row.ip || '—' }} · {{ [scope.row.country, scope.row.province, scope.row.city].filter(Boolean).join(' / ') || '未知地区' }}</div>
                                <div v-if="scope.row.createTime"><strong>时间：</strong>{{ scope.row.createTime }}</div>
                                <div v-if="scope.row.replyId"><strong>回复对象：</strong>{{ getReplyAuthor(scope.row.replyId) }}</div>
                            </div>
                        </div>
                    </template>
                </el-table-column>

                <el-table-column v-if="!isNarrow" label="头像" align="center" width="64">
                    <template #default="scope">
                        <div class="header-photo">
                            <el-image class="header-picture" :src="scope.row.avatar" fit="cover">
                                <template #error>
                                    <div class="image-slot invalid-svg">
                                        <svg-icon icon-class="已失效2" />
                                    </div>
                                </template>
                            </el-image>
                        </div>
                    </template>
                </el-table-column>

                <el-table-column label="留言人" align="center" width="100" show-overflow-tooltip>
                    <template #default="scope">
                        <span class="author-cell">
                            {{ scope.row.authorName || scope.row.nickName || '匿名访客' }}
                        </span>
                    </template>
                </el-table-column>

                <el-table-column label="留言内容" min-width="180">
                    <template #default="scope">
                        <div v-if="scope.row.replyId" class="reply-quote">
                            回复 {{ getReplyAuthor(scope.row.replyId) }}
                        </div>
                        <div class="content markdown-body" v-html="sanitizeHtml(scope.row.content)"></div>
                    </template>
                </el-table-column>

                <el-table-column label="状态" align="center" width="84">
                    <template #default="scope">
                        <span
                            class="pnkx-badge"
                            :class="scope.row.state === '0' ? 'pnkx-badge--warning' : 'pnkx-badge--success'"
                        >
                            {{ stateLabel(scope.row.state) }}
                        </span>
                    </template>
                </el-table-column>

                <el-table-column v-if="!isNarrow" label="来源地区" align="center" width="126" show-overflow-tooltip>
                    <template #default="scope">
                        <span>{{ [scope.row.province, scope.row.city].filter(Boolean).join(' / ') || scope.row.ip || '—' }}</span>
                    </template>
                </el-table-column>

                <el-table-column v-if="!isNarrow" label="时间" align="center" prop="createTime" width="164" />

                <el-table-column label="操作" align="center" width="218" class-name="small-padding fixed-width">
                    <template #default="scope">
                        <div class="row-actions">
                            <el-button
                                v-if="scope.row.state === '0'"
                                size="small"
                                link
                                type="primary"
                                icon="SuccessFilled"
                                :disabled="listForbidden || acting"
                                @click="handleReview(scope.row)"
                            >查阅</el-button>
                            <el-button
                                size="small"
                                link
                                type="primary"
                                icon="ChatDotRound"
                                :disabled="listForbidden || acting"
                                @click="reply(scope.row)"
                            >回复</el-button>
                            <el-button
                                v-if="scope.row.state !== '3'"
                                size="small"
                                link
                                type="danger"
                                icon="Delete"
                                :disabled="listForbidden || acting"
                                @click="deleteMessage(scope.row)"
                            >删除</el-button>
                        </div>
                    </template>
                </el-table-column>

                <template #empty>
                    <div class="table-empty">
                        <p v-if="hasActiveFilter">当前筛选条件下暂无匹配留言</p>
                        <p v-else>暂无留言记录</p>
                        <el-button v-if="hasActiveFilter" size="small" @click="resetFilter">清空筛选</el-button>
                    </div>
                </template>
            </el-table>
        </div>

        <pagination
            v-show="total > queryParams.pageSize"
            class="pagination"
            :total="total"
            v-model:page="queryParams.pageNum"
            v-model:limit="queryParams.pageSize"
            @pagination="getLeaveMessage"
        />

        <!-- 快捷回复栏（仅管理员站内回复，不触发作者通知） -->
        <div class="message-composer">
            <div v-if="messageForm.replyId" class="composer-reply-bar">
                <span>正在回复：<strong>{{ replyMessage.authorName || replyMessage.nickName || '访客' }}</strong></span>
                <el-button link type="danger" size="small" icon="CircleClose" @click="deleteReply">取消回复</el-button>
            </div>
            <div class="composer-body">
                <el-input
                    ref="composerInputRef"
                    v-model="composerText"
                    type="textarea"
                    :rows="2"
                    resize="none"
                    placeholder="输入管理员回复内容（Ctrl/Cmd + Enter 发送）"
                    :disabled="listForbidden || submitting"
                    @keydown.ctrl.enter.prevent="addMessage"
                    @keydown.meta.enter.prevent="addMessage"
                />
                <el-button
                    type="primary"
                    :loading="submitting"
                    :disabled="listForbidden || !composerText.trim()"
                    @click="addMessage"
                >提交回复</el-button>
            </div>
        </div>
    </div>
</template>

<script>
import { addMessage, getMessageList, updateMessage } from '@/api/px/blog/message';
import { sanitizeHtml } from '@/utils/sanitizeHtml';
import { isForbidden } from '@/utils/request';
import { useNarrowScreen } from '@/composables/useNarrowScreen';

export default {
    name: 'AdminMessageBoard',
    props: {
        articleId: {
            default: ''
        },
        messageType: {
            type: String,
            default: '0'
        }
    },
    setup() {
        const { isNarrow } = useNarrowScreen(992);
        return { isNarrow };
    },
    data() {
        return {
            loading: true,
            listRequest: 0,
            listError: '',
            listForbidden: false,
            acting: false,
            actionError: '',
            lastFailedAction: null,
            submitting: false,
            leaveMessageList: [],
            total: 0,
            filterForm: {
                keyword: '',
                state: ''
            },
            queryParams: {
                pageNum: 1,
                pageSize: 50,
                articleId: this.articleId,
                messageBoard: this.messageType
            },
            composerText: '',
            messageForm: {
                articleId: this.articleId,
                replyId: '',
                replyUserId: '',
                parentId: '',
                content: '',
                contentHtml: '',
                authorName: '',
                authorMailbox: '',
                authorHeader: '',
                messageBoard: this.messageType
            },
            replyMessage: {
                id: '',
                authorName: '',
                nickName: ''
            }
        };
    },
    computed: {
        hasActiveFilter() {
            return Boolean(this.filterForm.keyword.trim() || this.filterForm.state);
        },
        filteredList() {
            const kw = this.filterForm.keyword.trim().toLowerCase();
            const st = this.filterForm.state;
            return (this.leaveMessageList || []).filter(item => {
                if (item.state === '2' || item.state === '3') return false;
                if (st && String(item.state) !== String(st)) return false;
                if (!kw) return true;
                const author = (item.authorName || item.nickName || '').toLowerCase();
                const content = String(item.content || '').replace(/<[^>]+>/g, '').toLowerCase();
                return author.includes(kw) || content.includes(kw);
            });
        }
    },
    watch: {
        articleId: {
            handler(newValue) {
                this.queryParams.articleId = newValue;
                this.messageForm.articleId = newValue;
                this.getLeaveMessage();
            },
            immediate: true
        },
        isNarrow() {
            this.$nextTick(() => {
                this.$refs.messageTableRef?.doLayout?.();
            });
        }
    },
    mounted() {
        if (!this.articleId) {
            this.getLeaveMessage();
        }
    },
    methods: {
        sanitizeHtml,
        stateLabel(state) {
            if (state === '0') return '待查阅';
            if (state === '1') return '已查阅';
            if (state === '3') return '已删除';
            return '已查阅';
        },
        getReplyAuthor(replyId) {
            const hit = this.leaveMessageList.find(m => m.id === replyId);
            return hit ? (hit.authorName || hit.nickName || '访客') : `#${replyId}`;
        },
        resetFilter() {
            this.filterForm.keyword = '';
            this.filterForm.state = '';
        },
        async getLeaveMessage() {
            const req = ++this.listRequest;
            this.loading = true;
            try {
                const res = await getMessageList({ ...this.queryParams });
                if (req !== this.listRequest) return;
                this.leaveMessageList = res.rows || [];
                this.total = res.total || 0;
                this.listError = '';
                this.listForbidden = false;
            } catch (error) {
                if (req !== this.listRequest) return;
                this.listForbidden = isForbidden(error);
                this.listError = this.listForbidden ? '当前账号没有权限查看留言列表' : '留言列表加载失败';
            } finally {
                if (req === this.listRequest) {
                    this.loading = false;
                    this.$nextTick(() => {
                        this.$refs.messageTableRef?.doLayout?.();
                    });
                }
            }
        },
        /** 查阅操作（仅查阅与删除，无驳回、无作者通知） */
        async handleReview(row) {
            await this.runStateChange(row, '1');
        },
        /** 删除操作（删除前二次确认，失败保留原行与筛选） */
        async deleteMessage(row) {
            await this.runStateChange(row, '3');
        },
        async runStateChange(row, targetState) {
            if (this.listForbidden || this.acting) return;
            const action = targetState === '1' ? '查阅' : '删除';
            const author = row.authorName || row.nickName;
            const subject = author ? `${author}的留言` : `留言 #${row.id}`;
            this.acting = true;
            try {
                try {
                    await this.$confirm(
                        `确认将${subject}标为${targetState === '1' ? '已查阅' : '已删除'}？`,
                        action,
                        {
                            confirmButtonText: '确定',
                            cancelButtonText: '取消',
                            type: 'warning'
                        }
                    );
                } catch {
                    return;
                }
                this.actionError = '';
                this.lastFailedAction = null;
                await updateMessage({ id: row.id, state: targetState });
                this.msgSuccess(`${action}成功`);
                await this.getLeaveMessage();
            } catch (error) {
                this.lastFailedAction = { row, targetState };
                this.actionError = isForbidden(error)
                    ? `没有权限${action}这条留言`
                    : `${action}失败，已保留原记录与筛选条件`;
            } finally {
                this.acting = false;
            }
        },
        retryLastAction() {
            if (!this.lastFailedAction) return;
            const { row, targetState } = this.lastFailedAction;
            this.runStateChange(row, targetState);
        },
        reply(message) {
            this.messageForm.replyId = message.id;
            this.messageForm.replyUserId = message.createBy || '';
            this.messageForm.parentId = message.id;
            this.replyMessage = {
                id: message.id,
                authorName: message.authorName || '',
                nickName: message.nickName || ''
            };
            this.$nextTick(() => {
                this.$refs.composerInputRef?.focus?.();
            });
        },
        deleteReply() {
            this.messageForm.replyId = '';
            this.messageForm.replyUserId = '';
            this.messageForm.parentId = '';
            this.replyMessage = { id: '', authorName: '', nickName: '' };
        },
        async addMessage() {
            const text = this.composerText.trim();
            if (!text) {
                this.$message.error('发送内容不能为空，请重新输入');
                return;
            }
            this.submitting = true;
            try {
                this.messageForm.content = text;
                const res = await addMessage({ ...this.messageForm });
                if (res && (res.code === 200 || res.data === 1)) {
                    this.$notify.success('回复已提交');
                    this.composerText = '';
                    this.deleteReply();
                    await this.getLeaveMessage();
                }
            } catch (error) {
                this.actionError = isForbidden(error) ? '没有权限提交回复' : '回复提交失败，内容已保留，请重试';
            } finally {
                this.submitting = false;
            }
        }
    }
};
</script>

<style lang="scss" scoped>
.pnkx-message-board {
    display: flex;
    flex-direction: column;
    gap: 14px;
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

    :deep(.el-form-item) {
        margin-bottom: 0;
        margin-right: 0;
    }

    :deep(.el-input),
    :deep(.el-select) {
        width: 176px;
    }
}

.table-main-area {
    background: var(--pnkx-surface);
    border: 1px solid var(--pnkx-border);
    border-radius: var(--pnkx-radius-lg);
    overflow: hidden;
}

.header-photo {
    display: inline-flex;
    align-items: center;
    justify-content: center;

    .header-picture {
        width: 36px;
        height: 36px;
        border-radius: 50%;
        overflow: hidden;
        border: 1px solid var(--pnkx-border);
    }
}

.author-cell {
    color: var(--pnkx-text);
    font-weight: 500;
}

.reply-quote {
    font-size: 12px;
    color: var(--pnkx-primary);
    margin-bottom: 4px;
}

.content {
    color: var(--pnkx-text);
    font-size: 14px;
    line-height: 1.55;
    word-break: break-word;

    :deep(p) {
        margin: 0;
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

.row-actions {
    display: inline-flex;
    align-items: center;
    justify-content: center;
    gap: 6px;
    flex-wrap: nowrap;

    :deep(.el-button + .el-button) {
        margin-left: 0;
    }
}

.table-empty {
    padding: 28px 0;
    color: var(--pnkx-text-muted);

    p {
        margin: 0 0 10px;
    }
}

.message-composer {
    background: var(--pnkx-surface);
    border: 1px solid var(--pnkx-border);
    border-radius: var(--pnkx-radius-lg);
    padding: 14px 16px;
    display: flex;
    flex-direction: column;
    gap: 10px;
}

.composer-reply-bar {
    display: flex;
    align-items: center;
    justify-content: space-between;
    font-size: 13px;
    color: var(--pnkx-text-secondary);
    padding: 6px 10px;
    background: var(--pnkx-surface-muted);
    border-radius: var(--pnkx-radius-sm);

    strong {
        color: var(--pnkx-primary);
    }
}

.composer-body {
    display: flex;
    align-items: flex-end;
    gap: 12px;
}

@media (max-width: 991.98px) {
    .pnkx-filter-form {
        padding: 12px;

        :deep(.el-input),
        :deep(.el-select) {
            width: 148px;
        }
    }

    .composer-body {
        flex-direction: column;
        align-items: stretch;
    }
}
</style>
