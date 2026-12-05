import request from '@/utils/request'

// 查询药品列表
export function listMedicine(query) {
    return request({
        url: '/admin/medicine/list',
        method: 'get',
        params: query
    })
}

// 药品详情
export function getMedicine(id) {
    return request({
        url: '/admin/medicine/' + id,
        method: 'get'
    })
}

// 新增药品
export function addMedicine(data) {
    return request({
        url: '/admin/medicine',
        method: 'post',
        data: data
    })
}

// 修改药品
export function updateMedicine(data) {
    return request({
        url: '/admin/medicine',
        method: 'put',
        data: data
    })
}

// 批量修改药品（数组元素只含 id 与有改动的字段）
export function batchUpdateMedicine(data) {
    return request({
        url: '/admin/medicine/batch',
        method: 'put',
        data: data
    })
}

// 删除药品
export function delMedicine(id) {
    return request({
        url: '/admin/medicine/' + id,
        method: 'delete'
    })
}

// 概览统计
export function medicineOverview() {
    return request({
        url: '/admin/medicine/overview',
        method: 'get'
    })
}

// 效期日历
export function expiryCalendar(month) {
    return request({
        url: '/admin/medicine/expiryCalendar',
        method: 'get',
        params: { month: month }
    })
}

// 条码查已有档案（防重复）
export function medicineByBarcode(barcode) {
    return request({
        url: '/admin/medicine/barcode/' + barcode,
        method: 'get'
    })
}

// 扫码条码查询（NMPA→在线API→空）
export function lookupBarcode(barcode) {
    return request({
        url: '/admin/medicine/lookup/' + barcode,
        method: 'get'
    })
}

// 归属成员下拉选项
export function listMembers() {
    return request({
        url: '/admin/medicine/members',
        method: 'get'
    })
}

// 库存流水列表
export function listMedicineFlow(query) {
    return request({
        url: '/admin/medicineFlow/list',
        method: 'get',
        params: query
    })
}

// 记一笔流水（adjust 类型 quantity 传目标库存）
export function addMedicineFlow(data) {
    return request({
        url: '/admin/medicineFlow',
        method: 'post',
        data: data
    })
}
