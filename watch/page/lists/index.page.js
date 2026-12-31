import { defineListPage } from '../../utils/listpage.js'
import { listSummary } from '../../lib/lists.js'
import { save } from '../../utils/store.js'
import { push } from '@zos/router'

defineListPage({
  title: 'Lists',
  method: 'LISTS',
  cacheKey: 'lists',
  empty: 'No lists yet. Make one in Commit on your phone.',
  entries(lists) {
    return lists.map((l) => ({ name: l.name, sub: listSummary(l), id: l.id }))
  },
  tap(entry) {
    save('nav', { listId: entry.id })
    push({ url: 'page/list/index.page' })
  },
})
