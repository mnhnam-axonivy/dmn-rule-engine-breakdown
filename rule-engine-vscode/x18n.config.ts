import { defineConfig } from '@x18n/cli';

export default defineConfig({
  sourceLocale: 'en',
  resources: [
    { pattern: 'extension/l10n/bundle.l10n.{locale}.{ext}' },
    { pattern: 'extension/l10n/bundle.l10n.{ext}' },
    { pattern: 'extension/package.nls.{locale}.{ext}' },
    { pattern: 'extension/package.nls.{ext}' },
    { pattern: 'webviews/dmn-rule-page/src/translation/dmn-rule-page/{locale}.json' }
  ]
});
