<template>
    <div :class="classObj" class="app-wrapper" :style="{'--current-color': theme}">
        <div v-if="drawerOpen" class="drawer-bg" aria-hidden="true" @click="handleClickOutside"/>
        <sidebar id="pc-sidebar" ref="sidebarNavigation" class="sidebar-container"
                 :inert="device === 'mobile' && !drawerOpen" :role="drawerOpen ? 'dialog' : 'navigation'"
                 :aria-modal="drawerOpen || undefined" aria-label="后台导航" tabindex="-1" />
        <div :class="{hasTagsView:needTagsView}" class="main-container" :inert="drawerOpen">
            <div :class="{'fixed-header':fixedHeader, hasTagsView:needTagsView}">
                <navbar>
                    <template #quick-action>
                        <div v-if="!isWorkbenchRoute" class="quick-action-dock quick-action-dock--navbar" :inert="drawerOpen">
                            <button class="quick-action-trigger" type="button" aria-label="快捷菜单">
                                <span class="trigger-mark">快</span>
                                <span class="trigger-text">快捷</span>
                            </button>
                            <div class="quick-action-menu">
                                <button
                                    v-for="item in selectList"
                                    :key="item.name"
                                    class="quick-action-item"
                                    type="button"
                                    @click="item.func($event)"
                                >
                                    <span class="quick-action-icon">{{ item.icon }}</span>
                                    <span>{{ item.name }}</span>
                                </button>
                            </div>
                        </div>
                    </template>
                </navbar>
                <tags-view v-if="needTagsView"/>
            </div>
            <app-main/>
            <right-panel v-if="showSettings">
                <settings/>
            </right-panel>
        </div>
        <div v-if="isWorkbenchRoute" v-show="!drawerOpen" class="quick-action-dock">
            <button class="quick-action-trigger" type="button" aria-label="快捷菜单">
                <span class="trigger-mark">快</span>
                <span class="trigger-text">快捷</span>
            </button>
            <div class="quick-action-menu">
                <button
                    v-for="item in selectList"
                    :key="item.name"
                    class="quick-action-item"
                    type="button"
                    @click="item.func($event)"
                >
                    <span class="quick-action-icon">{{ item.icon }}</span>
                    <span>{{ item.name }}</span>
                </button>
            </div>
        </div>

        <!--  文件管理  -->
        <el-dialog
            title="文件管理"
            top="1vh"
            v-model="dialogVisible"
            :modal="false"
            width="80vw">
            <history-picture/>
            <template #footer>
                <span class="dialog-footer">
                    <el-button type="primary" @click="dialogVisible = false">确 定</el-button>
                </span>
            </template>
        </el-dialog>

        <!--  聊天室  -->
        <el-dialog
            title="聊天室"
            top="1vh"
            v-model="chatDialogVisible"
            @close="handleCloseChat"
            width="70vw">
            <chat ref="chat"/>
        </el-dialog>

        <!--  AI 助手悬浮窗  -->
        <ai-assistant ref="aiAssistant" external-trigger />
    </div>
</template>

<script>
import RightPanel from '@/components/RightPanel'
import HistoryPicture from '@/views/tool/file/index'
import {AppMain, Navbar, Settings, Sidebar, TagsView} from './components'
import ResizeMixin from './mixin/ResizeHandler'
import {mapState} from 'vuex'
import Chat from "@/components/Chat/index.vue"
import AiAssistant from "@/components/AiAssistant/index.vue"
import {getBookkeepingRoute} from '@/utils/bookkeepingRoute'

