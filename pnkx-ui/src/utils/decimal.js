/**
 * 去掉小数末尾无意义的 0：'2.00' → '2'，'0.50' → '0.5'，'1.23' → '1.23'。
 * 库存、数量这类 DECIMAL(10,2) 字段从接口回来是字符串或数字，展示时统一用它。
 */
export function plainNumber(value) {
    if (value === null || value === undefined || value === '') return ''
    const text = String(value).trim()
    if (!/^-?\d+(\.\d+)?$/.test(text)) return text
    return String(Number(text))
}
