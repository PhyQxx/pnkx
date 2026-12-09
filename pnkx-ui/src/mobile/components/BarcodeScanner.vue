<template>
    <van-popup :show="show" position="bottom" round :style="{ height: '70%' }" :z-index="3000" @closed="handleClosed">
        <div class="scanner">
            <div class="scanner__header">
                <span>扫描药品条码</span>
                <van-icon name="cross" size="20" @click="handleClose"/>
            </div>
            <div class="scanner__viewport">
                <video ref="videoRef" v-show="useNative" class="scanner__video" playsinline muted></video>
                <div id="scanner-video-host" v-show="!useNative" class="scanner__host"></div>
                <div class="scanner__frame"></div>
                <div v-if="errorText" class="scanner__error">{{ errorText }}</div>
                <div v-else-if="!starting && !scanning" class="scanner__loading">正在启动相机…</div>
            </div>
            <div class="scanner__tip">对准药盒上的条形码，识别后自动带出药品信息</div>
            <div class="scanner__manual" @click="$emit('manual')">手动输入条码</div>
        </div>
    </van-popup>
</template>

<script>
/**
 * 条码扫描组件（移动端）
 * - BarcodeDetector API 优先（Android Chrome 等），不可用时动态加载 html5-qrcode 兜底（iOS Safari）
 * - 依赖 HTTPS 环境与相机权限
 */
export default {
    name: 'BarcodeScanner',
    props: {
        show: { type: Boolean, default: false }
    },
    emits: ['update:show', 'scan', 'manual'],
    data() {
        return {
            errorText: '',
            starting: false,
            scanning: false,
            useNative: 'BarcodeDetector' in window,
            detector: null,
            detectTimer: null,
            html5Qr: null,
            stream: null
        }
    },
    watch: {
        show(value) {
            if (value) {
                this.$nextTick(() => this.start())
            } else {
                this.stop()
            }
        }
    },
    beforeUnmount() {
        this.stop()
    },
    methods: {
        async start() {
            this.errorText = ''
            this.starting = true
            try {
                if (this.useNative) {
                    this.detector = new window.BarcodeDetector({ formats: ['ean_13', 'ean_8', 'code_128', 'upc_a', 'upc_e'] })
                    await this.startCamera()
                } else {
                    const { Html5Qrcode } = await import('html5-qrcode')
                    this.html5Qr = new Html5Qrcode('scanner-video-host')
                    // html5-qrcode 自管相机与解码循环
                    await this.html5Qr.start(
                        { facingMode: 'environment' },
                        { fps: 8, qrbox: { width: 260, height: 140 } },
                        text => this.onScan(text),
                        () => {
                        }
                    )
                    this.scanning = true
                }
            } catch (e) {
                this.errorText = '无法访问相机：请检查权限，或使用 HTTPS 访问'
            } finally {
                this.starting = false
            }
        },
        async startCamera() {
            this.stream = await navigator.mediaDevices.getUserMedia({
                video: { facingMode: 'environment' },
                audio: false
            })
            const video = this.$refs.videoRef
            video.srcObject = this.stream
            await video.play()
            this.scanning = true
            this.detectTimer = setInterval(async () => {
                if (!this.scanning || video.readyState < 2) return
                try {
                    const codes = await this.detector.detect(video)
                    if (codes && codes.length > 0) {
                        this.onScan(codes[0].rawValue)
                    }
                } catch (ignored) {
                    /* 忽略单帧条码解码失败 */
                }
            }, 350)
        },
        onScan(text) {
            if (!text) return
            this.scanning = false
            this.stop()
            this.$emit('scan', String(text).trim())
            this.$emit('update:show', false)
        },
        handleClose() {
            this.$emit('update:show', false)
        },
        handleClosed() {
            this.stop()
        },
        stop() {
            this.scanning = false
            if (this.detectTimer) {
                clearInterval(this.detectTimer)
                this.detectTimer = null
            }
            if (this.stream) {
                this.stream.getTracks().forEach(track => track.stop())
                this.stream = null
            }
            if (this.html5Qr) {
                this.html5Qr.stop().then(() => this.html5Qr.clear()).catch(() => {
                })
                this.html5Qr = null
            }
        }
    }
}
</script>

<style scoped lang="scss">
.scanner {
    display: flex;
    flex-direction: column;
    height: 100%;
    padding: 16px;

    &__header {
        display: flex;
        align-items: center;
        justify-content: space-between;
        font-size: 16px;
        font-weight: 600;
        color: var(--pnkx-text);
    }

    &__viewport {
        position: relative;
        flex: 1;
        margin-top: 12px;
        border-radius: 12px;
        overflow: hidden;
        background: #000;
        min-height: 220px;
    }

    &__video,
    &__host {
        width: 100%;
        height: 100%;
        object-fit: cover;
    }

    &__frame {
        position: absolute;
        left: 50%;
        top: 50%;
        transform: translate(-50%, -50%);
        width: 80%;
        height: 120px;
        border: 2px solid rgba(82, 196, 26, 0.9);
        border-radius: 8px;
        box-shadow: 0 0 0 2000px rgba(0, 0, 0, 0.35);
    }

    &__error,
    &__loading {
        position: absolute;
        left: 50%;
        top: 50%;
        transform: translate(-50%, -50%);
        color: #fff;
        font-size: 13px;
        text-align: center;
        padding: 0 24px;
    }

    &__tip {
        font-size: 12px;
        color: var(--pnkx-text-muted);
        text-align: center;
        margin-top: 12px;
    }

    &__manual {
        text-align: center;
        font-size: 14px;
        color: var(--pnkx-primary);
        padding: 12px 0 4px;
        cursor: pointer;
    }
}
</style>