export default {
    name: 'Layout',
    components: {
        AppMain,
        Navbar,
        RightPanel,
        Settings,
        Sidebar,
        TagsView,
        HistoryPicture,
        Chat,
        AiAssistant
    },
    mixins: [ResizeMixin],
    data() {
        return {
            // 历史图片
            dialogVisible: false,
            // 聊天室标志位
            chatDialogVisible: false,
            // 按钮选项列表
            selectList: [
                {
                    name: '文件管理',
                    icon: '文',
                    active: true,
                    func: () => {
                        this.dialogVisible = true;
                    },
                },
                {
                    name: '聊天室',
                    icon: '聊',
                    active: true,
                    func: () => {
                        this.chatDialogVisible = true;
                        this.$nextTick(() => {
                            this.$refs.chat.initWebSocket();
                        })
                    },
                },
                {
                    name: '写日记',
                    icon: '日',
                    active: true,
                    func: () => {
                        this.$router.push('/mytool/diary?today=1');
                    },
                },
                {
                    name: '写笔记',
                    icon: '笔',
                    active: true,
                    func: () => {
                        this.$router.push('/note');
                    },
                },
                {
                    name: '记账',
                    icon: '账',
                    active: true,
                    func: () => {
                        const target = getBookkeepingRoute(this.$router, {remember: '1'});
                        if (target) {
                            this.$router.push(target);
                        } else {
                            this.$message.warning('未找到生活账本菜单，请联系管理员检查菜单权限');
                        }
                    },
                },
                {
                    name: 'AI',
                    icon: 'AI',
                    active: true,
                    func: () => {
                        this.$refs.aiAssistant.toggleOpen();
                    },
                }
            ]
        }
    },
    computed: {
        ...mapState({
            theme: state => state.settings.theme,
            sidebar: state => state.app.sidebar,
            device: state => state.app.device,
            showSettings: state => state.settings.showSettings,
            needTagsView: state => state.settings.tagsView,
            fixedHeader: state => state.settings.fixedHeader
        }),
        isWorkbenchRoute() {
            return this.$route.path === '/index'
        },
        classObj() {
            return {
                hideSidebar: !this.sidebar.opened,
                openSidebar: this.sidebar.opened,
                withoutAnimation: this.sidebar.withoutAnimation,
                mobile: this.device === 'mobile',
                'workbench-route': this.isWorkbenchRoute
            }
        },
        drawerOpen() {
            return this.device === 'mobile' && this.sidebar.opened
        }
    },
    watch: {
        drawerOpen(opened) {
            this.$nextTick(() => {
                if (opened) this.$refs.sidebarNavigation?.$el.focus()
                else if (this.device === 'mobile') this.$el.querySelector('#hamburger-container')?.focus()
            })
        }
    },
    mounted() {
        window.addEventListener('keydown', this.handleDrawerKeys)
    },
    beforeUnmount() {
        window.removeEventListener('keydown', this.handleDrawerKeys)
    },
    methods: {
        handleClickOutside() {
            this.$store.dispatch('app/closeSideBar', {withoutAnimation: false})
        },
        handleDrawerKeys(event) {
            if (!this.drawerOpen) return
            if (event.key === 'Escape') {
                event.preventDefault()
                this.handleClickOutside()
            } else if (event.key === 'Tab') {
                const navigation = this.$refs.sidebarNavigation.$el
                const stops = [...navigation.querySelectorAll('a[href], button, [tabindex="0"]')]
                    .filter(element => element.tabIndex >= 0 && element.getClientRects().length)
                const first = stops[0]
                const last = stops.at(-1)
                if (!first || (event.shiftKey && [first, navigation].includes(document.activeElement)) ||
                    (!event.shiftKey && document.activeElement === last)) {
                    event.preventDefault()
                    const target = (event.shiftKey ? last : first) || navigation
                    target.focus()
                }
            }
        },
        /**
         * 关闭聊天室
         */
        handleCloseChat() {
            this.$refs.chat.closeWebSocket();
        }
    }
}
</script>

<style lang="scss" scoped>
@import "@/assets/styles/mixin.scss";
@import "@/assets/styles/variables.scss";

.app-wrapper {
    @include clearfix;
    position: relative;
    height: 100%;
    width: 100%;

    &.mobile.openSidebar {
        position: fixed;
        top: 0;
    }
}

.drawer-bg {
    background: #000;
    opacity: 0.3;
    width: 100%;
    top: 0;
    height: 100%;
    position: absolute;
    z-index: 999;
}

.fixed-header {
    position: sticky;
    top: 0;
    z-index: 9;
}

