import { defineAsyncComponent, h, type Component } from 'vue'
import { ElAlert, ElSkeleton } from 'element-plus'

export function lazyPanel<T extends Component>(loader: () => Promise<{ default: T }>) {
  return defineAsyncComponent<T>({
    loader,
    loadingComponent: () => h(ElSkeleton, { rows: 5, animated: true }),
    errorComponent: () =>
      h(ElAlert, { type: 'error', title: '页面加载失败，请检查网络后刷新页面', closable: false }),
    onError(_error, retry, fail, attempts) {
      if (attempts === 1) setTimeout(retry, 600)
      else fail()
    },
  })
}
