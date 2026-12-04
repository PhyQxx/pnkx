import request from '@/utils/request'

// 查询礼物想法列表（status / from / to / keyword / commemorationId）
export function listGiftIdeas(query) {
    return request({
        url: '/giftIdea/list',
        method: 'get',
        params: query
    })
}

// 礼物想法详情
export function getGiftIdea(id) {
    return request({
        url: '/giftIdea/' + id,
        method: 'get'
    })
}

// 新增礼物想法
export function addGiftIdea(data) {
    return request({
        url: '/giftIdea',
        method: 'post',
        data: data
    })
}

// 修改礼物想法（整体覆盖可编辑列，不含状态）
export function updateGiftIdea(data) {
    return request({
        url: '/giftIdea',
        method: 'put',
        data: data
    })
}

// 删除礼物想法（逻辑删除）
export function delGiftIdeas(ids) {
    return request({
        url: '/giftIdea/' + ids,
        method: 'delete'
    })
}

// 推进状态：data = { status: decided|purchased|given, bookkeepingRecordId? }，只能向后推进
export function updateGiftIdeaStatus(id, data) {
    return request({
        url: '/giftIdea/' + id + '/status',
        method: 'put',
        data: data
    })
}
