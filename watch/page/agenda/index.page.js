import { push } from '@zos/router'
import { defineListPage } from '../../utils/listpage.js'
import { agendaEntries } from '../../lib/agenda.js'
import { load, save } from '../../utils/store.js'

defineListPage({
  title: 'Agenda',
  method: 'TODOS',
  cacheKey: 'todos',
  empty: 'Nothing to do. Enjoy it.',
  entries(todos) {
    return agendaEntries(todos, load('doneToday', []), Date.now())
  },
  tap(entry) {
    save('detail', entry)
    push({ url: 'page/detail/index.page' })
  },
})
