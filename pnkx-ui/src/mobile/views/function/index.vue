<template>
    <div class="function-page">
        <!-- Hero -->
        <div class="function-hero">
            <div>
                <div class="function-hero__title">生活助手</div>
                <div class="function-hero__subtitle">把日子过成喜欢的样子</div>
            </div>
            <button type="button" class="function-hero__search" aria-label="全局搜索" @click="openSearch">
                <van-icon name="search" />
            </button>
        </div>

        <!-- 快捷操作 -->
        <div class="function-quick m-card">
            <div class="function-quick__title">今天想做什么？</div>
            <div class="function-quick__items">
                <button type="button" class="function-quick__entry function-quick__entry--active" @click="handleQuick('/m/diary/edit')">
                    <van-icon class="function-quick__icon" name="edit" />
                    <span>写日记</span>
                </button>
                <button type="button" class="function-quick__entry" @click="handleQuick('/m/bookkeeping/record/add')">
                    <van-icon class="function-quick__icon" name="bill-o" />
                    <span>记一笔</span>
                </button>
                <button type="button" class="function-quick__entry" @click="handleQuick('/m/todo/edit')">
                    <van-icon class="function-quick__icon" name="add-o" />
                    <span>加待办</span>
                </button>
            </div>
        </div>

        <!-- 加载骨架（无缓存时） -->
        <div v-if="loading && manageList.length === 0" class="m-card">
            <van-skeleton :row="4" />
        </div>

        <!-- 异常提示（允许回落缓存） -->
        <div v-if="loadError" class="m-card function-error">
            <span>{{ loadError }}</span>
            <van-button size="small" type="primary" plain @click="getMenuList">重试</van-button>
        </div>

        <!-- 后端菜单驱动的分组宫格（生活助手与情侣空间统一走 MobileDataIcon 数据化渲染） -->
        <div v-for="(group, groupIndex) in manageList" :key="group.id" class="function-group">
            <div class="m-section-title" :class="'function-accent--' + (groupIndex % 4)">{{ group.name }}</div>
            <div class="m-card function-grid">
                <button
                    v-for="(menu, menuIndex) in group.children"
                    :key="menu.menuId"
                    type="button"
                    class="m-grid-item function-grid__cell"
                    :data-menu-id="menu.menuId"
                    :title="menu.menuName"
                    @click="changeGrid(menu)"
                >
                    <span class="m-grid-item__icon" :class="'function-scheme--' + ((groupIndex * 2 + menuIndex) % 4)">
                        <mobile-data-icon
                            :icon="menuIconSpec(menu).icon"
                            :default-vant="menuIconSpec(menu).defaultVant"
                            :size="24"
                        />
                    </span>
                    <span class="function-grid__name">{{ menu.menuName }}</span>
                </button>
            </div>
        </div>

        <!-- 空态 -->
        <div v-if="!loading && manageList.length === 0" class="m-empty">
            <span>暂无可用功能</span>
            <span class="m-text-muted">请在后台开启 App 菜单</span>
        </div>
    </div>
</template>

<script>
import { listByParams } from '@/api/system/menu'
import { uniappPathToMobile } from '@/mobile/router/map'
import { getMenuAppIconSpec } from '@/mobile/utils/icon'
import { showToast } from '@/mobile/utils/ui'
import MobileDataIcon from '@/mobile/components/MobileDataIcon.vue'

