import { defineConfig } from '@playwright/test'

/**
 * A real browser against the real app: the built jar on an in-memory database,
 * on ports of its own, with a stand-in for Slack and the AI off. Build the jar first:
 *   mvnw package, then npm run e2e
 */
const PORT = 18090

export default defineConfig({
  testDir: 'e2e',
  timeout: 60_000,
  use: {
    baseURL: `http://127.0.0.1:${PORT}`,
    // On your computer, the Chrome that is installed. In CI, Playwright's own Chromium.
    channel: process.env.CI ? undefined : 'chrome',
    screenshot: 'only-on-failure',
  },
  webServer: {
    command: 'java -jar ../target/agentic-recon-0.0.1-SNAPSHOT.jar --spring.profiles.active=h2',
    url: `http://127.0.0.1:${PORT}/`,
    timeout: 120_000,
    reuseExistingServer: false,
    env: {
      ENV_FILE: 'none.env',
      SPRING_DATASOURCE_URL:
        'jdbc:h2:mem:e2e;MODE=PostgreSQL;DATABASE_TO_LOWER=TRUE;DEFAULT_NULL_ORDERING=HIGH;DB_CLOSE_DELAY=-1',
      SERVER_PORT: String(PORT),
      MANAGEMENT_PORT: String(PORT + 1),
      ADMIN_USERNAME: 'admin',
      ADMIN_PASSWORD: 'browser-test-password',
      AI_CHAT_MODEL: 'none',
      // Not a real key: only for this throwaway database.
      SECRETS_KEY: `${'A'.repeat(43)}=`,
      // e2e/connections.spec.ts stands in for Slack here.
      APP_SLACK_BASEURL: 'http://127.0.0.1:18092',
      KAFKA_ENABLED: 'false',
    },
  },
})
