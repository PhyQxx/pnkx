<template>
    <div class="m-page help-page">
        <div class="help-shell">
            <div v-for="(group, gIndex) in list" :key="gIndex">
                <div class="m-section-title">{{ group.title }}</div>
                <van-cell-group :border="false" class="m-cell-card">
                    <van-cell
                        v-for="(item, index) in group.childList"
                        :key="index"
                        :title="item.title"
                        is-link
                        class="help-cell"
                        @click="handleText(item)"
                    />
                </van-cell-group>
            </div>
        </div>
    </div>
</template>

<script>
export default {
    name: 'MMineHelp',
    data() {
        return {
            list: [
                {
                    title: '常见问题',
                    childList: [
                        {
                            title: '如何退出登录？',
                            content: '请点击「我的」-「应用设置」-「退出登录」即可安全退出当前账号。'
                        },
                        {
                            title: '如何修改用户头像？',
                            content: '请点击「我的」- 点击顶部头像 -「选择图片」并裁剪后点击「提交头像」即可更换。'
                        },
                        {
                            title: '如何修改登录密码？',
                            content: '请点击「我的」-「应用设置」-「修改密码」按提示输入旧密码与新密码即可完成修改。'
                        },
                        {
                            title: '如何切换明暗主题或电脑版/移动版？',
                            content: '请点击「我的」-「应用设置」，在「外观与显示」卡片中自由切换深色/亮色主题，以及「恢复自动」「强制移动版」「切换电脑版」三种端形态模式。'
                        }
                    ]
                }
            ]
        }
    },
    methods: {
        handleText(item) {
            this.$router.push({ path: '/m/textview', query: { title: item.title, content: item.content } })
        }
    }
}
</script>

<style lang="scss" scoped>
.help-shell {
    width: 100%;
    max-width: 680px;
    margin: 0 auto;
}

.help-cell {
    min-height: 48px;
    align-items: center;
}
</style>
