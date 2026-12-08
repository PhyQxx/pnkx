<template>
    <div
        class="calc"
        :class="{ 'calc--compact': compact, 'calc--disabled': disabled }"
        role="group"
        aria-label="金额数字键盘"
        :aria-disabled="disabled ? 'true' : undefined"
    >
        <div class="calc__grid">
            <button
                type="button"
                class="calc__key calc__key--num"
                :disabled="disabled"
                :tabindex="disabled ? -1 : 0"
                @click="clickKey('num', '7')"
            >7</button>
            <button
                type="button"
                class="calc__key calc__key--num"
                :disabled="disabled"
                :tabindex="disabled ? -1 : 0"
                @click="clickKey('num', '8')"
            >8</button>
            <button
                type="button"
                class="calc__key calc__key--num"
                :disabled="disabled"
                :tabindex="disabled ? -1 : 0"
                @click="clickKey('num', '9')"
            >9</button>
            <button
                type="button"
                class="calc__key calc__key--func"
                aria-label="减"
                :disabled="disabled"
                :tabindex="disabled ? -1 : 0"
                @click="clickKey('func', '-')"
            >−</button>

            <button
                type="button"
                class="calc__key calc__key--num"
                :disabled="disabled"
                :tabindex="disabled ? -1 : 0"
                @click="clickKey('num', '4')"
            >4</button>
            <button
                type="button"
                class="calc__key calc__key--num"
                :disabled="disabled"
                :tabindex="disabled ? -1 : 0"
                @click="clickKey('num', '5')"
            >5</button>
            <button
                type="button"
                class="calc__key calc__key--num"
                :disabled="disabled"
                :tabindex="disabled ? -1 : 0"
                @click="clickKey('num', '6')"
            >6</button>
            <button
                type="button"
                class="calc__key calc__key--func"
                aria-label="加"
                :disabled="disabled"
                :tabindex="disabled ? -1 : 0"
                @click="clickKey('func', '+')"
            >+</button>

            <button
                type="button"
                class="calc__key calc__key--num"
                :disabled="disabled"
                :tabindex="disabled ? -1 : 0"
                @click="clickKey('num', '1')"
            >1</button>
            <button
                type="button"
                class="calc__key calc__key--num"
                :disabled="disabled"
                :tabindex="disabled ? -1 : 0"
                @click="clickKey('num', '2')"
            >2</button>
            <button
                type="button"
                class="calc__key calc__key--num"
                :disabled="disabled"
                :tabindex="disabled ? -1 : 0"
                @click="clickKey('num', '3')"
            >3</button>
            <button
                type="button"
                class="calc__key calc__key--confirm"
                :class="{ 'is-disabled': disabled || submitDisabled || submitting }"
                :disabled="disabled || submitDisabled || submitting"
                :tabindex="disabled ? -1 : 0"
                :aria-busy="submitting ? 'true' : undefined"
                @click="clickKey('confirm')"
            >
                {{ submitting ? '保存中' : '确定' }}
            </button>

            <button
                type="button"
                class="calc__key calc__key--num"
                aria-label="小数点"
                :disabled="disabled"
                :tabindex="disabled ? -1 : 0"
                @click="clickKey('point', '.')"
            >.</button>
            <button
                type="button"
                class="calc__key calc__key--num"
                :disabled="disabled"
                :tabindex="disabled ? -1 : 0"
                @click="clickKey('num', '0')"
            >0</button>
            <button
                type="button"
                class="calc__key calc__key--clear"
                aria-label="退格删除"
                :disabled="disabled"
                :tabindex="disabled ? -1 : 0"
                @click="clickKey('clear')"
            >
                <svg class="calc__clear-svg" viewBox="0 0 24 24" aria-hidden="true">
                    <path
                        d="M9.5 5H20a1 1 0 0 1 1 1v12a1 1 0 0 1-1 1H9.5a1 1 0 0 1-.76-.35L3.2 12.65a1 1 0 0 1 0-1.3l5.54-6A1 1 0 0 1 9.5 5Z"
                        fill="none"
                        stroke="currentColor"
                        stroke-width="1.8"
                        stroke-linejoin="round"
                    />
                    <path
                        d="M12.5 9.5l5 5m0-5l-5 5"
                        fill="none"
                        stroke="currentColor"
                        stroke-width="1.8"
                        stroke-linecap="round"
                    />
                </svg>
            </button>
        </div>
    </div>
</template>

