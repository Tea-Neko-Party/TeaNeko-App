<script setup lang="ts">
// 2026/11/10：插件归属统一优先展示名称，稳定 ID 保留在悬停说明及筛选中。
import PluginLabel from '../../shared/plugins/PluginLabel.vue'
// 2026/11/07：按功能目录引用共享能力与页面契约。
// 2026/11/04：说明页面读取实际命令目录，查看说明不执行命令或取得其他成员权限。
import {computed, onMounted, ref, watch} from 'vue'
import {ElAlert, ElCard, ElEmpty, ElInput, ElOption, ElSelect, ElTag} from 'element-plus'
import {ApiError} from '../../shared/api/client'
import {useConsolePreferences} from '../../shared/state/console-preferences'
import CommandRules from './CommandRules.vue'
import PluginFilter from '../../shared/plugins/PluginFilter.vue'
import {
  pluginAvailability,
  pluginEnabled,
  pluginName,
  PluginRequestSuperseded,
  usePluginRequests
} from '../../shared/plugins/plugin-console'

interface Entry {pluginId?: string | null; command: string; displayName: string; aliases: string[]; subcommand: string; subAliases: string[]; insertion: string; usage: string; introduction: string; description: string; parameters: {name: string; type: string; description: string; optional: boolean; defaultValue: string}[]; permission: string; scope: string; clients: string[]; regex: boolean; management: boolean; defaultPermission: string; defaultScope: string; defaultPackages: string[]; permissionPackages: string[]; defaultClients: string[]}
const {advanced} = useConsolePreferences()
const emit = defineEmits<{expired: []}>()
const {request} = usePluginRequests()
let generation = 0
const entries = ref<Entry[]>([])
const query = ref('')
const pluginId = ref('')
const selected = ref('')
const busy = ref(false)
const error = ref('')
// 2026/11/07：按每个方法实际生效的声明筛选，再聚合主指令；类默认值不覆盖方法规则。
const scopeFilter = ref('')
const memberFilter = ref('')
const clientFilter = ref('')
const levels: Record<string, number> = {DEFAULT: 0, DEBUG: 1, OWNER: 2, ADMIN: 3, MEMBER: 4, ALL: 5}
function matchesRules(scope: string, permission: string, supported: string[]) {
  return (!scopeFilter.value || scope === scopeFilter.value)
    && (!memberFilter.value || (levels[permission] ?? 0) >= (levels[memberFilter.value] ?? 5))
    && (!clientFilter.value || supported.includes('ICommandClient') || supported.includes(clientFilter.value))
}
const matching = computed(() => entries.value.filter(item => pluginEnabled(item.pluginId) && (!pluginId.value || item.pluginId === pluginId.value) && `${item.command} ${item.displayName} ${item.aliases.join(' ')} ${item.usage} ${item.description} ${item.introduction} ${pluginName(item.pluginId)} ${item.pluginId ?? ''}`.toLowerCase().includes(query.value.toLowerCase())
  && matchesRules(item.scope, item.permission, item.clients)))
const commands = computed(() => [...new Set(matching.value.map(item => item.command))])
const current = computed(() => matching.value.filter(item => item.command === (commands.value.includes(selected.value) ? selected.value : commands.value[0])))
const permissions: Record<string, string> = {ALL: '所有成员', MEMBER: '普通成员', ADMIN: '管理员', OWNER: '群主 / 所有者', DEBUG: '调试权限'}
const scopes: Record<string, string> = {ALL: '所有聊天', GROUP: '群聊', PRIVATE: '私聊', OTHER: '其他来源'}
const clients: Record<string, string> = {ICommandClient: '所有客户端', OnebotTeaNekoClient: 'OneBot', WebTeaNekoClient: '网页聊天'}
const clientOptions = computed(() => [...new Set([...Object.keys(clients), ...entries.value.flatMap(item => item.clients)])].filter(value => value !== 'ICommandClient'))
const differentPackages = (item: Entry) => JSON.stringify([...item.permissionPackages].sort()) !== JSON.stringify([...item.defaultPackages].sort())
const differentClients = (item: Entry) => JSON.stringify([...item.clients].sort()) !== JSON.stringify([...item.defaultClients].sort())

async function load() {
  const current = ++generation
  busy.value = true
  error.value = ''
  try {
    const result = await request<Entry[]>('commands')
    if (current === generation) entries.value = result
  }
  catch (failure) {
    if (failure instanceof PluginRequestSuperseded || current !== generation) return
    error.value = failure instanceof Error ? failure.message : '指令目录暂不可用。'
    if (failure instanceof ApiError && failure.status === 401) emit('expired')
  } finally { if (current === generation) busy.value = false }
}
// 2026/11/07：重新启用也刷新真实命令目录，停用声明即时释放。
watch(pluginAvailability, () => { entries.value = entries.value.filter(item => pluginEnabled(item.pluginId)); void load() })
onMounted(load)
defineExpose({refresh: load})
</script>

