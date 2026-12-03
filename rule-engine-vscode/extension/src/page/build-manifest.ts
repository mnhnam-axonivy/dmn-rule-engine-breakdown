import fs from 'fs';
import { Uri } from 'vscode';

// from https://github.com/vitejs/vite/blob/main/packages/vite/src/node/plugins/manifest.ts
export type ViteManifest = Record<string, ViteManifestChunk>;

export interface ViteManifestChunk {
  src?: string;
  file: string;
  css?: string[];
  assets?: string[];
  isEntry?: boolean;
  name?: string;
  isDynamicEntry?: boolean;
  imports?: string[];
  dynamicImports?: string[];
}

export interface ViteManifestEntry {
  source: string;
  chunk: ViteManifestChunk;
}

export const parseBuildManifest = (root: Uri): ViteManifest => {
  const manifest = Uri.joinPath(root, 'build.manifest.json').fsPath;
  return JSON.parse(fs.readFileSync(manifest, 'utf8'));
};

export const findRootEntry = (manifest: ViteManifest): ViteManifestEntry => {
  const entry = Object.entries(manifest).find(entry => entry[1].isEntry);
  if (!entry) {
    throw new Error('Could not find root entry');
  }
  return { source: entry[0], chunk: entry[1] };
};

export const findRootHtml = (root: Uri, manifest: ViteManifest): Uri => {
  const rootEntry = findRootEntry(manifest);
  return Uri.joinPath(root, rootEntry.chunk.src ?? rootEntry.source);
};
