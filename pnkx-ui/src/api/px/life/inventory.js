import request from '@/utils/request'

// 查询库存项列表
export function listInventory(query) {
    return request({
        url: '/admin/inventory/list',
        method: 'get',
        params: query
    })
}

// 库存项详情
export function getInventory(id) {
    return request({
        url: '/admin/inventory/' + id,
        method: 'get'
    })
}

// 新增库存项（currentStock > 0 时自动补一条初始库存流水）
export function addInventory(data) {
    return request({
        url: '/admin/inventory',
        method: 'post',
        data: data
    })
}

// 修改库存项
export function updateInventory(data) {
    return request({
        url: '/admin/inventory',
        method: 'put',
        data: data
    })
}

// 删除库存项（逻辑删除，流水保留）
export function delInventory(id) {
    return request({
        url: '/admin/inventory/' + id,
        method: 'delete'
    })
}

// 概览统计
export function inventoryOverview(query) {
    return request({
        url: '/admin/inventory/overview',
        method: 'get',
        params: query
    })
}

// 保质期日历
export function inventoryExpiryCalendar(month) {
    return request({
        url: '/admin/inventory/expiryCalendar',
        method: 'get',
        params: { month: month }
    })
}

// 库存流水列表
export function listInventoryFlow(query) {
    return request({
        url: '/admin/inventoryFlow/list',
        method: 'get',
        params: query
    })
}

// 记一笔流水（adjust 类型 quantity 传目标库存）
export function addInventoryFlow(data) {
    return request({
        url: '/admin/inventoryFlow',
        method: 'post',
        data: data
    })
}
