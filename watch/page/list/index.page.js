import { push } from '@zos/router'
import { defineListPage } from '../../utils/listpage.js'
import { listEntries } from '../../lib/lists.js'
import { load, save } from '../../utils/store.js'

const nav = () => load('nav', {}) || {}

// Open entries first, then the ones ticked off (muted, struck through). Tap one to open it.
defineListPage({
  title: 'List',
  method: 'LISTS',
  cacheKey: 'lists',
  empty: 'Nothing in this list yet.',
  entries(lists) {
    const list = lists.find((l) => l.id === nav().listId)
    return listEntries(list).map((e) => Object.assign(e, { group: list ? list.name : '', listId: nav().listId }))
  },
  tap(entry) {
    save('detail', entry)
    push({ url: 'page/detail/index.page' })
  },
})