<template>
  <div class="commands-page">
    <div class="editor-heading"><ElInput v-model="query" clearable placeholder="搜索指令、用法或说明" aria-label="搜索指令" /></div>
    <div class="command-filters"><PluginFilter v-model="pluginId" :items="entries" /><ElSelect v-model="scopeFilter" clearable placeholder="全部聊天范围" aria-label="筛选聊天范围"><ElOption label="全部聊天范围" value="" /><ElOption v-for="(label, value) in scopes" :key="value" :label="label" :value="value" /></ElSelect><ElSelect v-model="memberFilter" clearable placeholder="全部成员要求" aria-label="筛选可用成员"><ElOption v-for="(label, value) in permissions" :key="value" :label="label" :value="value" /></ElSelect><ElSelect v-model="clientFilter" clearable placeholder="全部客户端" aria-label="筛选客户端"><ElOption v-for="value in clientOptions" :key="value" :label="clients[value] ?? value" :value="value" /></ElSelect></div>
    <p class="small muted">“所有聊天”只匹配通用指令。执行时按当前目标复核权限。</p>
    <ElAlert v-if="error" :title="error" type="error" :closable="false" />
    <div class="settings-columns">
      <!-- 2026/11/04：前缀和中文名称并列，说明按职责分组，交替底色帮助扫描。 -->
      <ElCard shadow="never" class="target-list command-list"><button v-for="(command, index) in commands" :key="command" class="target-button" :class="{selected: current[0]?.command === command, alternate: index % 2 === 1}" @click="selected = command"><strong>{{ command }}</strong><span>{{ matching.find(item => item.command === command)?.displayName || command }}</span></button><ElEmpty v-if="!commands.length && !busy" description="没有匹配的指令" :image-size="60" /></ElCard>
      <div v-if="current.length" class="settings-editor">
        <ElCard shadow="never" class="command-general"><div class="command-title"><h2>{{ current[0]!.displayName || current[0]!.command }}</h2><code>{{ current[0]!.aliases.join('、') }}</code></div>
          <p v-if="current[0]!.introduction" class="command-introduction">{{ current[0]!.introduction }}</p>
          <details :open="advanced"><summary>默认权限与范围</summary><CommandRules :scope="current[0]!.defaultScope" :permission="current[0]!.defaultPermission" :clients="current[0]!.defaultClients" />
            <div v-if="current[0]!.defaultPackages.length" class="command-packages"><small>权限组</small><ElTag v-for="value in current[0]!.defaultPackages" :key="value" type="warning">{{ value }}</ElTag></div></details>
        </ElCard>
        <section v-for="group in [{title: '默认指令', items: current.filter(item => !item.subcommand)}, {title: '子指令', items: current.filter(item => item.subcommand)}]" v-show="group.items.length" :key="group.title" class="command-section">
          <h2>{{ group.title }}</h2>
          <details v-for="item in group.items" :key="item.usage" class="command-detail" :open="advanced">
            <summary><strong>{{ item.subcommand || '直接调用' }}</strong> <code>{{ item.usage }}</code></summary>
            <PluginLabel v-if="item.pluginId" :plugin-id="item.pluginId" />
            <CommandRules :scope="item.scope !== item.defaultScope ? item.scope : undefined" :permission="item.permission !== item.defaultPermission ? item.permission : undefined" :clients="differentClients(item) ? item.clients : undefined" />
            <div v-if="differentPackages(item)" class="command-packages"><small>特殊权限组</small><ElTag v-for="value in item.permissionPackages" :key="value" type="warning">{{ value }}</ElTag></div>
            <p v-if="item.description" class="command-introduction">{{ item.description }}</p>
            <div v-if="item.management || item.regex || item.subAliases.length > 1" class="editor-actions"><ElTag v-if="item.management" type="warning">仅管理来源</ElTag><ElTag v-if="item.regex" type="info">正则匹配</ElTag><span v-if="item.subAliases.length > 1" class="small muted">别名：{{ item.subAliases.join('、') }}</span></div>
            <!-- 2026/11/07：参数标识、填写要求和类型分行，说明与默认值独立展示。 -->
            <dl v-if="item.parameters.length" class="command-parameters"><template v-for="parameter in item.parameters" :key="parameter.name">
              <dt><code>{{ parameter.name }}</code><span class="small muted">{{ parameter.optional ? '可选' : '必填' }}</span><span class="small muted">类型：{{ parameter.type }}</span></dt>
              <dd><p>{{ parameter.description || '未提供参数说明' }}</p><p v-if="parameter.optional" class="small muted">默认：{{ parameter.defaultValue || '空值' }}</p></dd>
            </template></dl>
          </details>
        </section>
      </div>
    </div>
  </div>
</template>
