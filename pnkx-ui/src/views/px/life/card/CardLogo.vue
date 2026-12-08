<!--
 * @File: CardLogo
 * @Author: PHY
 * @Description: 卡券图标：优先展示缩略图，缩略图加载失败时自动回退原图；原图也不可用时展示失效占位
-->
<template>
    <el-image
        v-if="currentSrc"
        :src="currentSrc"
        :preview-src-list="previewSrcList"
        fit="scale-down"
        :style="{ width: size + 'px', height: size + 'px' }"
        @error="handleError"
    >
        <template #error>
            <div class="card-logo-invalid">
                <svg-icon icon-class="已失效2"/>
            </div>
        </template>
    </el-image>
    <div v-else class="card-logo-invalid" :style="{ width: size + 'px', height: size + 'px' }">
        <svg-icon icon-class="已失效2"/>
    </div>
</template>

<script>
export default {
    name: "CardLogo",
    props: {
        // 原图地址
        logo: {
            type: String,
            default: ""
        },
        // 缩略图地址（可能为空或已失效）
        thumbnail: {
            type: String,
            default: ""
        },
        // 展示尺寸（正方形边长 px）
        size: {
            type: Number,
            default: 48
        },
        // 是否支持点击预览
        preview: {
            type: Boolean,
            default: true
        }
    },
    data() {
        return {
            // 缩略图是否已加载失败（失败后回退原图，避免重复请求）
            thumbFailed: false
        };
    },
    computed: {
        currentSrc() {
            if (!this.thumbnail || this.thumbFailed) {
                return this.logo;
            }
            return this.thumbnail;
        },
        previewSrcList() {
            return this.preview && this.logo ? [this.logo] : [];
        }
    },
    watch: {
        logo() {
            this.thumbFailed = false;
        },
        thumbnail() {
            this.thumbFailed = false;
        }
    },
    methods: {
        handleError() {
            // 缩略图加载失败且存在不同的原图时，切换到原图；
            // 若原图也失败，el-image 会保留 error 插槽的失效占位
            if (!this.thumbFailed && this.thumbnail && this.logo && this.thumbnail !== this.logo) {
                this.thumbFailed = true;
            }
        }
    }
};
</script>

<style lang="scss" scoped>
.card-logo-invalid {
    display: flex;
    align-items: center;
    justify-content: center;
    width: 100%;
    height: 100%;
    background: var(--bg-hover, #f5f7fa);
    border-radius: var(--radius-sm, 4px);

    svg {
        width: 72%;
        height: 72%;
    }
}
</style>
