import {ref} from 'vue'
import {ApiError} from '../api/client'

export function usePageAction(expired: () => void, fallback: string) {
  const busy = ref(false)
  const error = ref('')

  async function run(action: () => Promise<void>) {
    if (busy.value) return
    busy.value = true
    error.value = ''
    try { await action() }
    catch (failure) {
      error.value = failure instanceof Error ? failure.message : fallback
      if (failure instanceof ApiError && failure.status === 401) expired()
    } finally { busy.value = false }
  }
  return {busy, error, run}
}
