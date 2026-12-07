<!--
 * @File: manage
 * @Author: PHY
 * @Date: 2022/5/22 10:19
 * @Description: 卡券页面
-->
<template>
    <div class="card-page">
        <header class="pnkx-page-head">
            <div class="pnkx-page-head__copy">
                <h1 class="pnkx-page-head__title">情侣卡券</h1>
                <p class="pnkx-page-head__desc">查看个人卡券、维护卡券库与追踪三态核销记录</p>
            </div>
            <div class="pnkx-page-head__actions">
                <el-button size="small" icon="Refresh" :loading="loading" @click="getMyCards">刷新</el-button>
            </div>
        </header>

        <el-alert v-if="loadError" :title="loadError" type="error" :closable="false" show-icon class="pnkx-state-banner">
            <template #default>
                <el-button link type="primary" @click="getMyCards">重试</el-button>
            </template>
        </el-alert>

        <el-tabs v-model="activeTab" class="card-tabs">
            <el-tab-pane label="我的卡券" name="mine">
                <div class="card-mine-container">
                    <div class="mine-summary">
                        <span class="mine-summary__title">我的卡券</span>
                        <span class="total-value">总价值：¥{{ totalValue }}</span>
                    </div>
                    <el-row v-loading="loading" :gutter="16" class="my-card">
                        <el-col v-for="item in list" :key="item.id" :xs="24" :sm="24" :md="12" class="one-card">
                            <div class="card">
                    <div class="left">
                        <el-image :preview-src-list="[item.logo]"
                                  :src="item.thumbnail || item.logo"
                                  fit="scale-down"
                                  class="card-logo">
                            <template #error>
                                <div class="image-slot invalid-svg">
                                    <svg-icon icon-class="已失效2"/>
                                </div>
                            </template>
                        </el-image>
                        <div class="right">
                            <div class="title">{{ item.title || item.cardName }}</div>
                            <div class="pinyin">{{ item.pinyin }}</div>
                            <el-popover
                                :content="item.describe || item.cardDesc"
                                placement="bottom-start"
                                trigger="hover">
                                <template #reference>
                                    <div class="describe">{{ item.describe || item.cardDesc || '暂无描述' }}</div>
                                </template>
                            </el-popover>
                        </div>
                    </div>
                    <div class="function">
                        <el-button size="small" type="primary" plain @click="handleUseCard(item)">使用卡券</el-button>
                        <div class="number">
                            剩余：{{ item.cardNumber ?? Math.max(0, (item.totalCount || 0) - (item.usedCount || 0)) }} 张
                        </div>
                    </div>
                </div>
            </el-col>
            <el-col v-if="!loading && list.length < 1" :span="24">
                <el-empty description="暂无可用卡券" />
            </el-col>
                    </el-row>
                </div>
            </el-tab-pane>
            <el-tab-pane label="卡券管理" name="manage">
                <card-manage v-if="activeTab === 'manage'" />
            </el-tab-pane>
            <el-tab-pane label="使用记录" name="record">
                <card-record v-if="activeTab === 'record'" />
            </el-tab-pane>
        </el-tabs>
    </div>
</template>

<script>
import {getCardByUserId, useCard} from "@/api/px/life/card";
import chineseHelper from '@/utils/chineseHelper.js'
import CardManage from './manage.vue'
import CardRecord from './record.vue'

