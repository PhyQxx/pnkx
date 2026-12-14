import request from '@/utils/request'

const prefix = '/reminder/web-push'
export const webPushConfig = () => request({ url: prefix + '/config', method: 'get' })
export const webPushStatus = endpoint => request({ url: prefix + '/status', method: 'post', data: { endpoint } })
export const webPushSubscribe = data => request({ url: prefix + '/subscribe', method: 'post', data })
export const webPushUnsubscribe = endpoint => request({ url: prefix + '/unsubscribe', method: 'post', data: { endpoint } })
export const webPushTest = endpoint => request({ url: prefix + '/test', method: 'post', data: { endpoint } })