<script>
export default {
    name: 'BkCalculator',
    props: {
        // 暂停键盘（打开备注/AI 编辑层时设为 true，保持算式不丢失）
        disabled: { type: Boolean, default: false },
        // 提交按钮是否禁用（必需数据加载中或无权限时）
        submitDisabled: { type: Boolean, default: false },
        // 保存中锁定防连点
        submitting: { type: Boolean, default: false },
        // 紧凑视口档：键高由 48px 收紧至 44px
        compact: { type: Boolean, default: false }
    },
    emits: ['getInputValue', 'confirm'],
    data() {
        return {
            result: 0,
            inputValue: ''
        }
    },
    computed: {
        isFunction() {
            return this.inputValue.indexOf('-') !== -1 || this.inputValue.indexOf('+') !== -1
        },
        funcOperator() {
            if (this.inputValue.indexOf('-') !== -1) return '-'
            if (this.inputValue.indexOf('+') !== -1) return '+'
            return '+'
        }
    },
    watch: {
        inputValue(newValue) {
            this.$emit('getInputValue', newValue, this.result)
        }
    },
    methods: {
        clickKey(type, value) {
            if (this.disabled) return
            switch (type) {
                case 'num':
                    if (this.isFunction) {
                        this.inputValue += value
                        this.result = this.calcExpression()
                    } else {
                        this.inputValue += value
                        this.result = Number(this.inputValue)
                    }
                    break
                case 'func':
                    if (this.isFunction) {
                        this.inputValue = String(this.result) + value
                    } else {
                        this.result = Number(this.inputValue)
                        this.inputValue += value
                    }
                    break
                case 'point':
                    this.inputValue += value
                    break
                case 'clear':
                    this.inputValue = this.inputValue.slice(0, -1)
                    if (this.isFunction) {
                        this.result = this.calcExpression()
                    } else {
                        this.result = Number(this.inputValue)
                    }
                    break
                case 'confirm':
                    if (this.submitDisabled || this.submitting) return
                    this.$emit('confirm')
                    break
                default:
                    break
            }
        },
        // 按当前运算符计算已输入表达式（NaN/空段按 0 处理）
        calcExpression() {
            const op = this.funcOperator
            const parts = String(this.inputValue).split(op)
            const left = Number(parts[0])
            const right = Number(parts[1])
            if (op === '+') return left + right
            return left - right
        }
    }
}
</script>

<style lang="scss" scoped>
.calc {
    padding: 8px 0;

    &__grid {
        display: grid;
        grid-template-columns: repeat(4, minmax(0, 1fr));
        grid-auto-rows: 48px;
        gap: 4px;
    }

    &--compact {
        .calc__grid {
            grid-auto-rows: 44px;
        }
    }

    &--disabled {
        opacity: 0.52;
        pointer-events: none;
    }

    &__key {
        border: 1px solid var(--pnkx-border-soft);
        display: flex;
        align-items: center;
        justify-content: center;
        border-radius: 10px;
        font-weight: 700;
        font-size: 18px;
        min-height: 44px;
        background: transparent;
        padding: 0;
        cursor: pointer;
        user-select: none;
        transition: transform 80ms ease, background-color 0.15s ease, opacity 0.15s ease;

        &:focus-visible {
            outline: 2px solid var(--pnkx-primary);
            outline-offset: -2px;
        }

        &:active:not(:disabled) {
            transform: scale(0.95);
        }
    }

    &__key--num {
        background: var(--pnkx-surface-muted);
        color: var(--pnkx-text);

        &:active:not(:disabled) {
            background: var(--pnkx-primary-soft);
        }
    }

    &__key--func {
        background: var(--pnkx-primary-soft);
        border-color: transparent;
        color: var(--pnkx-primary);
        font-size: 20px;

        &:active:not(:disabled) {
            opacity: 0.78;
        }
    }

    &__key--clear {
        background: var(--pnkx-surface-muted);
        color: var(--pnkx-text);

        &:active:not(:disabled) {
            background: var(--pnkx-danger-soft);
            color: var(--pnkx-danger);
        }
    }

    &__key--confirm {
        grid-row: span 2;
        background: var(--pnkx-primary);
        border-color: var(--pnkx-primary);
        color: var(--pnkx-text-inverse);
        font-size: 16px;

        &:active:not(:disabled) {
            opacity: 0.85;
        }

        &.is-disabled,
        &:disabled {
            opacity: 0.48;
            cursor: not-allowed;
        }
    }

    &__clear-svg {
        width: 22px;
        height: 22px;
        display: block;
    }
}
</style>