.quick-action-dock {
    position: fixed;
    z-index: 4000;
    right: 20px;
    bottom: 20px;
    top: auto;
    display: flex;
    align-items: center;
    gap: 10px;

    &:hover,
    &:focus-within {
        .quick-action-menu {
            opacity: 1;
            pointer-events: auto;
            transform: translateX(0);
        }
    }

    .quick-action-trigger {
        width: 52px;
        min-height: 76px;
        padding: 8px 6px;
        border: 1px solid var(--pnkx-border);
        border-radius: 999px;
        background: var(--pnkx-surface);
        box-shadow: var(--pnkx-shadow-2);
        color: var(--pnkx-primary);
        cursor: pointer;
        display: flex;
        flex-direction: column;
        align-items: center;
        justify-content: center;
        gap: 6px;
        transition: border-color 0.16s ease, box-shadow 0.16s ease, transform 0.16s ease;

        &:hover,
        &:focus-visible {
            border-color: var(--pnkx-primary);
            box-shadow: var(--pnkx-shadow-3);
            transform: translateX(-2px);
            outline: 2px solid var(--pnkx-primary);
            outline-offset: 2px;
        }
    }

    .trigger-mark {
        width: 32px;
        height: 32px;
        border-radius: var(--pnkx-radius-md);
        background: var(--pnkx-primary);
        color: var(--pnkx-text-inverse);
        display: inline-flex;
        align-items: center;
        justify-content: center;
        font-size: 14px;
        font-weight: 760;
    }

    .trigger-text {
        writing-mode: vertical-rl;
        letter-spacing: 0;
        font-size: 12px;
        font-weight: 700;
        line-height: 1;
    }

    .quick-action-menu {
        position: absolute;
        right: 62px;
        bottom: 0;
        top: auto;
        width: 148px;
        padding: 8px;
        border: 1px solid var(--pnkx-border);
        border-radius: var(--pnkx-radius-lg);
        background: var(--pnkx-surface);
        box-shadow: var(--pnkx-shadow-3);
        opacity: 0;
        pointer-events: none;
        transform: translateX(8px);
        transition: opacity 0.16s ease, transform 0.16s ease;
    }

    .quick-action-item {
        width: 100%;
        height: 38px;
        padding: 0 10px;
        border: 0;
        border-radius: var(--pnkx-radius-md);
        background: transparent;
        color: var(--pnkx-text-secondary);
        cursor: pointer;
        display: flex;
        align-items: center;
        gap: 8px;
        font-size: 13px;
        font-weight: 600;
        text-align: left;
        transition: background-color 0.16s ease, color 0.16s ease;

        &:hover {
            background: var(--pnkx-surface-muted);
            color: var(--pnkx-primary);
        }
    }

    .quick-action-icon {
        width: 24px;
        height: 24px;
        border-radius: var(--pnkx-radius-sm);
        background: var(--pnkx-primary-soft);
        color: var(--pnkx-primary);
        display: inline-flex;
        align-items: center;
        justify-content: center;
        flex: 0 0 auto;
        font-size: 11px;
        font-weight: 760;
    }
}

.quick-action-dock--navbar {
    position: relative;
    right: auto;
    bottom: auto;
    top: auto;
    left: auto;
    margin-right: 10px;
    z-index: 4000;
    line-height: normal;

    &::after {
        content: '';
        position: absolute;
        left: 0;
        right: 0;
        top: 100%;
        height: 8px;
    }

    .quick-action-trigger {
        width: auto;
        min-height: 36px;
        height: 36px;
        padding: 4px 10px 4px 6px;
        flex-direction: row;
        border-radius: var(--pnkx-radius-md);
        background: var(--pnkx-surface-muted);
        border: 1px solid var(--pnkx-border);
        box-shadow: none;
        gap: 6px;

        &:hover,
        &:focus-visible {
            transform: none;
            border-color: var(--pnkx-primary);
            background: var(--pnkx-primary-soft);
            box-shadow: var(--pnkx-shadow-1);
            outline: 2px solid var(--pnkx-primary);
            outline-offset: 2px;
        }
    }

    .trigger-mark {
        width: 22px;
        height: 22px;
        border-radius: var(--pnkx-radius-sm);
        font-size: 12px;
    }

    .trigger-text {
        writing-mode: horizontal-tb;
        font-size: 12px;
        font-weight: 650;
    }

    .quick-action-menu {
        right: 0;
        left: auto;
        top: 100%;
        bottom: auto;
        margin-top: 6px;
        visibility: hidden;
        transform: translateY(-4px);
    }

    &:hover .quick-action-menu,
    &:focus-within .quick-action-menu {
        opacity: 1;
        visibility: visible;
        pointer-events: auto;
        transform: translateY(0);
    }
}

.mobile {
    .quick-action-dock:not(.quick-action-dock--navbar) {
        right: 14px;

        .quick-action-trigger {
            width: 48px;
            min-height: 76px;
        }

        .quick-action-menu {
            right: 56px;
            width: 136px;
        }
    }
}

.workbench-route .quick-action-dock {
    left: 110px;
    right: auto;
    top: 26px;
    bottom: auto;
    transform: translateY(-50%);
    .quick-action-trigger {
        width: auto;
        min-height: 36px;
        padding: 4px 8px;
        flex-direction: row;
        border-radius: 8px;
        box-shadow: none;
        &:focus-visible { outline: 2px solid var(--pnkx-primary); outline-offset: 2px; }
    }
    .trigger-mark { width: 22px; height: 22px; font-size: 12px; }
    .trigger-text { writing-mode: horizontal-tb; }
    .quick-action-menu {
        right: auto;
        left: 0;
        top: 100%;
        bottom: auto;
        visibility: hidden;
        transform: none;
    }
    &:hover .quick-action-menu, &:focus-within .quick-action-menu {
        visibility: visible;
        transform: none;
    }
}

.workbench-route.mobile .quick-action-dock:not(.quick-action-dock--navbar) {
    right: auto;
    .quick-action-trigger {
        width: auto;
        min-height: 36px;
        flex-direction: row;
    }
    .quick-action-menu {
        right: auto;
        left: 0;
    }
}

.workbench-route:not(.mobile) .quick-action-dock { left: 310px; }
.workbench-route.hideSidebar:not(.mobile) .quick-action-dock { left: 164px; }
</style>
