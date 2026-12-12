<!--
 * @File: Video
 * @Author: 裴浩宇
 * @Date: 2023/4/19 18:49
 * @Description: 视频预览组件（TD-05：由 video.js 换为原生 <video>，仅服务 MP4 预览；
 *               移除 video.js 与 @videojs-player/vue 两个依赖。换源/直播场景如有需要再引入播放器库）
-->
<template>
    <div class="video">
        <video
            :style="`width: ${width}; height: ${height}; object-fit: contain`"
            class="video-player"
            :src="url"
            controls
            playsinline
            preload="auto"
            @play="$emit('play', $event)"
        />
    </div>
</template>

<script>
export default {
    name: "Video",
    props: {
        url: {
            type: String,
            default: ''
        },
        width: {
            type: String,
            default: '100%'
        },
        height: {
            type: String,
            default: '100%'
        }
    },
    emits: ['play']
}
</script>
