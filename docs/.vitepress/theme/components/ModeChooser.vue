<script setup lang="ts">
import { computed, ref } from 'vue'
import { withBase } from 'vitepress'

type Answers = {
  platform?: 'paper' | 'modded' | 'singleplayer'
  streaming?: boolean
  host?: 'panel' | 'own'
  bedrock?: boolean
  everyoneHasMod?: boolean
}

type Question = {
  key: keyof Answers
  text: string
  help?: string
  options: { label: string; value: Answers[keyof Answers] }[]
}

const answers = ref<Answers>({})

const questions = computed<Question[]>(() => {
  const a = answers.value
  const list: Question[] = [
    {
      key: 'platform',
      text: 'Where do you want to use URLCustomDiscs?',
      options: [
        { label: 'Paper server (plugin)', value: 'paper' },
        { label: 'Fabric or NeoForge server (mod)', value: 'modded' },
        { label: 'Singleplayer (mod)', value: 'singleplayer' },
      ],
    },
  ]
  if (!a.platform || a.platform === 'singleplayer') {
    return list
  }
  list.push({
    key: 'streaming',
    text: 'Do you need YouTube, SoundCloud or other music sites?',
    help: 'Links to audio files (Discord, Google Drive, Dropbox, .mp3…) work in every mode.',
    options: [
      { label: 'Yes', value: true },
      { label: 'No, links to audio files are fine', value: false },
    ],
  })
  if (a.streaming === undefined) {
    return list
  }
  list.push({
    key: 'host',
    text: 'Where does your server run?',
    help: 'Rented Minecraft hosts (Shockbyte, Apex, BisectHosting…) usually block extra ports and programs.',
    options: [
      { label: 'A rented Minecraft host (panel)', value: 'panel' },
      { label: 'A VPS, a dedicated server or my own computer', value: 'own' },
    ],
  })
  // Paper, or YouTube wanted on a machine of your own: self-hosted or API, nothing more to ask.
  if (a.host === undefined || a.platform === 'paper' || (a.streaming && a.host === 'own')) {
    return list
  }
  list.push({
    key: 'bedrock',
    text: 'Do Bedrock players join through Geyser?',
    options: [
      { label: 'Yes', value: true },
      { label: 'No, Java players only', value: false },
    ],
  })
  if (a.bedrock !== false) {
    return list
  }
  list.push({
    key: 'everyoneHasMod',
    text: 'Do all your players install the URLCustomDiscs mod (a modpack, for example)?',
    options: [
      { label: 'Yes, everyone has it', value: true },
      { label: 'No, some play with a vanilla game', value: false },
    ],
  })
  return list
})

type Result = {
  mode: 'api' | 'self-hosted' | 'client'
  title: string
  why: string
  note?: string
  link: string
}

const result = computed<Result | null>(() => {
  const a = answers.value
  if (a.platform === 'singleplayer') {
    return {
      mode: 'client',
      title: 'Client mode, automatically',
      why: 'In a singleplayer world, the mod always uses client mode: no pack, no API, nothing to set up. Install the mod (and Fabric API on Fabric), open your world and create discs.',
      link: '/modes/client',
    }
  }
  if (a.platform === undefined || a.streaming === undefined || a.host === undefined) {
    return null
  }
  const selfHostedPossible = a.host === 'own'
  if (a.platform === 'paper') {
    if (a.streaming && selfHostedPossible) {
      return selfHosted()
    }
    return api(a.streaming)
  }
  // Fabric or NeoForge server.
  if (a.bedrock === undefined) {
    return null
  }
  if (a.streaming && selfHostedPossible) {
    return selfHosted()
  }
  if (a.bedrock) {
    return api(a.streaming)
  }
  if (a.everyoneHasMod === undefined) {
    return null
  }
  if (a.everyoneHasMod) {
    return {
      mode: 'client',
      title: 'Client mode',
      why: 'Your players all have the mod: the server sends them the audio files directly. No resource pack, no API limits (only the file size), and it works on any host.',
      note: a.streaming ? 'Client mode does not read YouTube or SoundCloud: it needs a VPS or your own computer for self-hosted mode.' : undefined,
      link: '/modes/client',
    }
  }
  return api(a.streaming)
})

function api(wantedStreaming: boolean | undefined): Result {
  return {
    mode: 'api',
    title: 'API mode (the default)',
    why: 'Nothing to install or configure: the free URLCustomDiscs API converts your songs and hosts the disc pack. Players don\'t need the mod.',
    note: wantedStreaming
      ? 'YouTube and SoundCloud need self-hosted mode, which rented hosts usually block. Download the song as a file and use a Discord, Google Drive or Dropbox link instead.'
      : undefined,
    link: '/modes/api',
  }
}

