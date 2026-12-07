<template>
    <div class="login-workbench">
        <!-- 左侧品牌展示区 -->
        <div class="login-brand visual-card">
            <div class="brand-content">
                <img src="@/assets/logo/logo.png" class="brand-logo" alt="logo">
                <h1 class="brand-title">Pei你看雪</h1>
                <p class="brand-subtitle">博客后台管理系统</p>
                <p class="brand-description">记录生活，分享技术，沉淀思考</p>

            </div>
        </div>

        <!-- 右侧登录表单区 -->
        <div class="login-form-wrapper login-panel">
            <div class="login-card">
                <div class="form-header">
                    <h2 class="form-title">欢迎回来</h2>
                    <p class="form-subtitle">请登录您的账户</p>
                </div>

                <el-alert
                    v-if="loginError"
                    :title="loginError"
                    type="error"
                    :closable="false"
                    show-icon
                    class="login-error-alert"
                />

                <el-form ref="loginForm" :model="loginForm" :rules="loginRules" class="login-form">
                    <el-form-item prop="userName">
                        <el-input
                            v-model="loginForm.userName"
                            type="text"
                            auto-complete="off"
                            placeholder="请输入用户名"
                            size="large"
                        >
                            <template #prefix>
                                <el-icon><User /></el-icon>
                            </template>
                        </el-input>
                    </el-form-item>

                    <el-form-item prop="password">
                        <el-input
                            v-model="loginForm.password"
                            :type="passwordVisible ? 'text' : 'password'"
                            auto-complete="off"
                            placeholder="请输入密码"
                            size="large"
                            @keyup.enter="handleLogin"
                        >
                            <template #prefix>
                                <el-icon><Lock /></el-icon>
                            </template>
                            <template #suffix>
                                <el-icon class="password-toggle" @click="passwordVisible = !passwordVisible">
                                    <View v-if="passwordVisible" />
                                    <Hide v-else />
                                </el-icon>
                            </template>
                        </el-input>
                    </el-form-item>

                    <div class="form-options">
                        <el-checkbox v-model="loginForm.rememberMe">记住我</el-checkbox>
                    </div>

                    <el-form-item>
                        <el-button
                            :loading="loading"
                            size="large"
                            type="primary"
                            class="login-btn"
                            @click.prevent="handleLogin"
                        >
                            <span v-if="!loading">登 录</span>
                            <span v-else>登录中...</span>
                        </el-button>
                    </el-form-item>
                </el-form>

                <div class="form-footer">
                    <p>Copyright © 2018-2024 Pei你看雪 All Rights Reserved.</p>
                </div>
            </div>
        </div>
    </div>
</template>

<script>
import {getCodeImg} from "@/api/login";
import Cookies from "js-cookie";

export default {
    name: "Login",
    data() {
        return {
            codeUrl: "",
            cookiePassword: "",
            passwordVisible: false,
            loginForm: {
                userName: "",
                password: "",
                rememberMe: false,
                code: "",
                uuid: ""
            },
            loginRules: {
                userName: [
                    {required: true, trigger: "blur", message: "用户名不能为空"}
                ],
                password: [
                    {required: true, trigger: "blur", message: "密码不能为空"}
                ],
                code: [{required: true, trigger: "change", message: "验证码不能为空"}]
            },
            loading: false,
            loginError: "",
            redirect: undefined
        };
    },
    watch: {
        $route: {
            handler: function (route) {
                this.redirect = route.query && route.query.redirect;
            },
            immediate: true
        }
    },
    created() {
        this.getCookie();
    },
    methods: {
        getCode() {
            getCodeImg().then(res => {
                this.codeUrl = "data:image/gif;base64," + res.img;
                this.loginForm.uuid = res.uuid;
            });
        },
        getCookie() {
            const userName = Cookies.get("userName");
            const rememberMe = Cookies.get('rememberMe')
            this.loginForm = {
                userName: userName === undefined ? this.loginForm.userName : userName,
                password: this.loginForm.password,
                rememberMe: rememberMe === undefined ? false : Boolean(rememberMe)
            };
        },
        handleLogin() {
            this.$refs.loginForm.validate(valid => {
                if (valid) {
                    this.loading = true;
                    this.loginError = "";
                    if (this.loginForm.rememberMe) {
                        Cookies.set("userName", this.loginForm.userName, {expires: 30});
                        Cookies.set('rememberMe', this.loginForm.rememberMe, {expires: 30});
                    } else {
                        Cookies.remove("userName");
                        Cookies.remove('rememberMe');
                    }
                    this.$store.dispatch("Login", this.loginForm).then(() => {
                        this.$router.push({path: '/index'}).catch(() => {
                        });
                    }).catch((err) => {
                        this.loading = false;
                        this.loginError = (err && (err.msg || err.message)) || "登录失败，请检查账号密码后重试";
                    });
                }
            });
        }
    }
};
</script>

