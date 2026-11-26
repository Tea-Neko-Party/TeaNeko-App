<script setup lang="ts">
// 2026/11/07：按功能目录引用共享能力与页面契约。
// 2026/11/10：模型样板来自已注册供应商适配器，新增后由模型页面接续保存与应用。
import {computed, nextTick, ref} from 'vue'
import {ElButton, ElDialog, ElInput, ElOption, ElSelect, ElSwitch} from 'element-plus'
import type {CredentialInput} from '../settings/files/FileFieldEditor.vue'
import ModelNamePicker from './ModelNamePicker.vue'
import ModelIcon from './ModelIcon.vue'
import ConsoleIcon from '../../shared/components/ConsoleIcon.vue'
import {usePageDraft} from '../../shared/lifecycle/page-guards'

interface ModelRoute {id: string; name: string; description: string; defaults: Record<string, unknown>; models: string[]; contextWindows?: Record<string, number>; icon?: string}
export interface ModelCatalog {routes: ModelRoute[]; inputs: CredentialInput[]}
const props = defineProps<{catalog: ModelCatalog; configured: string[]; disabled: boolean; hasDefault: boolean}>()
const emit = defineEmits<{append: [value: Record<string, unknown>, defaultRoute: boolean]}>()
const open = ref(false)
const picking = ref(false)
const custom = ref(false)
const routeId = ref('')
const configurationId = ref('')
const form = ref({model: '', url: '', path: '', output: '', context: '', ratio: '0.8'})
const inputId = ref('manual')
const secret = ref('')
const makeDefault = ref(false)
const attempted = ref(false)
const formElement = ref<HTMLElement>()
// 2026/11/06：新增模型弹窗尚未提交的参数随页面草稿一并保护。
usePageDraft(() => ({dirty: open.value}))
const route = computed(() => props.catalog.routes.find(item => item.id === routeId.value))
const input = computed(() => props.catalog.inputs.find(item => item.id === inputId.value) ?? props.catalog.inputs[0])
const available = computed(() => props.catalog.routes)

function selectRoute(id: string) {
  routeId.value = id
  // 2026/11/04：同一协议允许反复添加，建议未使用的路由；提交时仍检查唯一性。
  let candidate = id
  for (let suffix = 2; props.configured.includes(candidate); suffix++) candidate = `${id}-${suffix}`
  configurationId.value = candidate
  const defaults = route.value?.defaults ?? {}
  form.value = {model: String(defaults.model ?? ''), url: String(defaults['base-url'] ?? ''), path: String(defaults['api-path'] ?? ''),
    output: String(defaults['max-tokens'] ?? ''), context: String(defaults['context-window-tokens'] ?? ''), ratio: String(defaults['context-input-ratio'] ?? 0.8)}
}
function begin(id: string, customize = false) {
  picking.value = false
  custom.value = customize
  secret.value = ''
  attempted.value = false
  makeDefault.value = !props.hasDefault
  selectRoute(id)
  open.value = true
}
const errors = computed(() => {
  const issues: Record<string, string> = {}
  if (!/^[a-z][a-z0-9-]{0,63}$/.test(configurationId.value)) issues.id = '以小写字母开头，只能使用小写字母、数字或连字符，最多 64 字符。'
  else if (props.configured.includes(configurationId.value)) issues.id = '此路由已存在。'
  else if (configurationId.value !== routeId.value && props.catalog.routes.some(item => item.id === configurationId.value)) issues.id = '该标识属于另一协议。'
  if (!form.value.model.trim()) issues.model = '请填写或选择模型。'
  if (!Number.isSafeInteger(Number(form.value.output)) || Number(form.value.output) < 1) issues.output = '最大输出须为正整数。'
  if (!Number.isSafeInteger(Number(form.value.context)) || Number(form.value.context) <= Number(form.value.output)) issues.context = '上下文容量须为整数，且大于最大输出。'
  if (!(Number(form.value.ratio) > 0 && Number(form.value.ratio) <= 1)) issues.ratio = '输入比例须大于 0 且不超过 1。'
  if (custom.value && !form.value.url.trim()) issues.url = '请输入服务地址。'
  if (custom.value && !form.value.path.trim()) issues.path = '请输入接口路径。'
  if (secret.value && (!input.value || !new RegExp(input.value.pattern).test(secret.value))) issues.secret = input.value?.placeholder ?? '凭据输入方式不可用。'
  return issues
})
async function add() {
  attempted.value = true
  if (!route.value || Object.keys(errors.value).length) {
    await nextTick()
    const message = formElement.value?.querySelector<HTMLElement>('.field-error')
    const details = message?.closest('details')
    if (details) details.open = true
    message?.parentElement?.querySelector<HTMLElement>('input')?.focus({preventScroll: true})
    message?.scrollIntoView({block: 'center'})
    return
  }
  const mode = input.value
  const value: Record<string, unknown> = {...route.value.defaults, id: configurationId.value, adapter: routeId.value, model: form.value.model.trim(),
    'max-tokens': Number(form.value.output), 'context-window-tokens': Number(form.value.context),
    'context-input-ratio': Number(form.value.ratio), 'api-key': secret.value && mode ? mode.prefix + secret.value + mode.suffix : ''}
  if (custom.value) { value['base-url'] = form.value.url.trim(); value['api-path'] = form.value.path.trim() }
  emit('append', value, makeDefault.value)
  secret.value = ''
  open.value = false
}
</script>

