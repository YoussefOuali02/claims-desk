import { defineConfig, devices } from '@playwright/test';
import { existsSync } from 'node:fs';

// Use the same demo password as the running stack.
if (existsSync('../.env')) {
  process.loadEnvFile('../.env');
}

export default defineConfig({
  testDir: '.',
  use: { baseURL: 'http://localhost:4200', trace: 'retain-on-failure', ...devices['Desktop Chrome'] },
  reporter: [['list']],
});