<style rel="stylesheet/scss" lang="scss">
.login-workbench {
    display: flex;
    min-height: 100vh;
    background: var(--pnkx-bg);
    color: var(--pnkx-text);
    overflow-x: clip;

    // 左侧品牌展示区
    .login-brand {
        flex: 0 0 56%;
        display: flex;
        align-items: center;
        justify-content: center;
        background: var(--pnkx-bg-soft);
        border-right: 1px solid var(--pnkx-border);
        position: relative;
        overflow: hidden;

        .brand-content {
            text-align: center;
            color: var(--pnkx-text);
            z-index: 1;
            padding: 32px;
            max-width: 460px;

            .brand-logo {
                width: 88px;
                height: 88px;
                border-radius: var(--pnkx-radius-lg);
                margin-bottom: 20px;
                border: 1px solid var(--pnkx-border);
                background: var(--pnkx-surface);
                padding: 8px;
            }

            .brand-title {
                font-size: 36px;
                font-weight: 700;
                margin: 0 0 8px;
                letter-spacing: 0;
                color: var(--pnkx-text);
            }

            .brand-subtitle {
                font-size: 16px;
                font-weight: 600;
                margin: 0 0 12px;
                color: var(--pnkx-primary);
            }

            .brand-description {
                font-size: 14px;
                color: var(--pnkx-text-secondary);
                margin: 0 auto;
                max-width: 360px;
                line-height: 1.6;
            }
        }
    }

    // 右侧登录表单区
    .login-form-wrapper {
        flex: 1 1 44%;
        display: flex;
        align-items: center;
        justify-content: center;
        padding: 32px;
        background: var(--pnkx-bg);

        .login-card {
            width: 100%;
            max-width: 420px;
            background: var(--pnkx-surface);
            border-radius: var(--pnkx-radius-lg);
            padding: 32px;
            box-shadow: none;
            border: 1px solid var(--pnkx-border);

            .form-header {
                text-align: left;
                margin-bottom: 24px;

                .form-title {
                    font-size: 22px;
                    font-weight: 650;
                    color: var(--pnkx-text);
                    margin: 0 0 6px;
                    line-height: 1.3;
                }

                .form-subtitle {
                    font-size: 14px;
                    color: var(--pnkx-text-secondary);
                    margin: 0;
                }
            }

            .login-error-alert {
                margin-bottom: 16px;
            }

            .login-form {
                .el-form-item {
                    margin-bottom: 18px;

                    .el-input {
                        &__wrapper {
                            min-height: 46px;
                            padding: 0 14px;
                        }

                        &__inner {
                            height: 44px;
                            line-height: 44px;
                            font-size: 14px;
                        }

                        &__prefix {
                            font-size: 16px;
                            color: var(--pnkx-text-secondary);
                        }

                        &__suffix {
                            .password-toggle {
                                cursor: pointer;
                                color: var(--pnkx-text-secondary);
                                font-size: 16px;

                                &:hover {
                                    color: var(--pnkx-primary);
                                }
                            }
                        }
                    }
                }

                .form-options {
                    display: flex;
                    justify-content: space-between;
                    align-items: center;
                    min-height: 44px;
                    margin-bottom: 16px;

                    .el-checkbox {
                        min-height: 44px;
                        display: inline-flex;
                        align-items: center;

                        &__label {
                            font-size: 13px;
                            color: var(--pnkx-text-secondary);
                        }
                    }
                }

                .login-btn {
                    width: 100%;
                    min-height: 46px;
                    height: 46px;
                    font-size: 15px;
                    font-weight: 600;
                    border-radius: var(--pnkx-radius-md);
                }
            }

            .form-footer {
                margin-top: 24px;
                text-align: center;

                p {
                    font-size: 12px;
                    color: var(--pnkx-text-secondary);
                    margin: 0;
                }
            }
        }
    }

    // 768 窄屏 & 390 手机端双端中性页适配（不自动分流）
    @media screen and (max-width: 992px) {
        flex-direction: column;
        justify-content: center;
        padding: 24px 16px;

        .login-brand {
            flex: 0 0 auto;
            background: transparent;
            border-right: none;
            padding: 12px 0 20px;

            .brand-content {
                padding: 0;

                .brand-logo {
                    width: 60px;
                    height: 60px;
                    margin-bottom: 12px;
                }

                .brand-title {
                    font-size: 26px;
                }

                .brand-subtitle {
                    font-size: 14px;
                    margin-bottom: 0;
                }

                .brand-description {
                    display: none;
                }
            }
        }

        .login-form-wrapper {
            flex: 0 0 auto;
            padding: 0;
            width: 100%;

            .login-card {
                padding: 24px 20px;
                max-width: 440px;
                background: var(--pnkx-surface);
                border: 1px solid var(--pnkx-border);
                border-radius: var(--pnkx-radius-lg);
            }
        }
    }
}
</style>
