(function () {
  const PAGE_SOURCE = 'icord-cookie-helper-page'
  const EXT_SOURCE = 'icord-cookie-helper'

  document.documentElement.setAttribute('data-icord-cookie-helper', '1')

  function requestCookies() {
    if (!chrome.runtime || !chrome.runtime.sendMessage) {
      return
    }
    chrome.runtime.sendMessage({ type: 'GET_ICORD_COOKIES' }, (response) => {
      if (chrome.runtime.lastError) {
        return
      }
      const detail = response || { complete: false, cookies: '', missing: [] }
      window.postMessage(
        {
          source: EXT_SOURCE,
          type: 'ICORD_COOKIES',
          detail
        },
        '*'
      )
    })
  }

  window.addEventListener('message', (event) => {
    if (event.source !== window) {
      return
    }
    const data = event.data
    if (!data || data.source !== PAGE_SOURCE || data.type !== 'REQUEST_ICORD_COOKIES') {
      return
    }
    requestCookies()
  })

  requestCookies()
  document.addEventListener('visibilitychange', () => {
    if (document.visibilityState === 'visible') {
      requestCookies()
    }
  })
  window.addEventListener('focus', requestCookies)
})()
