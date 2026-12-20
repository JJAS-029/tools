import { BaseSideService } from '@zeppos/zml/base-side'

// Runs inside the Zepp app on the phone: it does the watch's network requests (httpRequest)
// and answers «eco» right away (to tell a Bluetooth problem from a network problem).
AppSideService(BaseSideService({
  onInit() { this.log('jjas side: onInit') },
  onRun() { this.log('jjas side: onRun') },
  onRequest(req, res) {
    this.log('jjas side: request ' + (req && req.method))
    if (req && req.method === 'eco') res(null, { ok: true, at: Date.now() })
    else res({ code: 1, message: 'método desconocido' })
  },
}))
