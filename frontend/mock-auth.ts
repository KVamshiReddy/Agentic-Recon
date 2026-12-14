/**
 * A pretend sign-in server for `npm run dev`, so the sign-in screens can be
 * tried before the real backend has them. Never part of the built app.
 *
 * Switch it on with the MOCK_AUTH environment variable:
 *   PowerShell:  $env:MOCK_AUTH = "1"; npm run dev
 *   bash:        MOCK_AUTH=1 npm run dev
 *
 * It answers /api/auth/* itself, following frontend/AUTH.md, and refuses every
 * other /api call with 401 until someone signs in. Signed-in calls go through
 * to the real Spring Boot app as usual. The users are fake, and the backend
 * does not separate companies yet: both users see the same data.
 */
import type { IncomingMessage, ServerResponse } from 'node:http'
import type { Plugin } from 'vite'

interface MockUser {
  password: string
  user: {
    username: string
    displayName: string
    company: { code: string; name: string }
    roles: string[]
  }
}

const USERS: Record<string, MockUser> = {
  alice: {
    password: 'password',
    user: { username: 'alice', displayName: 'Alice Ng', company: { code: 'ACME', name: 'Acme Brokerage' }, roles: ['OPERATOR'] },
  },
  bob: {
    password: 'password',
    user: { username: 'bob', displayName: 'Bob Okafor', company: { code: 'ZENITH', name: 'Zenith Crypto' }, roles: ['ADMIN'] },
  },
}

const COOKIE = 'mock_session'

function signedInUser(req: IncomingMessage): MockUser | null {
  const cookies = (req.headers.cookie ?? '').split(';')
  for (const cookie of cookies) {
    const [name, value] = cookie.trim().split('=')
    if (name === COOKIE && value) {
      return USERS[value] ?? null
    }
  }
  return null
}

function send(res: ServerResponse, status: number, body?: unknown, headers: Record<string, string> = {}) {
  res.statusCode = status
  for (const [name, value] of Object.entries(headers)) {
    res.setHeader(name, value)
  }
  if (body === undefined) {
    res.end()
    return
  }
  res.setHeader('Content-Type', 'application/json')
  res.end(JSON.stringify(body))
}

function problem(status: number, detail: string) {
  return { type: 'about:blank', title: status === 401 ? 'Unauthorized' : 'Bad Request', status, detail }
}

function readBody(req: IncomingMessage): Promise<string> {
  return new Promise((resolve, reject) => {
    let data = ''
    req.on('data', (chunk) => (data += chunk))
    req.on('end', () => resolve(data))
    req.on('error', reject)
  })
}

export function mockAuth(): Plugin {
  return {
    name: 'mock-auth',
    apply: 'serve',
    configureServer(server) {
      if (process.env.MOCK_AUTH !== '1') return
      server.config.logger.info('  mock sign-in is ON: users alice / password and bob / password')

      server.middlewares.use(async (req, res, next) => {
        const path = (req.url ?? '').split('?')[0] ?? ''
        if (!path.startsWith('/api/')) {
          next()
          return
        }

        if (path === '/api/auth/me' && req.method === 'GET') {
          const signedIn = signedInUser(req)
          if (signedIn) send(res, 200, signedIn.user)
          else send(res, 401, problem(401, 'Not signed in'))
          return
        }

        if (path === '/api/auth/login' && req.method === 'POST') {
          let username = ''
          let password = ''
          try {
            const body = JSON.parse(await readBody(req)) as { username?: string; password?: string }
            username = body.username ?? ''
            password = body.password ?? ''
          } catch {
            send(res, 400, problem(400, 'Send {"username":"…","password":"…"}'))
            return
          }
          const account = USERS[username]
          if (!account || account.password !== password) {
            send(res, 401, problem(401, 'Wrong username or password'))
            return
          }
          send(res, 200, account.user, { 'Set-Cookie': `${COOKIE}=${username}; Path=/; HttpOnly; SameSite=Lax` })
          return
        }

        if (path === '/api/auth/logout' && req.method === 'POST') {
          send(res, 204, undefined, { 'Set-Cookie': `${COOKIE}=; Path=/; Max-Age=0` })
          return
        }

        if (!signedInUser(req)) {
          send(res, 401, problem(401, 'Sign in first'))
          return
        }
        next()
      })
    },
  }
}
