import assert from 'node:assert/strict'
import {after, before, test} from 'node:test'
import {fileURLToPath} from 'node:url'
import {mkdtemp, rm} from 'node:fs/promises'
import {tmpdir} from 'node:os'
import {join} from 'node:path'
import {build, preview} from 'vite'
import vue from '@vitejs/plugin-vue'
import {chromium} from 'playwright-core'
import {chatReceipt, timerReceipt} from '../src/shared/api/operation-receipts.ts'

let server, browser, url, outDir
before(async () => {
  const root = fileURLToPath(new URL('../', import.meta.url))
  outDir = await mkdtemp(join(tmpdir(), 'teaneko-console-test-'))
  const config = {configFile: false, root, base: '/console/', logLevel: 'error', build: {outDir}}
  await build({...config, plugins: [vue()]})
  server = await preview({...config, preview: {host: '127.0.0.1', port: 0}})
  url = `http://127.0.0.1:${server.httpServer.address().port}/console/`
  browser = await chromium.launch(process.env.CHROME_PATH
    ? {executablePath: process.env.CHROME_PATH} : {channel: 'chrome'})
})
after(async () => {
  try { await browser?.close() } finally {
    await server?.close()
    if (outDir) await rm(outDir, {recursive: true, force: true})
  }
})

const now = '2026-11-21T00:00:00Z'
const rooms = ['甲', '乙'].map((name, i) => ({id: 'room-' + i, name, kind: 'PRIVATE', revision: 1,
  members: [{profile: 'member', card: '小茶', role: 'MEMBER'}]}))
async function openConsole(t, handle) {
  const page = await browser.newPage()
  t.after(() => page.close())
  page.setDefaultTimeout(15000)
  const errors = []
  page.on('pageerror', error => errors.push(error.message))
  t.after(() => assert.deepEqual(errors, []))
  await page.route('**/api/v1/**', async route => {
    const request = route.request()
    const path = new URL(request.url()).pathname.slice('/api/v1/'.length)
    const common = {'auth/session': {name: 'admin'}, 'auth/csrf': {headerName: 'X-CSRF-TOKEN', token: 'fixture'},
      'console/overview': {available: [], version: 'fixture', observedAt: now}, 'clients': [],
      'plugins': {items: [], revision: '1'}, 'plugins/pages': [],
      'console/machine': {observedAt: now, uptimeMillis: 60000, systemCpuPercent: null, processCpuPercent: null}}
    const data = await handle(path, request) ?? common[path]
    if (data === undefined) return route.fulfill({status: 404, json: {message: '未登记的夹具资源'}})
    await route.fulfill({json: data})
  })
  await page.goto(url)
  return page
}

test('聊天与定时器只接受端点约定的状态、标识及版本', () => {
  const chat = {operationId: 'op', messageId: 'message', status: 'PERSISTED', note: ''}
  assert.throws(() => chatReceipt({...chat, status: 'APPLIED'}, 'op'))
  assert.throws(() => chatReceipt({...chat, messageId: ''}, 'op'))
  const timer = {operationId: 'op', timer: 'timer', paused: true, revision: 8, at: now, note: ''}
  const pending = {id: 'timer', change: {operationId: 'op', paused: true, revision: 7}}
  for (const invalid of [{operationId: 'old'}, {revision: 9}, {paused: false}, {at: ''}]) {
    assert.throws(() => timerReceipt({...timer, ...invalid}, 'op', 'timer', pending))
  }
})

test('机器令牌在页面离开后才返回，再进入时仍须明确查看', async t => {
  const answer = Promise.withResolvers()
  let reveals = 0
  const page = await openConsole(t, async path => {
    if (path === 'client-tokens') return {revision: 'r1', runtime: {current: true, revision: 'r1'},
      clients: [{client: 'one', name: '示例', disk: 'PROTECTED', active: 'PROTECTED', address: '', port: 1, backendPort: 2}]}
    if (path === 'client-tokens/one/reveal') {
      reveals++
      if (reveals === 1) await answer.promise
      return {revision: 'r1', value: 'fixture-visible'}
    }
    if (path === 'chat/rooms') return {rooms: [], profiles: [], observedAt: now}
  })
  const button = name => page.getByRole('button', {name, exact: true})
  await button('客户端').click()
  const requested = page.waitForRequest('**/client-tokens/one/reveal')
  await button('查看示例令牌').click()
  await requested
  await button('网页聊天').click()
  await page.waitForURL('**/?view=chat')
  await page.goBack()
  await page.waitForURL('**/?view=platforms')
  await page.getByRole('heading', {name: '客户端', exact: true}).waitFor()
  answer.resolve()
  const reveal = button('查看示例令牌')
  await page.waitForFunction(() => document.querySelector('[aria-label="查看示例令牌"]')?.disabled === false)
  const field = page.locator('input[aria-label="示例当前令牌"]')
  assert.equal(await field.inputValue(), '••••••••')
  await reveal.click()
  await button('隐藏示例令牌').waitFor()
  assert.equal(await field.inputValue(), 'fixture-visible')
  await page.goForward()
  await page.getByRole('heading', {name: '网页聊天', exact: true}).waitFor()
})

