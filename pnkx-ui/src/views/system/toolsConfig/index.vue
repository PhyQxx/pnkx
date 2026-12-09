<!--
 * @File: toolsConfig
 * @Author: PHY
 * @Description: 小程序工具台配置（系统配置-小程序配置）
 *               工具列表存储于 sys_config 表，config_key = sys.tools.list，value 为 JSON 数组
-->
<template>
    <div class="app-container tools-config-page" :class="{ 'pnkx-table-layout': activeTab === 'stats' }">
        <el-alert v-if="loadError" :title="loadError" type="error" :closable="false" show-icon class="pnkx-state-banner">
            <template #default>
                <el-button link type="primary" @click="loadConfig">重新加载</el-button>
            </template>
        </el-alert>

        <div class="config-tab-section" :class="{ 'pnkx-table-layout': activeTab === 'stats' }">
            <div v-if="activeTab === 'config'" class="config-tab-actions">
                <el-button type="primary" icon="Plus" size="small" @click="handleAdd">添加工具</el-button>
                <el-button type="success" icon="Check" size="small" :loading="saving" @click="handleSave">保存配置</el-button>
            </div>
            <el-tabs v-model="activeTab" class="config-tabs" :class="{ 'pnkx-table-tabs': activeTab === 'stats' }">
                <el-tab-pane label="工具配置" name="config">
                    <el-card shadow="never" class="config-card">
                        <template #header>
                            <div class="card-header">
                                <div class="card-header-left">
                                    <el-icon class="header-icon"><Tools/></el-icon>
                                    <span class="header-title">小程序工具台列表</span>
                                </div>
                                <div class="card-header-right">
                                    <span class="tool-count">共 {{ toolList.length }} 项</span>
                                </div>
                            </div>
                        </template>

                        <el-alert
                            title="此处的工具列表将展示在小程序「工具箱」首页。每个工具需配置图标、名称、描述、类型（页面跳转/网页链接）及目标地址。"
                            type="info"
                            :closable="false"
                            show-icon
                            style="margin-bottom: 16px"
                        />

                        <el-table
                            ref="toolTableRef"
                            v-loading="loading"
                            :data="toolList"
                            border
                            empty-text="暂无工具，点击右上角「添加工具」"
                        >
                            <el-table-column v-if="!isNarrow" label="排序" width="70" align="center">
                                <template v-slot="scope">
                                    <span>{{ scope.$index + 1 }}</span>
                                </template>
                            </el-table-column>
                            <el-table-column label="图标" width="76" align="center">
                                <template v-slot="scope">
                                    <div class="icon-preview" :style="{ background: (scope.row.color || 'var(--pnkx-primary)') + '1f' }">
                                        <svg-icon :icon-class="scope.row.icon || 'tool'" :style="{ color: scope.row.color || 'var(--pnkx-primary)' }"/>
                                    </div>
                                </template>
                            </el-table-column>
                            <el-table-column label="名称" prop="name" align="center" min-width="110"/>
                            <el-table-column v-if="!isNarrow" label="描述" prop="desc" align="center" min-width="170" :show-overflow-tooltip="true"/>
                            <el-table-column label="类型" width="84" align="center">
                                <template v-slot="scope">
                                    <el-tag :type="scope.row.type === 'web' ? 'warning' : 'success'" size="small">
                                        {{ scope.row.type === 'web' ? '网页' : '页面' }}
                                    </el-tag>
                                </template>
                            </el-table-column>
                            <el-table-column v-if="!isNarrow" label="跳转地址" prop="target" align="center" min-width="190" :show-overflow-tooltip="true"/>
                            <el-table-column label="启用" width="80" align="center">
                                <template v-slot="scope">
                                    <el-switch v-model="scope.row.enabled" @change="handleEnabledChange"/>
                                </template>
                            </el-table-column>
                            <el-table-column label="操作" width="228" align="center">
                                <template v-slot="scope">
                                    <div class="row-actions">
                                        <el-button size="small" link type="primary" icon="Top" :disabled="scope.$index === 0" @click="moveUp(scope.$index)">上移</el-button>
                                        <el-button size="small" link type="primary" icon="Bottom" :disabled="scope.$index === toolList.length - 1" @click="moveDown(scope.$index)">下移</el-button>
                                        <el-button size="small" link type="primary" icon="Edit" @click="handleEdit(scope.row, scope.$index)">编辑</el-button>
                                        <el-button size="small" link type="danger" icon="Delete" @click="handleRemove(scope.$index)">删除</el-button>
                                    </div>
                                </template>
                            </el-table-column>
                        </el-table>

                        <!-- 预览区 -->
                        <div class="preview-section">
                            <div class="preview-title">小程序预览效果</div>
                            <div class="phone-frame">
                                <div class="phone-screen">
                                    <div class="phone-header">工具箱</div>
                                    <div class="phone-subtitle">实用小工具集合，免登录即用</div>
                                    <div class="phone-list" v-if="toolList.length">
                                        <div v-for="(tool, index) in toolList" :key="index" class="phone-item" :class="{ 'phone-item--disabled': tool.enabled === false }">
                                            <div class="phone-icon" :style="{ background: tool.color + '1f' }">
                                                <svg-icon :icon-class="tool.icon || 'tool'" :style="{ color: tool.color }"/>
                                            </div>
                                            <div class="phone-info">
                                                <div class="phone-name">{{ tool.name }}</div>
                                                <div class="phone-desc">{{ tool.desc }}</div>
                                            </div>
                                            <el-icon class="phone-arrow"><ArrowRight/></el-icon>
                                        </div>
                                    </div>
                                    <div v-else class="phone-empty">暂无工具</div>
                                </div>
                            </div>
                        </div>
                    </el-card>
                </el-tab-pane>
                <el-tab-pane label="使用统计" name="stats" class="pnkx-table-layout" lazy>
                    <ToolUseStats/>
                </el-tab-pane>
            </el-tabs>
        </div>

        <!-- 添加/编辑对话框 -->
        <el-dialog :title="dialog.title" v-model="dialog.open" width="560px" append-to-body>
            <el-form ref="toolForm" :model="dialog.form" :rules="dialog.rules" label-width="90px">
                <el-form-item label="工具ID" prop="id">
                    <el-input v-model="dialog.form.id" placeholder="唯一标识，如 wallpaper、blog（英文）"/>
                </el-form-item>
                <el-form-item label="名称" prop="name">
                    <el-input v-model="dialog.form.name" placeholder="如：壁纸下载"/>
                </el-form-item>
                <el-form-item label="描述" prop="desc">
                    <el-input v-model="dialog.form.desc" placeholder="一句话描述"/>
                </el-form-item>
                <el-form-item label="图标" prop="icon">
                    <el-input v-model="dialog.form.icon" placeholder="svg 图标名，如：picture、article"/>
                    <div class="form-tip">
                        可用图标：picture（壁纸）、article（文章）、tool、setting、user、edit、message、log 等
                    </div>
                </el-form-item>
                <el-form-item label="主题色" prop="color">
                    <el-color-picker v-model="dialog.form.color"/>
                    <span class="color-value">{{ dialog.form.color }}</span>
                </el-form-item>
                <el-form-item label="跳转类型" prop="type">
                    <el-radio-group v-model="dialog.form.type">
                        <el-radio label="page">页面跳转（小程序内部页面）</el-radio>
                        <el-radio label="web">网页链接（外部网页/博客后台）</el-radio>
                    </el-radio-group>
                </el-form-item>
                <el-form-item label="跳转地址" prop="target">
                    <el-input
                        v-model="dialog.form.target"
                        :placeholder="dialog.form.type === 'web' ? 'https://pnkx.top' : '/pages_life/wallpaper/index'"
                    />
                </el-form-item>
                <el-form-item label="是否启用" prop="enabled">
                    <el-switch v-model="dialog.form.enabled"/>
                    <span class="form-tip" style="margin-left: 12px">{{ dialog.form.enabled ? '启用：小程序工具台展示该工具' : '禁用：小程序工具台不展示该工具' }}</span>
                </el-form-item>
            </el-form>
            <template #footer>
                <div class="dialog-footer">
                    <el-button @click="dialog.open = false">取 消</el-button>
                    <el-button type="primary" @click="submitDialog">确 定</el-button>
                </div>
            </template>
        </el-dialog>
    </div>
