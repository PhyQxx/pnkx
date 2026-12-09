<template>
    <div class="avatar-page">
        <div class="avatar-shell">
            <div class="avatar-cropper">
                <VueCropper
                    ref="cropper"
                    :img="options.img"
                    :output-size="options.outputSize"
                    :output-type="options.outputType"
                    :info="options.info"
                    :full="options.full"
                    :can-move="options.canMove"
                    :can-move-box="options.canMoveBox"
                    :fixed-box="options.fixedBox"
                    :original="options.original"
                    :auto-crop="options.autoCrop"
                    :auto-crop-width="options.autoCropWidth"
                    :auto-crop-height="options.autoCropHeight"
                    :center-box="options.centerBox"
                    :high="options.high"
                    mode="cover"
                    :fixed="true"
                    :fixed-number="[1, 1]"
                    :max-img-size="options.maxImgSize"
                />
            </div>

            <div v-if="uploadError" class="avatar-error" role="alert">
                <span>{{ uploadError }}</span>
            </div>

            <div class="avatar-toolbar">
                <van-button size="small" plain round class="avatar-tool-btn" @click="rotateLeft">左旋转</van-button>
                <van-button size="small" plain round class="avatar-tool-btn" @click="rotateRight">右旋转</van-button>
                <van-button size="small" plain round class="avatar-tool-btn" @click="changeScale(1)">放大</van-button>
                <van-button size="small" plain round class="avatar-tool-btn" @click="changeScale(-1)">缩小</van-button>
            </div>

            <div class="avatar-actions">
                <van-button block plain round class="avatar-action-btn" @click="chooseImage">选择图片</van-button>
                <van-button block type="primary" round class="avatar-action-btn" :loading="uploading" @click="uploadAvatar">
                    {{ uploadError ? '重试提交' : '提交头像' }}
                </van-button>
            </div>
        </div>

        <input
            ref="fileInput"
            type="file"
            accept="image/*"
            style="display: none"
            @change="onFileChange"
        >
    </div>
</template>

<script>
import { VueCropper } from 'vue-cropper'
import 'vue-cropper/dist/index.css'
import { uploadAvatar } from '@/api/system/user'
import { mError, mSuccess } from '@/mobile/utils/ui'

export default {
    name: 'MMineAvatar',
    components: { VueCropper },
    data() {
        return {
            uploading: false,
            uploadError: '',
            options: {
                img: '',
                outputSize: 1,
                outputType: 'png',
                info: false,
                full: false,
                canMove: true,
                canMoveBox: true,
                fixedBox: false,
                original: false,
                autoCrop: true,
                autoCropWidth: 260,
                autoCropHeight: 260,
                centerBox: true,
                high: true,
                maxImgSize: 3000
            }
        }
    },
    mounted() {
        const avatar = this.$store.state.user.avatar
        if (avatar) this.options.img = avatar
    },
    methods: {
        chooseImage() {
            this.$refs.fileInput.click()
        },
        onFileChange(e) {
            const file = e.target.files[0]
            if (!file) return
            if (file.type.indexOf('image/') === -1) {
                mError('文件格式错误，请上传图片类型')
                return
            }
            this.uploadError = ''
            const reader = new FileReader()
            reader.readAsDataURL(file)
            reader.onload = () => {
                this.options.img = reader.result
            }
            e.target.value = ''
        },
        rotateLeft() {
            this.$refs.cropper?.rotateLeft?.()
        },
        rotateRight() {
            this.$refs.cropper?.rotateRight?.()
        },
        changeScale(num) {
            this.$refs.cropper?.changeScale?.(num || 1)
        },
        uploadAvatar() {
            if (!this.options.img) {
                mError('请先选择图片')
                return
            }
            this.uploadError = ''
            this.$refs.cropper.getCropBlob(data => {
                const formData = new FormData()
                formData.append('avatarfile', data, `用户-${this.$store.state.user.name}-头像.png`)
                this.uploading = true
                uploadAvatar(formData).then(response => {
                    const url = (import.meta.env.VUE_APP_BASE_API || '') + response.imgUrl
                    this.$store.commit('SET_AVATAR', url)
                    mSuccess('修改成功')
                    this.$router.back()
                }).catch(() => {
                    this.uploadError = '头像上传失败，保留当前裁剪区域，可点击重试提交'
                }).finally(() => {
                    this.uploading = false
                })
            })
        }
    }
}
</script>

<style lang="scss" scoped>
.avatar-page {
    height: calc(100vh - 46px);
    background: var(--pnkx-bg);
}

.avatar-shell {
    height: 100%;
    max-width: 680px;
    margin: 0 auto;
    display: flex;
    flex-direction: column;
}

.avatar-cropper {
    flex: 1;
    min-height: 0;
    background: var(--pnkx-surface);
    border-bottom: 1px solid var(--pnkx-border);
}

.avatar-error {
    margin: 10px 12px 0;
    padding: 8px 12px;
    border-radius: 8px;
    font-size: 12px;
    background: var(--pnkx-danger-soft);
    color: var(--pnkx-danger);
    border: 1px solid var(--pnkx-danger);
}

.avatar-toolbar {
    display: flex;
    flex-wrap: wrap;
    gap: 8px;
    justify-content: center;
    padding: 12px;
}

.avatar-tool-btn {
    min-height: 44px;
    min-width: 68px;
}

.avatar-actions {
    display: flex;
    gap: 10px;
    padding: 0 12px calc(12px + env(safe-area-inset-bottom));
}

.avatar-action-btn {
    min-height: 44px;
}
</style>