test('机器人账号切换后读取失败，原账号目标立即失效', async t => {
  const page = await openConsole(t, path => {
    if (path === 'clients') return [{clientId: 'web', name: '网页', settingsAvailable: true}]
    if (path === 'clients/web/accounts') return [{ref: 'a', name: '账号甲'}, {ref: 'b', name: '账号乙'}]
    if (path === 'clients/web/accounts/a/targets') return {items: [{ref: 'a-private', kind: 'PRIVATE', name: '甲的私聊', platformId: 'A'}], next: ''}
  })
  await page.getByRole('button', {name: 'Agent 工作区', exact: true}).click()
  const old = page.getByRole('button', {name: /甲的私聊/})
  await old.waitFor()
  await page.getByRole('combobox', {name: 'Agent 工作区机器人账号'}).press('Enter')
  await page.getByRole('option', {name: '账号乙'}).click()
  await page.getByRole('button', {name: '重新读取目录'}).waitFor()
  assert.equal(await old.count(), 0)
})

test('从模型甲切到乙，弹窗操作保留两条草稿，只有整文件确认才写入', async t => {
  const writes = [], applies = []
  let revision = 'r1'
  const fields = ['route-a', 'route-b'].flatMap((id, i) =>
    Object.entries({id, model: id + '-old'}).map(([key, value]) => ({path: '/models/' + i + '/' + key,
      label: key === 'model' ? '型号' : '路由', kind: 'TEXT', description: '', value, configured: true, secret: false})))
  const page = await openConsole(t, (path, request) => {
    if (path === 'file-configs') return [{id: 'agent.models', name: '模型', application: 'APPLY'}]
    if (path === 'file-configs/agent.models') return {id: 'agent.models', name: '模型', revision, exists: true,
      application: 'APPLY', runtime: {current: true, revision}, fields, collections: [], collectionSizes: {'/models': 2}}
    if (path === 'model-configurations') return {routes: [], inputs: []}
    if (path === 'file-configs/agent.models/actions/save') {
      writes.push(request.postDataJSON())
      revision = 'r2'
      return {operationId: writes[0].operationId, status: 'SAVED', diskRevision: revision, note: '', fields: [], at: now}
    }
    if (path === 'file-configs/agent.models/actions/apply') {
      applies.push(request.postDataJSON())
      return {operationId: applies[0].operationId, status: 'APPLIED', diskRevision: revision, note: '测试事务已应用', fields: [], at: now}
    }
  })
  const button = name => page.getByRole('button', {name, exact: true})
  await button('模型配置').click()
  await page.getByRole('button', {name: /route-a.*route-a-old/}).click()
  const editor = page.getByRole('dialog', {name: '编辑模型'})
  await editor.getByRole('textbox', {name: '型号', exact: true}).fill('model-a')
  await editor.press('Escape')
  await page.getByRole('button', {name: /route-b.*route-b-old/}).click()
  await editor.getByRole('textbox', {name: '型号', exact: true}).fill('model-b')
  await button('保留草稿并返回').click()
  await editor.waitFor({state: 'hidden'})
  assert.equal(writes.length, 0)
  await button('保存并应用全部修改').click()
  const applied = page.waitForResponse('**/file-configs/agent.models/actions/apply')
  await button('确认').click()
  await applied
  assert.deepEqual(applies.map(item => item.expectedRevision), ['r2'])
  assert.deepEqual(writes[0].edits, [
    {path: '/models/0/model', action: 'SET', value: 'model-a'},
    {path: '/models/1/model', action: 'SET', value: 'model-b'},
  ])
})

