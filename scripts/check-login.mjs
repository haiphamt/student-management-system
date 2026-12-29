import assert from 'node:assert/strict'
import { setTimeout as wait } from 'node:timers/promises'

const base = new URL(process.argv[2])
const username = process.env.BOOTSTRAP_ADMIN_USERNAME
const password = process.env.BOOTSTRAP_ADMIN_PASSWORD
assert(username && password, 'Supply the test administrator credentials via the environment')
const request = (path, options) => fetch(new URL(path, base), {
  signal: AbortSignal.timeout(30000), redirect: 'error', ...options,
})
let ready = false
for (let attempt = 0; attempt < 60; attempt++) {
  const response = await request('/v1/auth/me').catch(() => null)
  if (response?.status === 401) {
    ready = true
    break
  }
  await wait(2000)
}
assert(ready, 'Expected 401 from the API before login')
const page = await request('/auth/login')
assert.equal(page.status, 200)
assert.match(await page.text(), /<title>StudentAtlas/)
const login = await request('/v1/auth/login', {
  method: 'POST',
  headers: { 'Content-Type': 'application/json', Origin: base.origin },
  body: JSON.stringify({ username, password }),
})
assert.equal(login.status, 200)
const token = (await login.json()).data.token
assert(token, 'Expected an access token')
const headers = { Authorization: 'Bearer ' + token }
const me = await request('/v1/auth/me', { headers })
assert.equal(me.status, 200)
assert.equal((await me.json()).data.role, 'ADMIN')
const accounts = await request('/v1/accounts', { headers })
assert.equal(accounts.status, 200)
assert((await accounts.json()).data.some(account => account.username === username))
console.log('Login page, anonymous request, sign-in, identity and account list passed.')
