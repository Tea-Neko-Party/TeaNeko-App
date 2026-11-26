<script setup lang="ts">
// 2026/11/07：按功能目录引用共享能力与页面契约。
import {computed, ref} from 'vue'
import {ElAlert} from 'element-plus'
import MachineStatusView from './MachineStatusView.vue'
import PlatformCards from '../platforms/PlatformCards.vue'
import {usePageContext} from '../../app/pages/page-contracts'

// 2026/11/06：概览没有编辑草稿，离开即卸载机器采样，手动刷新仍复用原读取。
const context = usePageContext()
defineOptions({inheritAttrs: false})
const {platforms, overview} = context
const machine = ref<InstanceType<typeof MachineStatusView>>()
const connections = computed(() => platforms.value.reduce((total, item) => total + item.connections, 0))
const disconnected = computed(() => platforms.value.filter(item => item.state === 'DISCONNECTED').map(item => item.name))
const date = (value?: string) => value ? new Date(value).toLocaleString('zh-CN', {hour12: false}) : '尚未更新'
async function refresh() {
  await context.refresh()
  await machine.value?.refresh()
}
defineExpose({refresh})
</script>

<template>
  <ElAlert v-if="disconnected.length" :title="disconnected.join('、') + ' 未连接'" type="warning" show-icon :closable="false" />
  <div class="overview-summary"><span><strong>{{ platforms.length }}</strong> 个客户端</span><span><strong>{{ connections }}</strong> 个开放连接</span><span>版本 {{ overview?.version ?? '读取中' }}</span></div>
  <div class="section-title"><h2>客户端</h2><span class="small muted">{{ date(overview?.observedAt) }}</span></div>
  <PlatformCards />
  <MachineStatusView ref="machine" @expired="context.expired" />
</template>