test('认知插件停用后，自动化计划仍可用原编号核对取消结果', async t => {
  let cognition = true
  const writes = [], queries = []
  const page = await openConsole(t, (path, request) => {
    if (path === 'plugins') return {revision: String(cognition), items: ['agent.cognition', 'agent.automation'].map(id => ({
      id, name: id, category: 'Agent', version: '1', description: '', mandatory: false,
      desiredEnabled: id.endsWith('automation') || cognition, enabled: id.endsWith('automation') || cognition,
      state: id.endsWith('automation') || cognition ? 'ENABLED' : 'DISABLED', contributions: [], requiredClients: [], dependencies: [], reason: '',
    }))}
    if (path === 'clients') return [{clientId: 'web', name: '网页', settingsAvailable: true}]
    if (path === 'clients/web/accounts') return [{ref: 'a', name: '账号'}]
    if (path.endsWith('/targets')) return {items: [{ref: 'chat', kind: 'PRIVATE', name: '工作聊天', platformId: 'A'}], next: ''}
    if (path.endsWith('/targets/chat')) return {name: '工作聊天'}
    if (path.endsWith('teaneko.agent:activity')) return {events: [], next: 0, instance: 'i'}
    if (!path.endsWith('agent.automation:schedules')) return
    const body = request.postDataJSON()
    if (body.action === 'READ') return {items: [{id: 'scheduled', title: '单次计划', state: 'ACTIVE', revision: 1,
      cancellable: true, nextFire: now, zoneId: 'UTC', action: 'send'}], next: ''}
    if (body.action === 'CANCEL') { writes.push(body.operationId); return {} }
    if (body.action === 'OPERATION') {
      queries.push(body.operationId)
      return {operationId: body.operationId, target: 'scheduled', revision: 2, generation: 0, status: 'APPLIED', note: '已处理原计划'}
    }
  })
  const button = name => page.getByRole('button', {name, exact: true})
  await button('Agent 工作区').click()
  await page.getByRole('button', {name: /工作聊天/}).click()
  await page.getByRole('tab', {name: '持久计划'}).click()
  await button('取消未来计划').click()
  await button('确认提交').click()
  await button('查询原回执').waitFor()
  cognition = false
  await button('插件管理').click()
  await page.getByRole('heading', {name: '插件管理', exact: true}).waitFor()
  const updated = page.waitForResponse('**/api/v1/plugins')
  await button('刷新').click()
  await updated
  await button('Agent 工作区').click()
  await button('查询原回执').click()
  await page.getByText('已处理原计划').waitFor()
  assert.equal(writes.length, 1)
  assert.deepEqual(queries, writes)
})

test('消息回执不匹配时跨房间保留原文，查询原编号后才清除', async t => {
  const writes = [], queries = []
  const page = await openConsole(t, (path, request) => {
    if (path === 'chat/rooms') return {rooms, profiles: [{id: 'member', uuid: 'member', name: '小茶'}], observedAt: now}
    if (path.endsWith('/messages') && request.method() === 'POST') {
      writes.push(request.postDataJSON())
      return {operationId: '其他编号', status: 'DISPATCHED', messageId: 'message', note: ''}
    }
    if (path.includes('/operations/')) {
      queries.push(path)
      return {operationId: writes[0].operationId, status: 'DISPATCHED', messageId: 'message', note: '已确认'}
    }
    if (path.endsWith('/messages')) return {items: [], next: 0, more: false}
    if (path.endsWith('/media') || path.endsWith('/commands')) return []
    if (path.endsWith('/settings/agent')) return {registered: false, fields: []}
    if (path.endsWith('/open')) return {}
  })
  const button = name => page.getByRole('button', {name, exact: true})
  await button('网页聊天').click()
  await page.getByRole('button', {name: '甲 私聊'}).click()
  const body = page.getByRole('textbox', {name: '网页消息正文'})
  await body.fill('原来的草稿')
  await button('发送消息').click()
  const query = button('查询原请求')
  await query.waitFor()
  await button('返回聊天室列表').click()
  await page.getByRole('button', {name: '乙 私聊'}).click()
  await body.fill('另一间的草稿')
  await button('返回聊天室列表').click()
  await page.getByRole('button', {name: '甲 私聊'}).click()
  await query.waitFor()
  assert.equal(await body.inputValue(), '原来的草稿')
  await query.click()
  await query.waitFor({state: 'hidden'})
  assert.equal(await body.inputValue(), '')
  assert.equal(writes.length, 1)
  assert.deepEqual(queries, [`chat/rooms/room-0/operations/${writes[0].operationId}`])
})

test('定时器拒绝错误目标的回执，仅以原编号恢复已确认操作', async t => {
  const writes = [], queries = []
  const timer = {id: 'timer', name: '隔离规则', state: 'ACTIVE', revision: 7, actions: ['PAUSE'], rule: {kind: 'CUSTOM', rule: '', zone: ''}}
  const page = await openConsole(t, (path, request) => {
    if (path !== 'management/teaneko.core:runtime') return
    const data = request.postDataJSON()
    if (data.action === 'TIMERS') return {items: [timer], categories: [], more: false}
    if (data.action === 'CHANGE') {
      writes.push(data)
      return {operationId: data.change.operationId, timer: '其他', revision: 8, paused: true, at: now, note: ''}
    }
    if (data.action === 'OPERATION') {
      queries.push(data.operationId)
      return {operationId: data.operationId, timer: 'timer', revision: 8, paused: true, at: now, note: '已确认'}
    }
  })
  const button = name => page.getByRole('button', {name, exact: true})
  await button('任务与日志').click()
  await button('暂停').click()
  await button('确认').click()
  const query = button('查询原回执')
  await query.click()
  await query.waitFor({state: 'hidden'})
  assert.equal(writes.length, 1)
  assert.deepEqual(queries, [writes[0].change.operationId])
})
