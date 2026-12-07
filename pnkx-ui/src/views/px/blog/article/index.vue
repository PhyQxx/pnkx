<template>
    <div class="app-container pnkx-p1-page">
        <header class="pnkx-page-head">
            <div class="pnkx-page-head__copy">
                <h1 class="pnkx-page-head__title">文章管理</h1>
                <p class="pnkx-page-head__desc">按标题、分类、发布状态与可见性查找文章</p>
            </div>
            <div class="pnkx-page-head__actions">
                <el-button
                    type="primary"
                    icon="Plus"
                    @click="handleAdd"
                    v-hasPermi="['px:article:add']"
                >新增</el-button>
                <right-toolbar :showSearch="showSearch" @queryTable="getList" @update:showSearch="showSearch = $event"/>
            </div>
        </header>

        <el-form :model="queryParams" ref="queryForm" :inline="true" v-show="showSearch" class="pnkx-filter-form">
            <el-form-item label="关键字" prop="searchValue">
                <el-input
                    v-model="queryParams.searchValue"
                    placeholder="请输入关键字"
                    clearable
                    @keyup.enter="handleQuery"
                />
            </el-form-item>
            <el-form-item label="文章分类" prop="type">
                <el-select v-model="queryParams.type" placeholder="请选择文章分类" clearable>
                    <el-option
                        v-for="dict in typeOptions"
                        :key="dict.dictValue"
                        :label="dict.dictLabel"
                        :value="dict.dictValue"
                    />
                </el-select>
            </el-form-item>
            <el-form-item label="发布状态" prop="state">
                <el-select v-model="queryParams.state" placeholder="全部状态" clearable>
                    <el-option label="暂存" value="0" />
                    <el-option label="已发布" value="1" />
                </el-select>
            </el-form-item>
            <el-form-item label="可见性" prop="open">
                <el-select v-model="queryParams.open" placeholder="全部可见性" clearable>
                    <el-option label="公开" value="1" />
                    <el-option label="隐藏" value="0" />
                </el-select>
            </el-form-item>
            <el-form-item>
                <el-button type="primary" icon="Search" @click="handleQuery">搜索</el-button>
                <el-button icon="Refresh" @click="resetQuery">重置</el-button>
            </el-form-item>
        </el-form>

        <el-alert v-if="listError" :type="listForbidden ? 'warning' : 'error'" :closable="false" show-icon class="pnkx-state-banner">
            <template #title>
                {{ listError }}<template v-if="articleList.length">，仍显示上次加载的文章</template>
                <el-button link type="primary" :disabled="loading" @click="getList()">重试</el-button>
            </template>
        </el-alert>

        <div class="table-main-area">
            <el-table ref="articleTable" v-loading="loading" :data="articleList" :empty-text="loading || listError ? ' ' : '暂无数据'"
                      @selection-change="handleSelectionChange">
                <el-table-column v-if="!isNarrow" label="序号" width="64" align="center">
                    <template v-slot="scope">
                        <span class="pnkx-tabular">{{ scope.$index + 1 }}</span>
                    </template>
                </el-table-column>
                <el-table-column class-name="article-title" label="文章标题" min-width="200">
                    <template v-slot="scope">
                        <span class="theme-blue-text article-title-link" @click="goToArticle(scope.row)">{{ scope.row.title }}</span>
                        <div class="article-title-meta">
                            <span>{{ typeFormat(scope.row) || '未分类' }}</span>
                            <span v-if="scope.row.remark"> · {{ scope.row.remark }}</span>
                        </div>
                    </template>
                </el-table-column>
                <el-table-column v-if="!isNarrow" label="文章分类" align="center" prop="type" :formatter="typeFormat" width="110"/>
                <el-table-column v-if="!isNarrow" align="center" label="阅读量" prop="visitsNumber" width="84">
                    <template v-slot="scope">
                        <span class="pnkx-tabular">{{ scope.row.visitsNumber ?? 0 }}</span>
                    </template>
                </el-table-column>
                <el-table-column label="状态" align="center" width="88">
                    <template v-slot="scope">
                        <span class="pnkx-badge" :class="scope.row.state === '0' ? 'pnkx-badge--warning' : 'pnkx-badge--success'">
                            {{ scope.row.state === '0' ? '暂存' : '已发布' }}
                        </span>
                    </template>
                </el-table-column>
                <el-table-column align="center" label="是否公开" width="88">
                    <template v-slot="scope">
                        <span class="pnkx-badge" :class="scope.row.open === '1' ? 'pnkx-badge--primary' : ''">
                            {{ scope.row.open === '1' ? '公开' : '隐藏' }}
                        </span>
                    </template>
                </el-table-column>
                <el-table-column v-if="!isNarrow" label="创建人" align="center" prop="nickName" width="100"/>
                <el-table-column v-if="!isNarrow" label="创建时间" align="center" prop="createTime" width="160"/>
                <el-table-column v-if="!isNarrow" label="备注" align="center" prop="remark" min-width="120"/>
                <el-table-column label="操作" align="center" width="148" class-name="small-padding fixed-width">
                    <template #default="scope">
                        <div class="pnkx-row-actions">
                            <template v-if="!listForbidden && scope.row.createBy == $store.getters.id">
                                <el-button
                                    size="small"
                                    type="text"
                                    icon="Edit"
                                    @click="handleUpdate(scope.row)"
                                >修改</el-button>
                                <el-button
                                    size="small"
                                    type="text"
                                    icon="Delete"
                                    class="danger-link-btn"
                                    @click="handleDelete(scope.row)"
                                >删除</el-button>
                            </template>
                            <el-button
                                v-else
                                size="small"
                                type="text"
                                @click="goToArticle(scope.row)"
                            >查看</el-button>
                        </div>
                    </template>
                </el-table-column>
            </el-table>
        </div>

        <pagination
            v-show="total>queryParams.pageSize"
            :total="total"
            v-model:page="queryParams.pageNum"
            v-model:limit="queryParams.pageSize"
            @pagination="getList"
        />

    </div>
