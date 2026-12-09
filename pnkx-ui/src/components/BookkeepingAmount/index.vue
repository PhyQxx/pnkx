<template>
    <span class="bookkeeping-amount" :class="amount.tone">{{ amount.text }}</span>
</template>

<script>
import { getBookkeepingAmount } from '@/utils/bookkeepingAmount'

export default {
    name: 'BookkeepingAmount',
    props: {
        value: [Number, String],
        typeDifference: [String, Number]
    },
    computed: {
        amount() {
            return getBookkeepingAmount(this.value, this.typeDifference)
        }
    }
}
</script>

<style scoped>
.bookkeeping-amount {
    font-variant-numeric: tabular-nums;
    white-space: nowrap;
}
.income { color: var(--pnkx-amount-income); }
.expense { color: var(--pnkx-amount-expense); }
.neutral { color: var(--pnkx-amount-neutral); }
</style>