<template>
  <div class="model-template-picker"><ElButton circle :disabled="disabled || !available.length" aria-label="添加模型" title="添加模型" @click="picking = true; open = true"><ConsoleIcon name="plus" /></ElButton>
    <!-- 2026/11/04：新增入口只保留加号，类型目录与配置表单在同一弹窗分步展示。 -->
    <ElDialog v-model="open" :title="picking ? '添加模型' : custom ? '自定义模型' : `添加 ${route?.name ?? '模型'} 样板`" class="model-form-dialog" width="min(620px, 94vw)" @closed="secret = ''">
      <div v-if="picking"><p class="small muted">选择类型，自动填写协议连接。同一类型可添加多次。</p><div class="model-template-grid"><button v-for="item in catalog.routes" :key="item.id" class="model-template-button" @click="begin(item.id)"><ModelIcon :icon="item.icon" :name="item.name" /><span>{{ item.name }}</span><span class="muted">＋</span></button><ElButton :disabled="!available.length" @click="begin(available[0]!.id, true)">自定义模型</ElButton></div></div>
      <div v-else ref="formElement" class="model-create-form">
        <label>路由标识<ElInput v-model="configurationId" aria-label="新增模型路由标识" placeholder="例如 deepseek-chat" />
          <small v-if="attempted && errors.id" class="field-error">{{ errors.id }}</small></label>
        <div><label>模型名称</label><ModelNamePicker v-model="form.model" :names="route?.models ?? []" label="新增模型名称" @select="value => { const capacity = route?.contextWindows?.[value]; if (capacity) form.context = String(capacity) }" />
          <small v-if="attempted && errors.model" class="field-error">{{ errors.model }}</small></div>
        <label>API 密钥输入方式<ElSelect v-model="inputId" aria-label="新增模型密钥输入方式" @change="secret = ''"><ElOption v-for="mode in catalog.inputs" :key="mode.id" :value="mode.id" :label="mode.name" /></ElSelect></label>
        <label>API 密钥<ElInput v-model="secret" :type="input?.secret ? 'password' : 'text'" :placeholder="input?.placeholder" aria-label="新增模型密钥" autocomplete="off" />
          <small v-if="attempted && errors.secret" class="field-error">{{ errors.secret }}</small></label>
        <p class="small muted">{{ input?.description }} 留空可先保存，配置密钥后才能调用。</p>
        <label class="model-default-toggle">设为默认模型<ElSwitch v-model="makeDefault" aria-label="新增后设为默认模型" /></label>
        <details class="model-connection" :open="custom || !!(errors.output || errors.context || errors.ratio)">
          <summary>连接与额度</summary>
          <label>协议适配器<ElSelect :model-value="routeId" :disabled="!custom" aria-label="新增模型协议适配器" @update:model-value="value => selectRoute(String(value))"><ElOption v-for="item in available" :key="item.id" :value="item.id" :label="item.name" /></ElSelect></label>
          <p v-if="route?.description" class="small muted">{{ route.description }}</p>
          <label>服务地址<ElInput v-model="form.url" :readonly="!custom" aria-label="新增模型服务地址" placeholder="https://example.com/v1" /><small v-if="attempted && errors.url" class="field-error">{{ errors.url }}</small></label>
          <label>接口路径<ElInput v-model="form.path" :readonly="!custom" aria-label="新增模型接口路径" placeholder="/chat/completions" /><small v-if="attempted && errors.path" class="field-error">{{ errors.path }}</small></label>
          <div class="model-create-numbers">
            <label>最大输出 token<ElInput v-model="form.output" type="number" aria-label="新增模型最大输出" /><small v-if="attempted && errors.output" class="field-error">{{ errors.output }}</small></label>
            <label>上下文总容量<ElInput v-model="form.context" type="number" aria-label="新增模型上下文容量" /><small v-if="attempted && errors.context" class="field-error">{{ errors.context }}</small></label>
          </div>
          <label>输入上下文占比<ElInput v-model="form.ratio" type="number" aria-label="新增模型输入比例" /><small v-if="attempted && errors.ratio" class="field-error">{{ errors.ratio }}</small></label>
        </details>
        <p class="small muted">保存后应用到新请求。YAML 会重新排版，原注释会清除。</p>
      </div>
      <template v-if="!picking" #footer><div class="editor-actions"><ElButton @click="secret = ''; picking = true">返回</ElButton><ElButton @click="open = false">取消</ElButton><ElButton type="primary" @click="add">保存模型</ElButton></div></template>
    </ElDialog>
  </div>
</template>
