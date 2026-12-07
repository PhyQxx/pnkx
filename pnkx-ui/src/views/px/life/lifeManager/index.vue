<!--
 * @File: lifeManager
 * @Description: 生活管家 - 菜谱库 / 餐饮计划 / 购物清单 合并页
-->
<template>
    <div class="life-manager-page">
        <div class="pnkx-page-head life-manager-head">
            <div class="pnkx-page-head__copy">
                <h2 class="pnkx-page-head__title">生活管家</h2>
                <p class="pnkx-page-head__desc">集中管理家庭日历、菜谱库、餐饮计划、购物清单与生活报告</p>
            </div>
        </div>
        <div class="life-manager-shell">
            <el-tabs v-model="activeTab" class="life-manager-tabs">
                <el-tab-pane label="家庭日历" name="calendar">
                    <family-calendar v-if="activeTab === 'calendar'" />
                </el-tab-pane>
                <el-tab-pane label="菜谱库" name="recipe">
                    <recipe-center v-if="activeTab === 'recipe'" />
                </el-tab-pane>
                <el-tab-pane label="餐饮计划" name="meal">
                    <meal-center v-if="activeTab === 'meal'" />
                </el-tab-pane>
                <el-tab-pane label="购物清单" name="shopping">
                    <shopping-center v-if="activeTab === 'shopping'" />
                </el-tab-pane>
                <el-tab-pane label="生活报告" name="report">
                    <life-report v-if="activeTab === 'report'" :focus-history-id="focusHistoryId" />
                </el-tab-pane>
            </el-tabs>
        </div>
    </div>
</template>

<script>
import FamilyCalendar from '@/views/px/life/calendar/index.vue'
import RecipeCenter from '@/views/px/life/recipe/index.vue'
import MealCenter from '@/views/px/life/meal/index.vue'
import ShoppingCenter from '@/views/px/life/shopping/index.vue'
import LifeReport from '@/views/px/life/report/index.vue'

export default {
    name: 'LifeManager',
    components: { FamilyCalendar, RecipeCenter, MealCenter, ShoppingCenter, LifeReport },
    data() {
        return {
            activeTab: 'calendar',
            focusHistoryId: null
        }
    },
    watch: {
        // 同页面内仅 query 变化时（如从家庭日历点击生活报告事件）也要切换 Tab
        '$route.query.tab': {
            immediate: true,
            handler(tab) {
                if (tab && ['calendar', 'recipe', 'meal', 'shopping', 'report'].includes(tab)) {
                    this.activeTab = tab
                }
            }
        },
        '$route.query.historyId': {
            immediate: true,
            handler(id) {
                this.focusHistoryId = id || null
            }
        }
    }
}
</script>

<style lang="scss" scoped>
.life-manager-page {
    min-height: calc(100vh - 84px);
    padding: 18px 20px 28px;
    box-sizing: border-box;
    background: var(--pnkx-bg);
    display: flex;
    flex-direction: column;
    gap: 12px;
}

.life-manager-head {
    margin-bottom: 0;
}

.life-manager-shell {
    flex: 1;
    min-width: 0;
    background: var(--pnkx-surface);
    border: 1px solid var(--pnkx-border);
    border-radius: var(--pnkx-radius-lg);
    padding: 8px 16px 16px;
    box-shadow: var(--pnkx-shadow-1);
    display: flex;
    flex-direction: column;
}

.life-manager-tabs {
    flex: 1;
    display: flex;
    flex-direction: column;
    min-width: 0;

    :deep(.el-tabs__header) {
        margin-bottom: 12px;
    }

    :deep(.el-tabs__nav-scroll) {
        overflow-x: auto;
        scrollbar-width: none;

        &::-webkit-scrollbar {
            display: none;
        }
    }

    :deep(.el-tabs__nav) {
        white-space: nowrap;
    }

    :deep(.el-tabs__content) {
        flex: 1;
        overflow: visible;
    }
}

@media (max-width: 991.98px) {
    .life-manager-page {
        padding: 12px 12px 24px;
    }

    .life-manager-shell {
        padding: 6px 12px 14px;
    }
}
</style>