</template>

<script>
import { listConfig, updateConfig, addConfig } from '@/api/system/config'
import { Tools, ArrowRight } from '@element-plus/icons-vue'
import { useNarrowScreen } from '@/composables/useNarrowScreen'
import ToolUseStats from '@/views/px/life/toolUseLog/stats.vue'

const CONFIG_KEY = 'sys.tools.list'

export default {
    name: 'ToolsConfig',
    components: {Tools, ArrowRight, ToolUseStats},
    setup() {
        const { isNarrow } = useNarrowScreen(992)
        return { isNarrow }
    },
    data() {
        return {
            activeTab: 'config',
            loading: false,
            saving: false,
            loadError: '',
            // 已存在的配置ID（编辑用），新增时为空
            configId: null,
            toolList: [],
            dialog: {
                open: false,
                title: '',
                editIndex: -1,
                form: {},
                rules: {
                    id: [{required: true, message: '请输入工具ID', trigger: 'blur'}],
                    name: [{required: true, message: '请输入名称', trigger: 'blur'}],
                    type: [{required: true, message: '请选择跳转类型', trigger: 'change'}],
                    target: [{required: true, message: '请输入跳转地址', trigger: 'blur'}]
                }
            }
        }
    },
    watch: {
        isNarrow() {
            this.$nextTick(() => {
                this.$refs.toolTableRef?.doLayout?.()
            })
        }
    },
    created() {
        this.loadConfig()
    },
    methods: {
        /** 加载配置（用 listConfig 按 configKey 查询，拿到完整对象含 configId） */
        loadConfig() {
            this.loading = true
            this.loadError = ''
            listConfig({ configKey: CONFIG_KEY }).then(res => {
                const row = (res.rows || []).find(r => r.configKey === CONFIG_KEY)
                if (row) {
                    this.configId = row.configId
                    try {
                        this.toolList = JSON.parse(row.configValue || '[]')
                        // 兼容老数据：缺 enabled 字段的工具默认为启用
                        this.toolList.forEach(t => {
                            if (t.enabled === undefined || t.enabled === null) {
                                t.enabled = true
                            }
                        })
                    } catch (e) {
                        this.toolList = []
                    }
                } else {
                    // 配置不存在，初始化默认工具
                    this.configId = null
                    this.toolList = this.getDefaultTools()
                }
            }).catch(() => {
                this.configId = null
                this.loadError = '工具台配置加载失败，当前展示默认预设，可重试或修改后保存'
                this.toolList = this.getDefaultTools()
            }).finally(() => {
                this.loading = false
                this.$nextTick(() => {
                    this.$refs.toolTableRef?.doLayout?.()
                })
            })
        },

        /** 默认工具（首次配置时用） */
        getDefaultTools() {
            return [
                {
                    id: 'wallpaper',
                    name: '壁纸下载',
                    icon: 'picture',
                    color: 'var(--pnkx-primary)',
                    desc: '精选高清壁纸，一键保存到相册',
                    type: 'page',
                    target: '/pages_life/wallpaper/index',
                    enabled: true
                },
                {
                    id: 'blog',
                    name: '博客后台',
                    icon: 'article',
                    color: 'var(--pnkx-success)',
                    desc: '管理文章、照片与博客内容',
                    type: 'web',
                    target: 'https://pnkx.top',
                    enabled: true
                }
            ]
        },

        /** 切换启用状态（仅提示需保存，不立即生效） */
        handleEnabledChange(val) {
            this.$message.success(val ? '已启用，记得保存' : '已禁用，记得保存')
        },

        /** 添加工具 */
        handleAdd() {
            this.dialog.title = '添加工具'
            this.dialog.editIndex = -1
            this.dialog.form = {
                id: '',
                name: '',
                desc: '',
                icon: 'tool',
                color: 'var(--pnkx-primary)',
                type: 'page',
                target: '',
                enabled: true
            }
            this.dialog.open = true
        },

        /** 编辑工具 */
        handleEdit(row, index) {
            this.dialog.title = '编辑工具'
            this.dialog.editIndex = index
            this.dialog.form = JSON.parse(JSON.stringify(row))
            this.dialog.open = true
        },

        /** 提交对话框 */
        submitDialog() {
            this.$refs.toolForm.validate(valid => {
                if (!valid) return
                if (this.dialog.editIndex >= 0) {
                    this.toolList.splice(this.dialog.editIndex, 1, {...this.dialog.form})
                } else {
                    this.toolList.push({...this.dialog.form})
                }
                this.dialog.open = false
                this.$message.success(this.dialog.editIndex >= 0 ? '已修改，记得保存' : '已添加，记得保存')
            })
        },

        /** 删除工具 */
        handleRemove(index) {
            this.$confirm('确定删除该工具吗？', '提示', {
                confirmButtonText: '确定',
                cancelButtonText: '取消',
                type: 'warning'
            }).then(() => {
                this.toolList.splice(index, 1)
                this.$message.success('已删除，记得保存')
            }).catch(() => {})
        },

        /** 上移 */
        moveUp(index) {
            if (index === 0) return
            const list = this.toolList
            ;[list[index - 1], list[index]] = [list[index], list[index - 1]]
            this.toolList = [...list]
        },

        /** 下移 */
        moveDown(index) {
            if (index === this.toolList.length - 1) return
            const list = this.toolList
            ;[list[index], list[index + 1]] = [list[index + 1], list[index]]
            this.toolList = [...list]
        },

        /** 保存配置到 sys_config */
        handleSave() {
            this.$confirm('确定保存工具台配置吗？保存后小程序立即生效。', '提示', {
                confirmButtonText: '确定',
                cancelButtonText: '取消',
                type: 'warning'
            }).then(() => {
                this.saving = true
                const payload = {
                    configName: '小程序工具台工具列表',
                    configKey: CONFIG_KEY,
                    configValue: JSON.stringify(this.toolList),
                    configType: 'miniprogram',
                    remark: '工具台首页展示的工具列表（JSON 数组）'
                }
                let promise
                if (this.configId) {
                    payload.configId = this.configId
                    promise = updateConfig(payload)
                } else {
                    promise = addConfig(payload)
                }
                promise.then(res => {
                    this.$message.success('保存成功')
                    // 新增后需要重新加载拿到 configId
                    this.loadConfig()
                }).catch(err => {
                    // 显式提示错误，避免请求失败时"无反应"
                    this.$message.error('保存失败：' + (err && err.message ? err.message : err))
                }).finally(() => {
                    this.saving = false
                })
            }).catch(() => {})
        }
    }
}
</script>

