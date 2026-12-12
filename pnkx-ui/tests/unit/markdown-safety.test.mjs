import test from 'node:test'
import assert from 'node:assert/strict'
import { readdirSync, readFileSync } from 'node:fs'
import { fileURLToPath } from 'node:url'

/**
 * Markdown 渲染安全护栏（renderSafeMarkdown 依赖 DOMPurify，无法在 node 里直接执行，
 * 以源码级断言保证：marked 只在统一入口里被调用，且调用结果必经消毒）
 */

const UTIL = 'src/utils/markdown.js'
const projectRoot = fileURLToPath(new URL('../../', import.meta.url))
const srcRoot = `${projectRoot}src/`

function listSourceFiles(dir) {
    return readdirSync(dir, { withFileTypes: true }).flatMap(entry => {
        if (entry.name === 'node_modules') return []
        const path = `${dir}${entry.name}`
        if (entry.isDirectory()) return listSourceFiles(`${path}/`)
        return /\.(vue|js)$/.test(entry.name) ? [path] : []
    })
}

const sourceFiles = listSourceFiles(srcRoot)
const toRelative = path => path.slice(projectRoot.length)
const read = path => readFileSync(path, 'utf8')

test('源码文件已扫描到（防止目录结构变化导致空跑通过）', () => {
    assert.ok(sourceFiles.length > 100, `扫描到的源码文件过少: ${sourceFiles.length}`)
    assert.ok(sourceFiles.map(toRelative).includes(UTIL), '未找到 src/utils/markdown.js')
})

test('marked 只在统一入口 utils/markdown.js 中引入与调用', () => {
    const offenders = sourceFiles
        .filter(path => /from\s+['"]marked['"]|require\(['"]marked['"]\)|marked\.parse\s*\(/.test(read(path)))
        .map(toRelative)
        .filter(path => path !== UTIL)
    assert.deepEqual(offenders, [], `以下文件绕过 renderSafeMarkdown 直接使用 marked：${offenders.join('、')}`)
})

test('renderSafeMarkdown 的解析结果必经 sanitizeHtml 消毒', () => {
    const source = read(`${projectRoot}${UTIL}`)
    assert.ok(source.includes("import { sanitizeHtml } from './sanitizeHtml'"), '未引入 sanitizeHtml')
    assert.ok(
        /return sanitizeHtml\(\s*String\(\s*marked\.parse\(/.test(source),
        'marked.parse 的返回值必须包在 sanitizeHtml 内')
})

test('x-markdown-vue 已下线，不再被引入', () => {
    const offenders = sourceFiles.filter(path => read(path).includes('x-markdown-vue')).map(toRelative)
    assert.deepEqual(offenders, [], `仍在引用 x-markdown-vue：${offenders.join('、')}`)
    const pkg = JSON.parse(readFileSync(new URL('../../package.json', import.meta.url), 'utf8'))
    assert.equal((pkg.dependencies || {})['x-markdown-vue'], undefined, 'package.json 仍声明 x-markdown-vue')
})

test('Markdown 库不再新增第三套：渲染只用 marked，写作只用 cherry-markdown', () => {
    const allowed = new Set(['marked', 'cherry-markdown'])
    const pkg = JSON.parse(readFileSync(new URL('../../package.json', import.meta.url), 'utf8'))
    const markdownLibs = Object.keys({ ...pkg.dependencies, ...pkg.devDependencies })
        .filter(name => /markdown|marked/i.test(name))
    const outside = markdownLibs.filter(name => !allowed.has(name))
    assert.deepEqual(outside, [], '出现约定范围以外的 Markdown 库，请改用 renderSafeMarkdown / CherryMarkdownEditor')
    const missing = [...allowed].filter(name => !markdownLibs.includes(name))
    assert.deepEqual(missing, [], '约定的 Markdown 库清单与 package.json 不一致')
})
