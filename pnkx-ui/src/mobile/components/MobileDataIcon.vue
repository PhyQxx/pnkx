<template>
    <span
        class="m-data-icon"
        :style="boxStyle"
        :data-icon-kind="active.kind"
        :data-icon-value="active.key || active.name || ''"
        :data-icon-fallback="active.isFallback ? 'true' : 'false'"
    >
        <img
            v-if="active.kind === 'asset' || active.kind === 'image'"
            class="m-data-icon__img"
            :src="active.src"
            :alt="alt"
            :aria-hidden="alt ? undefined : 'true'"
            @error="handleImageError"
        >
        <svg
            v-else-if="active.kind === 'sprite'"
            class="m-data-icon__svg"
            :aria-hidden="alt ? undefined : 'true'"
        >
            <use :href="active.symbolId" />
        </svg>
        <van-icon
            v-else
            class="m-data-icon__vant"
            :name="active.name"
            :size="sizeCss"
            :aria-hidden="alt ? undefined : 'true'"
        />
    </span>
</template>

<script>
import { resolveIconChain } from '@/mobile/utils/icon'

export default {
    name: 'MobileDataIcon',
    props: {
        // 数据库主图标字段值
        icon: { type: String, default: '' },
        // 可选二级回退候选（如二级分类继承一级 typeIcon、转账回退 c-zhuanzhang）
        fallbackIcon: { type: String, default: '' },
        // 最终兜底 Vant 图标名
        defaultVant: { type: String, default: 'bill-o' },
        // 固定图标尺寸（px）
        size: { type: [Number, String], default: 20 },
        // 装饰图默认 alt=""
        alt: { type: String, default: '' }
    },
    data() {
        return {
            attemptIndex: 0
        }
    },
    computed: {
        candidateSignature() {
            return `${this.icon || ''}\u0000${this.fallbackIcon || ''}\u0000${this.defaultVant || ''}`
        },
        candidates() {
            const list = []
            if (this.icon) list.push(this.icon)
            if (this.fallbackIcon) list.push(this.fallbackIcon)
            return resolveIconChain(list, this.defaultVant)
        },
        active() {
            const idx = Math.min(this.attemptIndex, this.candidates.length - 1)
            return this.candidates[idx] || { kind: 'vant', name: this.defaultVant || 'apps-o', key: this.defaultVant || 'apps-o', isFallback: true }
        },
        sizeCss() {
            return typeof this.size === 'number' ? `${this.size}px` : String(this.size)
        },
        boxStyle() {
            return {
                width: this.sizeCss,
                height: this.sizeCss,
                fontSize: this.sizeCss
            }
        }
    },
    watch: {
        // 更换数据库图标值时自动重置加载失败状态
        candidateSignature() {
            this.attemptIndex = 0
        }
    },
    methods: {
        handleImageError() {
            if (this.attemptIndex < this.candidates.length - 1) {
                this.attemptIndex += 1
            }
        }
    }
}
</script>

<style lang="scss" scoped>
.m-data-icon {
    display: inline-flex;
    align-items: center;
    justify-content: center;
    flex-shrink: 0;
    line-height: 1;
    vertical-align: middle;

    &__img {
        width: 100%;
        height: 100%;
        display: block;
        object-fit: contain;
    }

    &__svg {
        width: 100%;
        height: 100%;
        display: block;
        fill: currentColor;
        overflow: hidden;
    }

    &__vant {
        display: inline-flex;
        align-items: center;
        justify-content: center;
        color: inherit;
        line-height: 1;
    }
}

// 暗色模式下为打包的深色线条业务 SVG 提供柔和浅色描边光晕，保持原色同时保障清晰辨识；
// 外部数据库图片（data-icon-kind="image"）保持原色不施加滤镜。
:global([data-theme="dark"]) .m-data-icon[data-icon-kind="asset"] .m-data-icon__img {
    filter: drop-shadow(0 0 0.85px rgba(231, 237, 245, 0.95)) drop-shadow(0 0 1.8px rgba(231, 237, 245, 0.65));
}
</style>
