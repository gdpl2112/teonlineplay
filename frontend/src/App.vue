<script setup>
import { computed, nextTick, onBeforeUnmount, ref, shallowRef } from 'vue'
import Hls from 'hls.js'

const keyword = ref('')
const submitted = ref('')
const page = ref(1)
const total = ref(0)
const results = ref([])
const loading = ref(false)
const error = ref('')

const detail = ref(null)
const episode = ref(1)
const sources = ref([])
const activeSource = ref('')
const playerError = ref('')
const videoEl = ref(null)
const hls = shallowRef(null)
/** 选集排序方向：false 正序（第 1 集在前），true 倒序 */
const episodeDesc = ref(false)

/** 按当前排序方向输出的分集列表，同时预计算只到分钟的时长文案 */
const sortedEpisodes = computed(() => {
  const list = (detail.value?.episodes || []).map((item) => ({
    ...item,
    minutes: formatMinutes(item.duration)
  }))
  return episodeDesc.value ? list.reverse() : list
})

const suggestions = ['斗罗大陆', '仙逆', '谷雨', '科幻']

/**
 * 把上游时长裁剪到分钟：0:19:59.120000 → 19 分，1:05:30 → 1 小时 5 分。
 * 兼容 H:MM:SS(.微秒)、MM:SS 与纯秒数三种写法，无法解析时返回空串。
 */
function formatMinutes(raw) {
  if (raw === null || raw === undefined || raw === '') return ''
  const parts = String(raw).trim().split(':').map((part) => Number.parseFloat(part))
  if (!parts.length || parts.some((n) => Number.isNaN(n))) return ''
  const [h = 0, m = 0, s = 0] = parts.length === 3 ? parts : [0, ...parts]
  const totalMinutes = Math.max(1, Math.round(h * 60 + m + s / 60))
  const hours = Math.floor(totalMinutes / 60)
  const minutes = totalMinutes % 60
  if (!hours) return `${minutes} 分`
  return minutes ? `${hours} 小时 ${minutes} 分` : `${hours} 小时`
}

async function getJson(url) {
  const response = await fetch(url)
  const body = await response.json().catch(() => ({}))
  if (!response.ok) {
    throw new Error(body.message || '请求失败，请稍后再试')
  }
  return body
}

async function runSearch(targetPage = 1) {
  const word = keyword.value.trim()
  if (!word) return
  loading.value = true
  error.value = ''
  try {
    const data = await getJson(`/api/search?kw=${encodeURIComponent(word)}&page=${targetPage}`)
    results.value = data.list || []
    total.value = data.total || 0
    page.value = targetPage
    submitted.value = word
  } catch (e) {
    error.value = e.message
    results.value = []
  } finally {
    loading.value = false
  }
}

function useSuggestion(word) {
  keyword.value = word
  runSearch(1)
}

async function openVideo(id) {
  loading.value = true
  error.value = ''
  playerError.value = ''
  try {
    detail.value = await getJson(`/api/video/${id}`)
    window.scrollTo({ top: 0, behavior: 'smooth' })
    await loadPlay(detail.value.episodes?.[0]?.index || 1)
  } catch (e) {
    error.value = e.message
  } finally {
    loading.value = false
  }
}

async function loadPlay(ep) {
  episode.value = ep
  playerError.value = ''
  sources.value = []
  activeSource.value = ''
  try {
    const data = await getJson(`/api/video/${detail.value.id}/play?episode=${ep}`)
    sources.value = data.sources || []
    if (sources.value.length) {
      await chooseSource(sources.value[0].url)
    } else {
      playerError.value = '这个分集暂时没有可用的播放地址'
    }
  } catch (e) {
    playerError.value = e.message
  }
}

