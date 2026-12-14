import axios from 'axios'
import {ElNotification} from 'element-plus'
import {getToken, removeToken} from '@/utils/auth'
import errorCode from '@/utils/errorCode'
import router from '@/router'

// 创建axios实例
const service = axios.create({
    // axios中请求配置有baseURL选项，表示请求URL公共部分
    baseURL: import.meta.env.VUE_APP_BASE_API,
    // 超时
    timeout: 30000,
    headers: {
        'Content-Type': 'application/json;charset=utf-8'
    }
})
// request拦截器
service.interceptors.request.use(config => {
    // 是否需要设置 token
    const isToken = (config.headers || {}).isToken === false
    if (getToken() && !isToken) {
        config.headers['Authorization'] = 'Bearer ' + getToken() // 让每个请求携带自定义token 请根据实际情况自行修改
    }
    // get请求映射params参数
    if (config.method === 'get' && config.params) {
        let url = config.url + '?';
        for (const propName of Object.keys(config.params)) {
            const value = config.params[propName];
            var part = encodeURIComponent(propName) + "=";
            if (value !== null && typeof (value) !== "undefined") {
                if (typeof value === 'object') {
                    for (const key of Object.keys(value)) {
                        let params = propName + '[' + key + ']';
                        var subPart = encodeURIComponent(params) + "=";
                        url += subPart + encodeURIComponent(value[key]) + "&";
                    }
                } else {
                    url += part + encodeURIComponent(value) + "&";
                }
            }
        }
        url = url.slice(0, -1);
        config.params = {};
        config.url = url;
    }
    return config
}, error => {
    return Promise.reject(error)
})

// 响应拦截器
service.interceptors.response.use(res => {
        // 未设置状态码则默认成功状态
        const code = res.data.code || 200;
        const quiet = res.config.silentError === true
        // 获取错误信息
        const msg = errorCode[code] || res.data.msg || errorCode['default']
        if (code === 401) {
            if (quiet && !getToken()) return Promise.reject(new Error(msg))
            removeToken()
            router.push('/login')
            ElNotification({type: "error",
                title: '登录状态已过期，请重新登录',
                duration: 2000,
            });
            return Promise.reject(new Error(msg))
        } else if (code === 500) {
            if (quiet) return Promise.reject(new Error(res.data.msg || msg))
            ElNotification({type: "error", 
                title: msg,
                duration: 2000,
            });
            return Promise.reject(new Error(msg))
        } else if (code !== 200) {
            if (quiet) return Promise.reject(Object.assign(new Error(res.data.msg || msg), {code}))
            ElNotification({type: "error", 
                title: msg
            });
            return Promise.reject(String(code) === '403' ? Object.assign(new Error(msg), {code}) : 'error')
        } else {
            return res.data
        }
    },
    error => {
        let {message} = error;
        if (isForbidden(error)) {
            message = errorCode[403];
        } else if (message === "Network Error") {
            message = "后端接口连接异常";
        } else if (message.includes("timeout")) {
            message = "系统接口请求超时";
        } else if (message.includes("Request failed with status code")) {
            message = "系统接口" + message.substr(message.length - 3) + "异常";
        }
        if (error.config?.silentError) return Promise.reject(Object.assign(new Error(message), {
            code: isForbidden(error) ? 403 : error.code, cause: error
        }))
        ElNotification({type: "error", 
            title: message
        });
        return Promise.reject(error)
    }
)

export function isForbidden(error) {
    return String(error?.code) === '403' || error?.response?.status === 403
}

export default service
