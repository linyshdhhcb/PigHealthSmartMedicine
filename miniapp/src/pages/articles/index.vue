<script setup lang="ts">
import { computed, ref, watch } from 'vue'
import { onLoad, onShow, onHide, onUnload } from '@dcloudio/uni-app'
import { farm, me, scope, refresh, field, describe, downloadArticleImage } from '../../core/session'
import { articleId, articleCategories, articleParts, type ArticleSummary, type ArticleDetail } from '../../core/article-content'

const initial = scope.value
const allowed = computed(() => !!farm.value && !!me.value && scope.value === initial)
const query = ref(''), category = ref(''), applied = ref({ query: '', category: '' })
const categories = ['全部分类', ...articleCategories]
const rows = ref<ArticleSummary[]>([]), total = ref(0), page = ref(0), size = 12
const detail = ref<ArticleDetail>(), selectedId = ref('')
const busy = ref(false), error = ref(''), loaded = ref(false), hidden = ref(false)
const coverPaths = ref<Record<string, string>>({}), imagePaths = ref<Record<string, string>>({})
const failed = ref<Record<string, boolean>>({})
const parts = computed(() => detail.value ? articleParts(detail.value.body, detail.value.imageIds) : [])
let generation = 0
const inFlight = new Set<string>()

function clearContent() {
  generation++
  rows.value = []; detail.value = undefined; coverPaths.value = {}; imagePaths.value = {}
  failed.value = {}; error.value = ''; loaded.value = false; busy.value = false
  total.value = page.value = 0
}
function current(seq: number) { return seq === generation && allowed.value && !hidden.value }
watch(scope, () => { if (!allowed.value) clearContent() }, { flush: 'sync' })
function changeCategory(event: { detail: { value: string | number } }) {
  category.value = categories[Number(event.detail.value)] === '全部分类' ? '' : categories[Number(event.detail.value)] || ''
  void search()
}
function run(seq: number, action: () => Promise<void>) {
  busy.value = true; error.value = ''
  return action().catch(e => { if (current(seq)) error.value = describe(e) })
    .finally(() => { if (current(seq)) busy.value = false })
}
async function loadImages(items: { article: string; image: string }[], target: 'cover' | 'body', seq: number) {
  // Limit parallel downloads to three; do not retain local paths across account,
  // farm, page/search, or foreground changes. WeChat owns temporary files.
  let index = 0
  async function worker() {
    while (current(seq) && index < items.length) {
      const item = items[index++]!, key = item.article + ':' + item.image
      const request = seq + ":" + target + ":" + key
      if (inFlight.has(request)) continue
      inFlight.add(request)
      try {
        const path = await downloadArticleImage(item.article, item.image)
        if (current(seq)) {
          if (target === 'cover') coverPaths.value[item.article] = path
          else imagePaths.value[item.image] = path
        }
      } catch {
        if (current(seq)) failed.value[key] = true
      } finally { inFlight.delete(request) }
    }
  }
  await Promise.all(Array.from({ length: Math.min(3, items.length) }, () => worker()))
}
async function fetchList(next: number, seq: number) {
  const params = '?query=' + encodeURIComponent(applied.value.query) + '&category=' + encodeURIComponent(applied.value.category) + '&page=' + next + '&size=' + size
  const response = await field<{ items: ArticleSummary[]; total: number }>('/articles' + params)
  if (!current(seq)) return
  const published = response.items.filter(row => articleId(row.id) && row.status === 'PUBLISHED')
  const existing = new Set(rows.value.map(row => row.id))
  rows.value = next === 1 ? published : rows.value.concat(published.filter(row => !existing.has(row.id)))
  total.value = response.total; page.value = next; loaded.value = true
  void loadImages(published.filter(row => articleId(row.coverImageId)).map(row => ({article:row.id,image:row.coverImageId!})), 'cover', seq)
}
async function search(reset = false) {
  if (!allowed.value || hidden.value || busy.value) return
  if (reset) query.value = category.value = ''
  applied.value = { query: query.value.trim(), category: category.value }
  selectedId.value = ''; clearContent()
  const seq = generation
  await run(seq, async () => { await refresh(); if (current(seq)) await fetchList(1, seq) })
}
async function more() {
  if (!allowed.value || hidden.value || busy.value || page.value * size >= total.value) return
  const seq = generation
  await run(seq, () => fetchList(page.value + 1, seq))
}
async function open(id: string) {
  if (!articleId(id) || !allowed.value || hidden.value || busy.value) return
  selectedId.value = id; clearContent()
  const seq = generation
  await run(seq, async () => {
    await refresh(); if (!current(seq)) return
    const result = await field<ArticleDetail>('/articles/' + id)
    if (!current(seq)) return
    if (result.id !== id || result.status !== 'PUBLISHED') throw Error('文章已撤回或不可读取')
    detail.value = result; loaded.value = true
    const ids = new Set(parts.value.filter(part => part.kind === 'image').map(part => part.id))
    if (articleId(result.coverImageId)) ids.add(result.coverImageId)
    void loadImages([...ids].map(image => ({article:id,image})), 'body', seq)
  })
}
function retryImage(id: string) {
  const d = detail.value
  if (!d || !articleId(id) || !allowed.value || hidden.value) return
  const permitted = d.coverImageId === id || parts.value.some(part => part.kind === 'image' && part.id === id)
  if (!permitted) return
  delete failed.value[d.id + ':' + id]
  void loadImages([{article:d.id,image:id}], 'body', generation)
}
function imageError(article: string, image: string, cover = false) {
  if (!allowed.value || hidden.value) return
  failed.value[article + ':' + image] = true
  if (cover) delete coverPaths.value[article]
  else delete imagePaths.value[image]
}
function back() { selectedId.value = ''; void search() }
function conceal() { hidden.value = true; clearContent() }
onLoad(() => { void search() })
onShow(() => {
  if (!hidden.value) return
  hidden.value = false
  if (selectedId.value) void open(selectedId.value)
  else void search()
})
onHide(conceal); onUnload(conceal)
</script>