</template>

<script>
import {listArticleNotContent, delArticle, exportArticle} from "@/api/px/blog/article";
import {isForbidden} from '@/utils/request';
import {useNarrowScreen} from '@/composables/useNarrowScreen';

export default {
    name: "Articlemanager",
    components: {},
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
            // 文章表格数据
            articleList: [],
            // 弹出层标题
            title: "",
            // 是否显示弹出层
            open: false,
            // 文章分类字典
            typeOptions: [],
            // 查询参数
            queryParams: {
                pageNum: 1,
                pageSize: 10,
                searchValue: null,
                title: null,
                richText: null,
                type: null,
                state: null,
                open: null,
                createBy: null,
                createTime: null,
            },
            // 表单参数
            form: {},
            // 表单校验
            rules: {
                title: [
                    {required: true, message: "文章标题不能为空", trigger: "blur"}
                ],
                richText: [
                    {required: true, message: "文章内容不能为空", trigger: "blur"}
                ],
                type: [
                    {required: true, message: "文章分类不能为空", trigger: "change"}
                ],
            }
        };
    },
    watch: {
        isNarrow() {
            this.$nextTick(() => {
                this.$refs.articleTable?.doLayout?.();
            });
        }
    },
    created() {
        if (this.$route.query.type) {
            this.queryParams.type = this.$route.query.type
        }
        this.getList();
        this.getDicts("px_article_type").then(response => {
            this.typeOptions = response.data || [];
        }).catch(() => {});
    },
    methods: {
        /**
         * 跳转到文章详情
         */
        goToArticle(article) {
            this.$router.push('/blog/articledetails?adminArticleId='+article.id);
        },
        /** 查询文章列表 */
        async getList() {
            const request = ++this.listRequest;
            this.loading = true;
            try {
                const response = await listArticleNotContent({...this.queryParams});
                if (request !== this.listRequest) return;
                this.articleList = response.rows || [];
                this.total = response.total || 0;
                this.listError = '';
                this.listForbidden = false;
            } catch (error) {
                if (request !== this.listRequest) return;
                this.listForbidden = isForbidden(error);
                this.listError = this.listForbidden ? '没有权限查看文章列表' : '文章列表加载失败';
            } finally {
                if (request === this.listRequest) {
                    this.loading = false;
                    this.$nextTick(() => {
                        this.$refs.articleTable?.doLayout?.();
                    });
                }
            }
        },
        // 文章分类字典翻译
        typeFormat(row) {
            return this.selectDictLabel(this.typeOptions, row.type);
        },
        // 取消按钮
        cancel() {
            this.open = false;
            this.reset();
        },
        // 表单重置
        reset() {
            this.form = {
                id: null,
                title: null,
                content: null,
                richText: null,
                type: null,
                version: null,
                createBy: null,
                createTime: null,
                updateBy: null,
                updateTime: null,
                remark: null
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
            this.queryParams.state = null;
            this.queryParams.open = null;
            this.resetForm("queryForm");
            this.handleQuery();
        },
        // 多选框选中数据
        handleSelectionChange(selection) {
            this.ids = selection.map(item => item.id)
            this.single = selection.length !== 1
            this.multiple = !selection.length
        },
        /** 新增按钮操作 */
        handleAdd() {
            this.$router.push('/blog/articleedit')
        },
        /** 修改按钮操作 */
        handleUpdate(row) {
            this.$router.push({
                path: '/blog/articleedit',
                query: {
                    id: row.id
                }
            })
        },
        /** 提交按钮 */
        submitForm() {

        },
        /** 删除按钮操作 */
        handleDelete(row) {
            const ids = row.id || this.ids;
            this.$confirm(`是否确认删除文章《${row.title}》?`, "警告", {
                confirmButtonText: "确定",
                cancelButtonText: "取消",
                type: "warning"
            }).then(function () {
                return delArticle(ids);
            }).then(() => {
                this.getList();
                this.msgSuccess("删除成功");
            }).catch(() => {})
        },
        /** 导出按钮操作 */
        handleExport() {
            const queryParams = this.queryParams;
            this.$confirm('是否确认导出所有文章数据项?', "警告", {
                confirmButtonText: "确定",
                cancelButtonText: "取消",
                type: "warning"
            }).then(function () {
                return exportArticle(queryParams);
            }).then(response => {
                this.download(response.msg);
            }).catch(() => {})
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
        width: 172px;
    }
}

.article-title-link {
    display: block;
    font-weight: 600;
    line-height: 1.4;
}

.article-title-meta {
    font-size: 12px;
    color: var(--pnkx-text-secondary);
    margin-top: 2px;
    overflow: hidden;
    text-overflow: ellipsis;
    white-space: nowrap;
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