export default {
    name: "MyCard",
    components: { CardManage, CardRecord },
    data() {
        return {
            // 当前激活的 tab
            activeTab: 'mine',
            // 加载标志
            loading: false,
            loadError: '',
            // 我的卡券列表
            list: [],
            // 卡券总价值
            totalValue: 0
        }
    },
    mounted() {
        this.getMyCards()
    },
    methods: {
        /**
         * 使用卡券
         */
        handleUseCard(item) {
            this.$prompt(`确认使用${item.title}吗？请输入您的要求！`, '提示', {
                confirmButtonText: '确定',
                cancelButtonText: '取消',
                inputPattern: /\S/,
                inputErrorMessage: '请输入命令'
            }).then(({ value }) => {
                useCard({
                    cardId: item.cardId,
                    instructions: value
                }).then(res => {
                    this.$message.success('使用成功');
                    this.getMyCards();
                })
            }).catch(() => {
            });
        },
        /**
         * 获取我的卡券
         */
        getMyCards() {
            this.loading = true;
            this.loadError = '';
            getCardByUserId().then(res => {
                const raw = Array.isArray(res.data) ? res.data : (res.rows || []);
                this.list = raw.map(item => {
                    const name = item.title || item.cardName || '';
                    return {
                        ...item,
                        title: name,
                        pinyin: name ? chineseHelper.ConvertPinyin(name) : ''
                    };
                });
                this.totalValue = 0;
                this.list.forEach(item => {
                    const count = Number(item.cardNumber ?? Math.max(0, (item.totalCount || 0) - (item.usedCount || 0))) || 0;
                    const price = Number(item.money || 0) || 0;
                    this.totalValue += count * price;
                });
            }).catch(() => {
                this.loadError = '卡券列表加载失败，请重试';
            }).finally(() => {
                this.loading = false;
            });
        }
    }
}
</script>

<style lang='scss' scoped>
.card-page {
    min-height: calc(100vh - 84px);
    padding: 24px;
    background: var(--pnkx-bg);
    box-sizing: border-box;
    display: flex;
    flex-direction: column;
}

.card-tabs {
    background: var(--pnkx-surface);
    border: 1px solid var(--pnkx-border);
    border-radius: var(--pnkx-radius-lg);
    padding: 8px 18px 18px;
}

.mine-summary {
    display: flex;
    align-items: baseline;
    justify-content: space-between;
    padding: 8px 0 14px;
    border-bottom: 1px solid var(--pnkx-border-soft);
    margin-bottom: 16px;

    &__title {
        font-size: 16px;
        font-weight: 600;
        color: var(--pnkx-text);
    }
}

.total-value {
    font-size: 15px;
    color: var(--pnkx-primary);
    font-weight: 700;
    font-variant-numeric: tabular-nums;
}

.one-card {
    margin-bottom: 16px;

    .card {
        display: flex;
        border: 1px solid var(--pnkx-border);
        border-radius: var(--pnkx-radius-lg);
        padding: 16px;
        justify-content: space-between;
        gap: 12px;
        background: var(--pnkx-surface-muted);
        box-shadow: var(--pnkx-shadow-1);
        transition: border-color var(--duration-fast) var(--ease-default),
            box-shadow var(--duration-fast) var(--ease-default);

        &:hover {
            border-color: var(--pnkx-primary);
            box-shadow: var(--pnkx-shadow-2);
        }

        .left {
            display: flex;
            align-items: center;
            gap: 14px;
            min-width: 0;

            .card-logo {
                width: 64px;
                height: 64px;
                border-radius: var(--pnkx-radius-md);
                border: 1px solid var(--pnkx-border);
                background: var(--pnkx-surface);
                flex-shrink: 0;
            }

            .right {
                min-width: 0;

                .title {
                    font-size: 17px;
                    font-weight: 700;
                    color: var(--pnkx-text);
                }

                .pinyin {
                    margin: 2px 0 6px;
                    color: var(--pnkx-primary);
                    font-size: 12px;
                }

                .describe {
                    color: var(--pnkx-text-secondary);
                    font-size: 13px;
                    line-height: 1.5;
                    display: -webkit-box;
                    -webkit-box-orient: vertical;
                    -webkit-line-clamp: 2;
                    overflow: hidden;
                }
            }
        }

        .function {
            display: flex;
            flex-direction: column;
            align-items: flex-end;
            justify-content: space-between;
            flex-shrink: 0;
            gap: 10px;

            .number {
                color: var(--pnkx-danger);
                font-weight: 600;
                font-size: 13px;
                font-variant-numeric: tabular-nums;
            }
        }
    }
}

@media (max-width: 991.98px) {
    .card-page {
        padding: 14px;
    }

    .card-tabs {
        padding: 8px 12px 14px;
    }
}
</style>
