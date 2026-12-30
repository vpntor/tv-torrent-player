import { gcm } from '@noble/ciphers/aes'
const el = id => document.getElementById(id)
const token = location.hash.slice(1)
history.replaceState(null, '', location.pathname)
const submit = el('submit')
const valid = /^[a-zA-Z0-9_-]{43}$/.test(token)
const expired = () => {
  submit.disabled = true
  if (!el('password')) return
  el('password').value = ''
  el('status').textContent = document.body.dataset.expired
}
if (!valid) expired()
else {
  const key = Uint8Array.from(atob(token.replace(/-/g, '+').replace(/_/g, '/') + '='), c => c.charCodeAt(0))
  submit.disabled = false
  const timer = setTimeout(() => { key.fill(0); expired() }, 180000)
  window.addEventListener('pagehide', () => key.fill(0))
  el('keyboard').onsubmit = async event => {
    event.preventDefault()
    if (submit.disabled) return
    submit.disabled = true
    clearTimeout(timer)
    try {
      const payload = new TextEncoder().encode(JSON.stringify({
        username: el('username').value.trim(), password: el('password').value, captcha: el('captcha').value.trim()
      }))
      el('password').value = ''
      const iv = crypto.getRandomValues(new Uint8Array(12))
      const data = gcm(key, iv).encrypt(payload)
      key.fill(0)
      payload.fill(0)
      const body = new Uint8Array(iv.length + data.length)
      body.set(iv)
      body.set(data, iv.length)
      const res = await fetch(location.pathname, {
        method: 'POST', body, redirect: 'error', credentials: 'omit',
        headers: {'Content-Type': 'application/octet-stream'}
      })
      if (res.status !== 202) return expired()
      el('keyboard').remove()
      el('status').textContent = document.body.dataset.sent
    } catch { expired() }
  }
}
window.addEventListener('pagehide', expired)