function selfHosted(): Result {
  return {
    mode: 'self-hosted',
    title: 'Self-hosted mode',
    why: 'Your server converts the songs and hosts the pack itself: YouTube, SoundCloud and no limits. Players don\'t need the mod. You need to open one port (8085 by default) for the pack.',
    link: '/modes/self-hosted',
  }
}

function choose(key: keyof Answers, value: Answers[keyof Answers]) {
  // Changing an answer clears the ones after it.
  const order: (keyof Answers)[] = ['platform', 'streaming', 'host', 'bedrock', 'everyoneHasMod']
  const next: Answers = {}
  for (const k of order) {
    if (k === key) {
      ;(next as any)[k] = value
      break
    }
    ;(next as any)[k] = answers.value[k]
  }
  answers.value = next
}

function reset() {
  answers.value = {}
}
</script>

<template>
  <div class="mode-chooser">
    <div v-for="(q, index) in questions" :key="q.key" class="question">
      <p class="text"><span class="number">{{ index + 1 }}</span>{{ q.text }}</p>
      <p v-if="q.help" class="help">{{ q.help }}</p>
      <div class="options">
        <button
          v-for="option in q.options"
          :key="String(option.value)"
          type="button"
          :class="{ selected: answers[q.key] === option.value }"
          @click="choose(q.key, option.value)"
        >
          {{ option.label }}
        </button>
      </div>
    </div>

    <div v-if="result" class="result">
      <p class="label">Our pick for you</p>
      <p class="title">{{ result.title }}</p>
      <p>{{ result.why }}</p>
      <p v-if="result.note" class="note">{{ result.note }}</p>
      <p v-if="answers.platform !== 'singleplayer'" class="config">
        In <code>config.yml</code>: <code>mode: {{ result.mode }}</code>
      </p>
      <div class="actions">
        <a class="primary" :href="withBase(result.link)">Read about this mode</a>
        <button type="button" @click="reset">Start over</button>
      </div>
    </div>
  </div>
</template>

<style scoped>
.mode-chooser {
  border: 1px solid var(--vp-c-divider);
  border-radius: 12px;
  padding: 20px 24px;
  margin: 24px 0;
  background: var(--vp-c-bg-soft);
}
.question + .question {
  margin-top: 20px;
}
.text {
  font-weight: 600;
  margin: 0;
  display: flex;
  align-items: center;
  gap: 10px;
}
.number {
  display: inline-flex;
  align-items: center;
  justify-content: center;
  width: 24px;
  height: 24px;
  border-radius: 50%;
  background: var(--vp-c-brand-soft);
  color: var(--vp-c-brand-1);
  font-size: 13px;
  flex-shrink: 0;
}
.help {
  margin: 4px 0 0 34px;
  font-size: 14px;
  color: var(--vp-c-text-2);
}
.options {
  display: flex;
  flex-wrap: wrap;
  gap: 8px;
  margin: 10px 0 0 34px;
}
button,
a.primary {
  border: 1px solid var(--vp-c-divider);
  border-radius: 20px;
  padding: 6px 14px;
  font-size: 14px;
  background: var(--vp-c-bg);
  color: var(--vp-c-text-1);
  cursor: pointer;
  transition: border-color 0.2s, background 0.2s;
  text-decoration: none;
}
button:hover {
  border-color: var(--vp-c-brand-2);
}
button.selected {
  border-color: var(--vp-c-brand-1);
  background: var(--vp-c-brand-soft);
  color: var(--vp-c-brand-1);
  font-weight: 600;
}
.result {
  margin-top: 24px;
  padding: 16px 20px;
  border-radius: 10px;
  border: 1px solid var(--vp-c-brand-2);
  background: var(--vp-c-bg);
}
.result p {
  margin: 8px 0;
}
.result .label {
  font-size: 12px;
  text-transform: uppercase;
  letter-spacing: 0.08em;
  color: var(--vp-c-text-2);
  margin: 0;
}
.result .title {
  font-size: 20px;
  font-weight: 700;
  color: var(--vp-c-brand-1);
}
.result .note {
  font-size: 14px;
  color: var(--vp-c-warning-1);
}
.actions {
  display: flex;
  gap: 10px;
  margin-top: 14px;
  flex-wrap: wrap;
}
a.primary {
  background: var(--vp-c-brand-3);
  border-color: var(--vp-c-brand-3);
  color: var(--vp-c-white);
}
a.primary:hover {
  background: var(--vp-c-brand-2);
}
</style>
