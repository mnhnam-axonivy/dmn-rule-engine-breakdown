import tailwindcss from '@tailwindcss/vite';
import react from '@vitejs/plugin-react';
import { defineConfig } from 'vite';

// the extension finds the files of index.html by build.manifest.json, see extension/src/page/webview-helper.ts
export default defineConfig({
  plugins: [tailwindcss(), react()],
  base: './',
  build: {
    manifest: 'build.manifest.json',
    outDir: '../../extension/dist/webviews/dmn-rule-page',
    chunkSizeWarningLimit: 5000
  }
});
