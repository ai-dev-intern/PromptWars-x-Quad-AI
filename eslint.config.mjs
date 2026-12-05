import { defineConfig } from 'eslint/config';
import js from '@eslint/js';
import ts from 'typescript-eslint';

export default defineConfig([
  { ignores: ['dist/', 'node_modules/'] },
  { files: ['backend/**/*.ts'], extends: [js.configs.recommended, ...ts.configs.recommended] },
]);
