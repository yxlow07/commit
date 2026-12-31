import { BaseApp } from '@zeppos/zml/base-app'

// `fresh` is true from the moment the app starts until the home page has looked at it once; the home page
// uses it to send you back into a workout that was under way when the app was closed or restarted.
App(BaseApp({ globalData: { fresh: true } }))