export default {
    name: 'MFunction',
    components: { MobileDataIcon },
    data() {
        return {
            // 管理列表（后端菜单驱动），本地缓存兜底
            manageList: JSON.parse(localStorage.getItem('bolgMenu') || '[]'),
            loading: true,
            loadError: ''
        }
    },
    activated() {
        this.getMenuList()
    },
    mounted() {
        this.getMenuList()
    },
    methods: {
        menuIconSpec(menu) {
            return getMenuAppIconSpec(menu)
        },
        openSearch() {
            // 搜索页按期上线，未注册前给出提示
            if (this.$router.resolve('/m/search').matched.length > 0) {
                this.$router.push('/m/search')
            } else {
                showToast('搜索功能即将上线')
            }
        },
        handleQuick(path) {
            if (this.$router.resolve(path).matched.length > 0) {
                this.$router.push(path)
            } else {
                showToast('功能即将上线')
            }
        },
        changeGrid(menu) {
            // 移动端路由：优先用 appPath（uniapp 路径），为空时按 path 推导（兼容旧菜单）
            const target = uniappPathToMobile(menu.appPath)
                || uniappPathToMobile('/pages_life/' + String(menu.path || '').replace(/\//g, '') + '/index')
            if (target && this.$router.resolve(target).matched.length > 0) {
                this.$router.push(target)
            } else {
                showToast('功能即将上线')
            }
        },
        /**
         * 获取路由（后端菜单驱动，isApp='1' 的菜单才显示）
         */
        getMenuList() {
            this.loadError = ''
            listByParams({ isApp: '1' }).then(res => {
                const groupMap = new Map()
                ;(res.data || []).forEach(item => {
                    let group = groupMap.get(item.parentId)
                    if (!group) {
                        group = { id: item.parentId, name: item.parentName, children: [] }
                        groupMap.set(item.parentId, group)
                    }
                    group.children.push(item)
                })
                this.manageList = Array.from(groupMap.values())
                localStorage.setItem('bolgMenu', JSON.stringify(this.manageList))
                this.loading = false
            }).catch(() => {
                this.loading = false
                this.loadError = this.manageList.length ? '菜单刷新失败，当前展示本地缓存' : '菜单加载失败，请重试'
            })
        }
    }
}
</script>

<style lang="scss" scoped>
.function-page {
    min-height: 100vh;
    padding: 12px 12px 24px;
    box-sizing: border-box;
    background: var(--pnkx-bg);
}

.function-error {
    display: flex;
    align-items: center;
    justify-content: space-between;
    gap: 10px;
    font-size: 13px;
    color: var(--pnkx-danger);
}

.function-hero {
    display: flex;
    align-items: center;
    justify-content: space-between;
    min-height: 76px;

    &__title {
        font-size: 24px;
        line-height: 1.2;
        font-weight: 700;
        color: var(--pnkx-text);
    }

    &__subtitle {
        margin-top: 6px;
        color: var(--pnkx-text-secondary);
        font-size: 13px;
    }

    &__search {
        width: 44px;
        height: 44px;
        border-radius: 50%;
        border: 1px solid var(--pnkx-border);
        background: var(--pnkx-surface);
        color: var(--pnkx-primary);
        font-size: 19px;
        display: flex;
        align-items: center;
        justify-content: center;
        box-shadow: var(--pnkx-shadow-1);
        cursor: pointer;

        &:active { opacity: 0.8; }
    }
}

.function-quick {
    padding: 14px 12px;

    &__title {
        font-size: 15px;
        font-weight: 600;
        color: var(--pnkx-text);
    }

    &__items {
        display: flex;
        margin-top: 12px;
    }

    &__entry {
        position: relative;
        width: 33.333%;
        min-height: 52px;
        border: none;
        background: transparent;
        padding: 4px 0;
        display: flex;
        flex-direction: column;
        align-items: center;
        justify-content: center;
        gap: 6px;
        color: var(--pnkx-text);
        font-size: 14px;
        cursor: pointer;

        &:not(:last-child)::after {
            content: '';
            position: absolute;
            top: 6px;
            right: 0;
            width: 1px;
            height: 40px;
            background: var(--pnkx-border);
        }

        &--active { color: var(--pnkx-primary); font-weight: 600; }
    }

    &__icon { font-size: 22px; line-height: 1; }
}

.function-group { margin-bottom: 4px; }

.function-grid {
    display: grid;
    grid-template-columns: repeat(4, minmax(0, 1fr));
    gap: 12px 8px;
    padding: 14px 10px 12px;

    &__cell {
        border: none;
        background: transparent;
        padding: 4px 2px;
        min-height: 68px;
        justify-content: center;
    }

    &__name {
        font-size: 12px;
        color: var(--pnkx-text-secondary);
        font-weight: 500;
        max-width: 100%;
        overflow: hidden;
        text-overflow: ellipsis;
        white-space: nowrap;
    }
}

// Direction C 统一克制分组条
.function-accent {
    &--0::before { background: var(--pnkx-primary); }
    &--1::before { background: var(--pnkx-success); }
    &--2::before { background: var(--pnkx-warning); }
    &--3::before { background: var(--pnkx-info); }
}

// Direction C 低饱和柔和图标底板（随明暗主题自适应，保障图标清晰辨识）
.function-scheme {
    &--0 { background: var(--pnkx-primary-soft); color: var(--pnkx-primary); }
    &--1 { background: var(--pnkx-success-soft); color: var(--pnkx-success); }
    &--2 { background: var(--pnkx-warning-soft); color: var(--pnkx-warning); }
    &--3 { background: var(--pnkx-info-soft); color: var(--pnkx-info); }
}
</style>
