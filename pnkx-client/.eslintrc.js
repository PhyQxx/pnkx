module.exports = {
  env: {
    browser: true,
    es2021: true
  },
  extends: ['@nuxtjs/eslint-config-typescript', 'plugin:vue/vue3-recommended', 'prettier'],
  parserOptions: {
    ecmaVersion: 13,
    sourceType: 'module'
  },
  plugins: ['prettier'],
  rules: {
    'prettier/prettier': 'off',
    'no-console': 'off',
    // 允许 `void promise()` 语句显式标记有意不等待的后台任务（如埋点批量发送）；
    // 作为表达式使用 void 仍然报错。
    'no-void': ['error', { allowAsStatement: true }],
    'vue/multi-word-component-names': 'off'
  },
  overrides: [
    {
      // vue-eslint-parser 的 AST 会让该核心规则在部分 SFC 上直接崩溃（eslint 8.34，emoji.vue 可复现），
      // 导致整个 lint 以退出码 2 中断；该规则对模板代码没有实际价值，仅在 .vue 上关闭。
      files: ['**/*.vue'],
      rules: {
        'no-unmodified-loop-condition': 'off'
      }
    }
  ]
}
