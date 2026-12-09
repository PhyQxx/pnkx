<template>
    <div class="m-page family-page">
        <div class="family-shell">
            <div v-if="loadError" class="m-card family-state">
                <p class="family-state__err">{{ loadError }}</p>
                <van-button type="primary" size="small" round @click="load">重试加载</van-button>
            </div>

            <div v-else-if="loading" class="m-card family-state">
                <van-loading size="22px" color="var(--pnkx-primary)">加载家庭与情侣空间…</van-loading>
            </div>

            <div v-else-if="!spaces.length" class="m-empty">
                <span>暂无家庭或情侣空间</span>
                <span class="family-empty-sub">可在电脑版管理端「数据权限群组」创建并邀请成员</span>
            </div>

            <div v-for="space in spaces" :key="space.id" class="m-card family-card" @click="toggle(space)">
                <div class="family-head">
                    <div class="family-head__left">
                        <span class="family-head__title">{{ space.groupName }}</span>
                        <span class="family-head__type">{{ space.spaceType === 'couple' ? '情侣空间' : '家庭空间' }}</span>
                    </div>
                    <button type="button" class="family-head__toggle" @click.stop="toggle(space)">
                        {{ expandedId === space.id ? '收起' : '详情' }}
                    </button>
                </div>
                <div class="family-modules">
                    <span v-for="item in labels(space.visibilityJson)" :key="item" class="family-tag">{{ item }}</span>
                </div>

                <div v-if="expandedId === space.id" class="family-detail">
                    <div v-for="member in (space.members || [])" :key="member.id || member.userId" class="family-member">
                        <span>{{ member.nickName || `用户 ${member.userId}` }}</span>
                        <span class="family-member__actions">
                            <span class="m-text-secondary">{{ roleLabel(member.role) }}</span>
                            <button
                                v-if="String(space.ownerUserId) === currentUserId && String(member.userId) !== currentUserId"
                                type="button"
                                class="family-transfer"
                                @click.stop="transfer(space, member)"
                            >转让</button>
                        </span>
                    </div>

                    <share-preview :group-id="space.id" :modules="parseModules(space.visibilityJson)" />

                    <div class="family-policy m-text-muted">
                        共享仅限上方业务域；私人日记与账单不会因成员身份自动开放；共享记录内的图片和链接引用会随正文显示，请先预览。退出会撤销后续共享访问并释放未完成认领，本人创建的数据仍归本人。
                    </div>

                    <van-button
                        v-if="String(space.ownerUserId) !== currentUserId"
                        block
                        round
                        type="danger"
                        plain
                        class="family-leave-btn"
                        @click.stop="leave(space)"
                    >退出空间</van-button>
                </div>
            </div>
        </div>
    </div>
</template>

<script>
import { getDataGroup, leaveDataGroup, listDataGroup, transferDataGroup } from '@/api/system/dataGroup'
import { mConfirm, mError, mSuccess } from '@/mobile/utils/ui'

const moduleLabels = { todo: '待办', shopping: '购物', meal: '餐饮', commemoration: '纪念日', budget: '共同预算', inventory: '库存', gift: '礼物' }

export default {
    name: 'MFamily',
    data() {
        return {
            spaces: [],
            expandedId: null,
            loading: true,
            loadError: ''
        }
    },
    computed: {
        currentUserId() {
            return String(this.$store.state.user.id || '')
        }
    },
    mounted() {
        this.load()
    },
    methods: {
        async load() {
            this.loading = true
            this.loadError = ''
            try {
                const response = await listDataGroup()
                this.spaces = response.rows || response.data || []
            } catch (e) {
                this.loadError = '空间列表加载失败，请稍后重试'
            } finally {
                this.loading = false
            }
        },
        async toggle(space) {
            if (this.expandedId === space.id) {
                this.expandedId = null
                return
            }
            try {
                const response = await getDataGroup(space.id)
                Object.assign(space, response.data || {})
                this.expandedId = space.id
            } catch (e) {
                mError('空间详情加载失败，请重试')
            }
        },
        parseModules(value) {
            try {
                return typeof value === 'string' ? JSON.parse(value || '[]') : (value || [])
            } catch (e) {
                return []
            }
        },
        labels(value) {
            return this.parseModules(value).map(item => moduleLabels[item] || item)
        },
        roleLabel(role) {
            return ({ owner: '所有者', admin: '管理员', member: '成员', viewer: '只读成员' })[role] || role
        },
        async transfer(space, member) {
            try {
                await mConfirm('转让所有权', `确认转让给 ${member.nickName || `用户 ${member.userId}`}？你将变为管理员。`)
            } catch (e) {
                return
            }
            await transferDataGroup(space.id, member.userId)
            mSuccess('已转让')
            await this.load()
            this.expandedId = null
        },
        async leave(space) {
            try {
                await mConfirm('退出空间', '退出后会立即失去共享访问权，确认继续？')
            } catch (e) {
                return
            }
            await leaveDataGroup(space.id)
            mSuccess('已退出')
            this.load()
        }
    }
}
</script>

<style lang="scss" scoped>
.family-shell {
    width: 100%;
    max-width: 680px;
    margin: 0 auto;
}

.family-state {
    text-align: center;
    padding: 28px 16px;

    &__err {
        margin: 0 0 12px;
        font-size: 13px;
        color: var(--pnkx-danger);
    }
}

.family-empty-sub {
    font-size: 12px;
    color: var(--pnkx-text-muted);
}

.family-head {
    display: flex;
    align-items: center;
    justify-content: space-between;
    gap: 8px;

    &__left {
        display: flex;
        align-items: center;
        flex-wrap: wrap;
        gap: 8px;
        min-width: 0;
    }

    &__title {
        font-size: 16px;
        font-weight: 600;
        color: var(--pnkx-text);
    }

    &__type {
        padding: 2px 8px;
        border-radius: 999px;
        background: var(--pnkx-primary-soft);
        color: var(--pnkx-primary);
        font-size: 12px;
        font-weight: 600;
    }

    &__toggle {
        min-height: 44px;
        min-width: 44px;
        padding: 0 8px;
        border: none;
        background: transparent;
        font-size: 13px;
        font-weight: 500;
        color: var(--pnkx-primary);
        flex-shrink: 0;
        cursor: pointer;
    }
}

.family-modules {
    display: flex;
    flex-wrap: wrap;
    gap: 6px;
    margin-top: 8px;
}

.family-tag {
    padding: 3px 10px;
    color: var(--pnkx-primary);
    background: var(--pnkx-primary-soft);
    border-radius: 999px;
    font-size: 12px;
}

.family-detail {
    margin-top: 12px;
    padding-top: 12px;
    border-top: 1px solid var(--pnkx-border-soft);
}

.family-member {
    display: flex;
    align-items: center;
    justify-content: space-between;
    min-height: 44px;
    color: var(--pnkx-text-secondary);
    font-size: 14px;

    &__actions {
        display: flex;
        align-items: center;
        gap: 10px;
    }
}

.family-transfer {
    min-height: 44px;
    padding: 0 8px;
    border: none;
    background: transparent;
    color: var(--pnkx-primary);
    font-weight: 600;
    cursor: pointer;
}

.family-policy {
    margin-top: 12px;
    line-height: 1.6;
    font-size: 12px;
}

.family-leave-btn {
    margin-top: 12px;
    min-height: 44px;
}
</style>
