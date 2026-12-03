import fs from 'fs';
import os from 'os';
import path from 'path';
import type { ExtensionContext, Webview } from 'vscode';
import { afterAll, expect, test, vi } from 'vitest';
import { createWebViewContent } from './webview-helper';

vi.mock('vscode', () => {
  const uri = (fsPath: string) => ({ fsPath });
  return {
    env: { language: 'de' },
    Uri: { joinPath: (base: { fsPath: string }, ...segments: string[]) => uri(path.join(base.fsPath, ...segments)) }
  };
});

// the index.html and build.manifest.json of vite, as it writes them into dist/webviews/<name>
const extension = fs.mkdtempSync(path.join(os.tmpdir(), 'webview-helper-'));
const root = path.join(extension, 'dist', 'webviews', 'page');
fs.mkdirSync(root, { recursive: true });
fs.writeFileSync(
  path.join(root, 'build.manifest.json'),
  JSON.stringify({
    'index.html': { file: 'assets/index-a1.js', src: 'index.html', isEntry: true, css: ['assets/index-b2.css'] }
  })
);
fs.writeFileSync(
  path.join(root, 'index.html'),
  `<!doctype html>
<html lang="en">
  <head>
    <meta charset="UTF-8" />
    <title>Page</title>
    <script type="module" crossorigin src="./assets/index-a1.js"></script>
    <link rel="stylesheet" crossorigin href="./assets/index-b2.css">
  </head>
  <body>
    <div id="root"></div>
  </body>
</html>`
);
afterAll(() => fs.rmSync(extension, { recursive: true, force: true }));

const context = { extensionUri: { fsPath: extension } } as unknown as ExtensionContext;
const webview = {
  cspSource: 'https://resource',
  asWebviewUri: (uri: { fsPath: string }) => `https://resource/${path.relative(extension, uri.fsPath).replaceAll('\\', '/')}`
} as unknown as Webview;

test('the script and the style sheet of the manifest, as webview URIs, and only the script of the nonce runs', () => {
  const html = createWebViewContent(context, webview, 'page');
  const nonce = html.match(/<meta name="csp-nonce" content="([0-9a-f]{32})"/)?.[1];
  expect(nonce).toBeDefined();
  expect(html).toContain('<html lang="de">');
  expect(html).toContain(`script-src 'nonce-${nonce}';`);
  expect(html).toContain(
    `<script type="module" crossorigin="" src="https://resource/dist/webviews/page/assets/index-a1.js" nonce="${nonce}"></script>`
  );
  expect(html).toContain('<link rel="stylesheet" crossorigin="" href="https://resource/dist/webviews/page/assets/index-b2.css"></link>');
  expect(html).toContain('<div id="root"></div>');
  expect(html).not.toContain('./assets/');
});
