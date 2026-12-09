import { moneyFilter } from './filters.js'

const typeLabels = { '0': '收入', '1': '支出', '2': '转账', '3': '修改余额' }

export function getBookkeepingTypeDifference(record) {
    // 旧转账记录可能没有 typeObject。
    const type = record.typeObject?.typeDifference ?? record.typeDifference
        ?? (record.otherAccount || record.otherAccountObject ? '2' : '')
    return String(type)
}

export function getBookkeepingTypeLabel(record) {
    return typeLabels[getBookkeepingTypeDifference(record)] || ''
}

// 记账类型差值：0 收入、1 支出、2 转账、3 调整余额。
export function getBookkeepingAmount(value, typeDifference) {
    const amount = Number(value)
    if (value == null || String(value).trim() === '' || !Number.isFinite(amount)) {
        return { tone: 'neutral', text: '—' }
    }

    const magnitude = Math.abs(amount)
    if (magnitude.toFixed(2) === '0.00') {
        return { tone: 'neutral', text: '¥0.00' }
    }

    switch (String(typeDifference)) {
        case '0':
            return { tone: 'income', text: '＋¥' + moneyFilter(magnitude) }
        case '1':
            return { tone: 'expense', text: '−¥' + moneyFilter(magnitude) }
        case '2':
            return { tone: 'neutral', text: '¥' + moneyFilter(magnitude) }
        default:
            return { tone: 'neutral', text: (amount < 0 ? '−¥' : '¥') + moneyFilter(magnitude) }
    }
}
