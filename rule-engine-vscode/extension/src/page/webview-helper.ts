import { randomBytes } from 'crypto';
import { render } from 'dom-serializer';
import { Element } from 'domhandler';
import fs from 'fs';
import { DomUtils, parseDocument } from 'htmlparser2';
import type { ExtensionContext, Webview } from 'vscode';
import { env, Uri } from 'vscode';
import { findRootEntry, findRootHtml, parseBuildManifest } from './build-manifest';

/** The root of a webview build in the extension: dist/webviews/<name>. */
export const webviewRoot = (context: ExtensionContext, webviewPath: string) =>
  Uri.joinPath(context.extensionUri, 'dist', 'webviews', webviewPath);

/**
 * The index.html of a webview build, found by its build.manifest.json: its script and style sheets as webview URIs,
 * and a content security policy that runs only the script of this nonce.
 */
export const createWebViewContent = (context: ExtensionContext, webview: Webview, webviewPath: string) => {
  const nonce = randomBytes(16).toString('hex');
  const rootPath = webviewRoot(context, webviewPath);
  const manifest = parseBuildManifest(rootPath);
  const rootEntry = findRootEntry(manifest);

  const htmlContent = fs.readFileSync(findRootHtml(rootPath, manifest).fsPath, 'utf-8');
  const htmlDoc = parseDocument(htmlContent, { xmlMode: true, decodeEntities: false });
  const head = DomUtils.getElementsByTagName('head', [htmlDoc])[0];
  const body = DomUtils.getElementsByTagName('body', [htmlDoc])[0];
  const html = DomUtils.getElementsByTagName('html', [htmlDoc])[0];
  if (!head || !body || !html) {
    throw new Error('Invalid HTML template, missing html, head or body element');
  }
  html.attribs.lang = env.language;

  DomUtils.appendChild(head, new Element('meta', { name: 'csp-nonce', content: nonce }));

  const templateScripts = Array.from(DomUtils.getElementsByTagName('script', htmlDoc));
  const templateStyleLinks = Array.from(DomUtils.getElementsByTagName('link', htmlDoc)).filter(link => link.attribs.rel === 'stylesheet');

  // the references of the build are replaced by webview URIs, otherwise the webview denies them
  templateScripts.forEach(DomUtils.removeElement);
  Array.from(DomUtils.getElementsByTagName('link', htmlDoc)).forEach(DomUtils.removeElement);

  const source = webview.cspSource;
  const csp = new Element('meta', {
    'http-equiv': 'Content-Security-Policy',
    content: `default-src 'none'; style-src ${source} 'unsafe-inline'; font-src ${source} data:; img-src ${source} data:; script-src 'nonce-${nonce}';`
  });
  DomUtils.appendChild(head, csp);

  const templateRootScript =
    templateScripts.find(script => script.attribs.src?.endsWith(rootEntry.chunk.file)) ??
    templateScripts.find(script => script.attribs.src);
  const indexScript = new Element('script', {
    ...(templateRootScript?.attribs ?? {}),
    src: webview.asWebviewUri(Uri.joinPath(rootPath, rootEntry.chunk.file)).toString(),
    nonce
  });
  DomUtils.appendChild(body, indexScript);

  for (const relativePath of rootEntry.chunk.css ?? []) {
    const templateStyleLink = templateStyleLinks.find(link => link.attribs.href?.endsWith(relativePath));
    const styleLink = new Element('link', {
      ...(templateStyleLink?.attribs ?? {}),
      href: webview.asWebviewUri(Uri.joinPath(rootPath, relativePath)).toString()
    });
    DomUtils.appendChild(head, styleLink);
  }
  return render(htmlDoc, { xmlMode: true, decodeEntities: false, selfClosingTags: false });
};