<style lang="scss" scoped>
.tools-config-page {
    padding: 20px;
    background: var(--pnkx-bg);

    &:not(.pnkx-table-layout) {
        min-height: calc(100vh - 84px);
    }
}

.config-tab-section {
    --config-tab-height: 40px;
    position: relative;
}

.config-tabs > :deep(.el-tabs__header) {
    height: var(--config-tab-height);
}

.config-tab-actions {
    position: absolute;
    inset-block-start: 0;
    inset-inline-end: 0;
    z-index: 1;
    height: var(--config-tab-height);
    display: flex;
    align-items: center;
    gap: 8px;

    :deep(.el-button + .el-button) {
        margin-inline-start: 0;
    }
}

.config-card {
    background: var(--pnkx-surface);
    border: 1px solid var(--pnkx-border);
    border-radius: var(--pnkx-radius-lg);

    .card-header {
        display: flex;
        align-items: center;
        justify-content: space-between;
        gap: 12px;

        .card-header-left {
            display: flex;
            align-items: center;

            .header-icon {
                font-size: 18px;
                margin-right: 8px;
                color: var(--pnkx-primary);
            }

            .header-title {
                font-size: 15px;
                font-weight: 600;
                color: var(--pnkx-text);
            }
        }

        .tool-count {
            font-size: 12px;
            color: var(--pnkx-text-muted);
            font-variant-numeric: tabular-nums;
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

.icon-preview {
    width: 38px;
    height: 38px;
    border-radius: 10px;
    display: flex;
    align-items: center;
    justify-content: center;
    margin: 0 auto;
    font-size: 18px;
    border: 1px solid var(--pnkx-border-soft);
}

.form-tip {
    font-size: 12px;
    color: var(--pnkx-text-muted);
    line-height: 1.6;
    margin-top: 4px;
}

.color-value {
    margin-left: 12px;
    color: var(--pnkx-text-secondary);
    font-size: 13px;
    font-variant-numeric: tabular-nums;
}

/* 预览区 */
.preview-section {
    margin-top: 24px;
    padding-top: 20px;
    border-top: 1px solid var(--pnkx-border-soft);

    .preview-title {
        font-size: 14px;
        font-weight: 600;
        color: var(--pnkx-text);
        margin-bottom: 14px;
    }
}

.phone-frame {
    width: min(340px, 100%);
    margin: 0 auto;
    border: 6px solid var(--pnkx-border);
    border-radius: 28px;
    overflow: hidden;
    box-shadow: var(--pnkx-shadow-2);
    background: var(--pnkx-bg);
}

.phone-screen {
    min-height: 440px;
}

.phone-header {
    background: var(--pnkx-surface);
    color: var(--pnkx-text);
    text-align: center;
    font-size: 16px;
    font-weight: 700;
    padding: 16px 12px 4px;
}

.phone-subtitle {
    background: var(--pnkx-surface);
    color: var(--pnkx-text-secondary);
    text-align: center;
    font-size: 12px;
    padding: 0 12px 14px;
    border-bottom: 1px solid var(--pnkx-border-soft);
}

.phone-list {
    padding: 14px 12px;
}

.phone-item {
    display: flex;
    align-items: center;
    background: var(--pnkx-surface);
    border: 1px solid var(--pnkx-border-soft);
    border-radius: 12px;
    padding: 12px;
    margin-bottom: 10px;
    box-shadow: var(--pnkx-shadow-1);
}

.phone-item--disabled {
    opacity: 0.56;
    position: relative;
}

.phone-item--disabled::after {
    content: '已禁用';
    position: absolute;
    top: 50%;
    right: 12px;
    transform: translateY(-50%);
    font-size: 11px;
    color: var(--pnkx-danger);
    background: var(--pnkx-danger-soft);
    padding: 2px 6px;
    border-radius: 4px;
}

.phone-icon {
    width: 40px;
    height: 40px;
    border-radius: 10px;
    display: flex;
    align-items: center;
    justify-content: center;
    font-size: 20px;
    margin-right: 12px;
    flex-shrink: 0;
}

.phone-info {
    flex: 1;
    min-width: 0;
}

.phone-name {
    font-size: 14px;
    font-weight: 600;
    color: var(--pnkx-text);
}

.phone-desc {
    font-size: 12px;
    color: var(--pnkx-text-secondary);
    margin-top: 3px;
    overflow: hidden;
    text-overflow: ellipsis;
    white-space: nowrap;
}

.phone-arrow {
    color: var(--pnkx-text-muted);
    flex-shrink: 0;
}

.phone-empty {
    text-align: center;
    color: var(--pnkx-text-muted);
    padding: 60px 0;
    font-size: 13px;
}

@media (max-width: 991.98px) {
    .tools-config-page {
        padding: 14px;
    }
}

@media (max-width: 480px) {
    .config-tabs > :deep(.el-tabs__header .el-tabs__item) {
        padding-inline: 4px;
    }

    .config-tab-actions {
        gap: 4px;

        :deep(.el-button) {
            padding-inline: 6px;
        }
    }
}
</style>