function base64Url(text) {
  const bytes = new TextEncoder().encode(text)
  let binary = ''
  bytes.forEach((byte) => { binary += String.fromCharCode(byte) })
  return btoa(binary).replace(/\+/g, '-').replace(/\//g, '_').replace(/=+$/, '')
}

/**
 * 封面图统一走后端代理：上游图片只有 http，HTTPS 页面会把它升级成 https 而图床没有证书，
 * 结果整页海报加载失败。换成同源地址后只由服务端回源，顺带绕过图床 Referer 防盗链。
 */
function imageUrl(raw) {
  if (!raw) return ''
  const url = raw.startsWith('//') ? `http:${raw}` : raw
  if (!/^https?:\/\//i.test(url)) return url
  return `/api/img?u=${base64Url(url)}`
}

async function chooseSource(url) {
  activeSource.value = url
  playerError.value = ''
  await nextTick()
  const video = videoEl.value
  if (!video) return
  if (hls.value) {
    hls.value.destroy()
    hls.value = null
  }
  const proxied = `/api/hls?u=${base64Url(url)}`
  if (Hls.isSupported()) {
    const instance = new Hls({ maxBufferLength: 30 })
    instance.on(Hls.Events.ERROR, (_event, data) => {
      if (data.fatal) playerError.value = '播放中断，换一个来源试试'
    })
    instance.loadSource(proxied)
    instance.attachMedia(video)
    hls.value = instance
  } else if (video.canPlayType('application/vnd.apple.mpegurl')) {
    video.src = proxied
  } else {
    playerError.value = '当前浏览器不支持 HLS 播放'
  }
}

function backToSearch() {
  detail.value = null
  stopPlayer()
}

function stopPlayer() {
  if (hls.value) {
    hls.value.destroy()
    hls.value = null
  }
}

onBeforeUnmount(stopPlayer)
</script>

<template>
  <div class="shell">
    <header class="topbar">
      <button class="brand" type="button" @click="backToSearch">
        <span class="brand-mark" aria-hidden="true"></span>
        <span>
          <strong>楉禹放映室</strong>
          <em>TIANE PICTURE HOUSE</em>
        </span>
      </button>
      <p class="topbar-note">在线检索 · 即点即看</p>
    </header>

    <main v-if="!detail">
      <section class="hero">
        <div class="hero-copy">
          <p class="eyebrow">今晚的片单</p>
          <h1>想看的片子，<br />现在就能开场。</h1>
          <p class="lede">
            片名、演员、题材都行。找到之后直接播放，不用注册。
          </p>
        </div>
        <div class="hero-search">
          <form class="search-form" @submit.prevent="runSearch(1)">
            <label for="kw">搜索影片</label>
            <div class="search-line">
              <input
                id="kw"
                v-model="keyword"
                type="search"
                placeholder="例如：测试"
                autocomplete="off"
              />
              <button type="submit" :disabled="loading">
                {{ loading ? '查找中' : '搜索' }}
              </button>
            </div>
          </form>
          <div class="suggestions">
            <span>试试</span>
            <button
              v-for="word in suggestions"
              :key="word"
              type="button"
              @click="useSuggestion(word)"
            >{{ word }}</button>
          </div>
        </div>
      </section>

      <p v-if="error" class="notice error">{{ error }}</p>

      <section v-if="submitted" class="results">
        <div class="section-head">
          <h2>「{{ submitted }}」的搜索结果</h2>
          <p v-if="total">{{ total }} 部影片</p>
        </div>
        <ul v-if="results.length" class="result-list">
          <li v-for="item in results" :key="item.id" class="result-row">
            <img
              v-if="item.vod_pic"
              class="poster"
              :src="imageUrl(item.vod_pic)"
              :alt="item.vod_name"
              loading="lazy"
            />
            <div v-else class="poster poster-empty" aria-hidden="true"></div>
            <div class="result-main">
              <h3>{{ item.vod_name }}</h3>
              <p class="meta">
                <span v-if="item.vod_year">{{ item.vod_year }}</span>
                <span v-if="item.vod_area">{{ item.vod_area }}</span>
                <span v-if="item.vod_tag">{{ item.vod_tag }}</span>
                <span v-if="item.vod_douban_score">豆瓣 {{ item.vod_douban_score }}</span>
              </p>
              <p v-if="item.vod_actor" class="credit">主演 {{ item.vod_actor }}</p>
            </div>
            <button class="watch" type="button" @click="openVideo(item.id)">放映</button>
          </li>
        </ul>
        <p v-else-if="!loading" class="notice">没有找到影片。换个关键词试试。</p>
        <div v-if="results.length" class="pager">
          <button type="button" :disabled="page <= 1" @click="runSearch(page - 1)">上一页</button>
          <span>第 {{ page }} 页</span>
          <button type="button" :disabled="results.length < 20" @click="runSearch(page + 1)">下一页</button>
        </div>
      </section>

      <section v-else class="intro">
        <p class="eyebrow">怎么用</p>
        <p>
          输入关键词，点开一部片子，选好分集就能看。播放地址由服务器实时获取，
          由本机代理转发，避免跨域和来源失效。
        </p>
      </section>
    </main>

    <main v-else class="detail">
      <button class="back" type="button" @click="backToSearch">← 返回搜索</button>

      <div class="stage">
        <video ref="videoEl" controls playsinline></video>
        <p v-if="playerError" class="player-error">{{ playerError }}</p>
      </div>

      <div v-if="sources.length > 1" class="source-bar">
        <span>来源</span>
        <button
          v-for="source in sources"
          :key="source.url"
          type="button"
          :class="{ active: source.url === activeSource }"
          @click="chooseSource(source.url)"
        >{{ source.name }}</button>
      </div>

      <section class="detail-info">
        <img v-if="detail.vod_pic" class="detail-poster" :src="imageUrl(detail.vod_pic)" :alt="detail.vod_name" />
        <div>
          <h1>{{ detail.vod_name }}</h1>
          <p class="meta">
            <span v-if="detail.vod_year">{{ detail.vod_year }}</span>
            <span v-if="detail.vod_area">{{ detail.vod_area }}</span>
            <span v-if="detail.vod_tag">{{ detail.vod_tag }}</span>
            <span v-if="detail.vod_douban_score">豆瓣 {{ detail.vod_douban_score }}</span>
          </p>
          <p v-if="detail.vod_director" class="credit">导演 {{ detail.vod_director }}</p>
          <p v-if="detail.vod_actor" class="credit">主演 {{ detail.vod_actor }}</p>
          <p v-if="detail.vod_blurb" class="blurb">{{ detail.vod_blurb }}</p>
        </div>
      </section>

      <section v-if="detail.episodes?.length" class="episodes">
        <div class="episode-head">
          <h2>选集</h2>
          <div class="episode-sort" role="group" aria-label="选集排序">
            <button
              type="button"
              :class="{ active: !episodeDesc }"
              :aria-pressed="!episodeDesc"
              @click="episodeDesc = false"
            >正序 ↑</button>
            <button
              type="button"
              :class="{ active: episodeDesc }"
              :aria-pressed="episodeDesc"
              @click="episodeDesc = true"
            >倒序 ↓</button>
          </div>
        </div>
        <div class="episode-list">
          <button
            v-for="item in sortedEpisodes"
            :key="item.id"
            type="button"
            :class="{ active: item.index === episode }"
            @click="loadPlay(item.index)"
          >
            <span class="episode-name">{{ item.name || `第 ${item.index} 集` }}</span>
            <small v-if="item.minutes">{{ item.minutes }}</small>
          </button>
        </div>
      </section>
    </main>

    <footer class="foot">
      <span>楉禹放映室</span>
      <span>数据来自公开接口，仅供学习研究</span>
      <a
        class="foot-author"
        href="https://github.com/kloping"
        target="_blank"
        rel="noopener noreferrer"
      >github@kloping</a>
    </footer>
  </div>
</template>