<template>
  <view class="screen article-reader">
    <view v-if="!allowed" class="warning">请返回首页核验身份，并选择已授权猪场。</view>
    <template v-else>
      <view class="line">
        <view class="heading grow">{{ selectedId ? '文章阅读' : '健康科普' }}</view>
        <button size="mini" :disabled="busy" @tap="selectedId ? back() : search()"> {{ selectedId ? '返回列表' : '刷新' }}</button>
      </view>
      <view v-if="error" class="warning">{{ error }}
        <button size="mini" :disabled="busy" @tap="selectedId ? open(selectedId) : search()">重试</button>
      </view>
      <view v-if="busy" class="muted">正在加载授权文章…</view>
      <template v-if="selectedId">
        <view v-if="detail" class="card article-detail">
          <view class="heading">{{ detail.title }}</view>
          <view class="muted article-meta">{{ detail.category }} · {{ detail.publishedAt ? new Date(detail.publishedAt).toLocaleDateString() : '' }}</view>
          <image v-if="detail.coverImageId && imagePaths[detail.coverImageId]" :src="imagePaths[detail.coverImageId]" mode="widthFix" class="article-figure" @error="imageError(detail.id, detail.coverImageId!)" />
          <view v-else-if="detail.coverImageId && failed[detail.id + ':' + detail.coverImageId]" class="muted" @tap="retryImage(detail.coverImageId)">封面加载失败，点击重试</view>
          <view class="article-summary">{{ detail.summary }}</view>
          <view v-for="(part, index) in parts" :key="index">
            <rich-text v-if="part.kind === 'html'" :nodes="part.html" />
            <view v-else class="article-image-block">
              <image v-if="imagePaths[part.id]" :src="imagePaths[part.id]" mode="widthFix" class="article-figure" @error="imageError(detail.id, part.id)" />
              <view v-else class="article-image-placeholder" @tap="retryImage(part.id)">{{ failed[detail.id + ':' + part.id] ? '图片加载失败，点击重试' : '正在加载图片…' }}</view>
              <view class="muted image-caption">{{ part.alt }}</view>
            </view>
          </view>
          <view class="muted article-source">资料来源：{{ detail.source }}</view>
          <view class="warning">本文仅供健康科普参考，不能替代兽医专业诊断和处置。</view>
        </view>
      </template>
      <template v-else>
        <view class="card">
          <input v-model="query" :maxlength="120" :disabled="busy" placeholder="搜索文章标题或摘要" confirm-type="search" @confirm="search()" />
          <picker mode="selector" :range="categories" :value="Math.max(0, categories.indexOf(category))" :disabled="busy" @change="changeCategory">
            <view>{{ category || '全部分类' }} ▾</view>
          </picker>
          <view class="line">
            <button class="grow" type="primary" :disabled="busy" @tap="search()">查询</button>
            <button :disabled="busy" @tap="search(true)">重置</button>
          </view>
        </view>
        <view v-if="loaded" class="muted">共 {{ total }} 篇已发布文章</view>
        <view v-if="loaded && !rows.length" class="card muted">暂无符合条件的科普文章</view>
        <view v-for="row in rows" :key="row.id" class="card article-row" @tap="open(row.id)">
          <image v-if="coverPaths[row.id]" :src="coverPaths[row.id]" mode="aspectFill" class="article-cover" lazy-load @error="imageError(row.id, row.coverImageId!, true)" />
          <view v-else class="article-cover article-cover-fallback">{{ row.coverImageId && !failed[row.id + ':' + row.coverImageId] ? '加载封面…' : '健康科普' }}</view>
          <view class="article-copy grow">
            <view class="article-category">{{ row.category }}</view>
            <view class="article-title">{{ row.title }}</view>
            <view class="muted article-excerpt">{{ row.summary }}</view>
            <view class="muted">{{ row.publishedAt ? new Date(row.publishedAt).toLocaleDateString() : '' }}</view>
          </view>
        </view>
        <button v-if="page * size < total" :disabled="busy" @tap="more()">加载更多</button>
      </template>
    </template>
  </view>
</template>

<style scoped>
.article-row {display:flex;gap:22rpx;align-items:flex-start}
.article-cover {width:184rpx;height:160rpx;border-radius:14rpx;flex-shrink:0}
.article-cover-fallback,.article-image-placeholder{display:flex;align-items:center;justify-content:center;background:#e7f4ef;color:#42665d;text-align:center;font-size:24rpx}
.article-copy{min-width:0}
.article-title{font-size:32rpx;font-weight:600;margin:6rpx 0;overflow-wrap:anywhere}
.article-category{font-size:24rpx;color:#007c60}
.article-excerpt{display:-webkit-box;-webkit-line-clamp:3;-webkit-box-orient:vertical;overflow:hidden}
.article-detail{font-size:30rpx;line-height:1.75;overflow-wrap:anywhere}
.article-meta,.article-source{margin:14rpx 0}
.article-summary{margin:24rpx 0;padding:18rpx;background:#eef8f4;border-left:5rpx solid #007c60}
.article-figure{width:100%;border-radius:14rpx;display:block;margin:14rpx 0}
.article-image-block{margin:18rpx 0}
.article-image-placeholder{min-height:140rpx;border-radius:14rpx}
.image-caption{text-align:center}
</style>
