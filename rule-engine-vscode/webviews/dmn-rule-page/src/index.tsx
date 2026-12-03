import { ThemeProvider } from '@axonivy/ui-components';
import { QueryClient, QueryClientProvider } from '@tanstack/react-query';
import { StrictMode } from 'react';
import { createRoot } from 'react-dom/client';
import { Messenger, type VsCodeApi } from 'vscode-messenger-webview';
import { VscodeMessengerProvider } from './context/useMessenger';
import { DmnRulePage } from './DmnRulePage';
import { initTranslation } from './i18n';
import './vscode-colors.css';
import './index.css';

declare function acquireVsCodeApi(): VsCodeApi;

const messenger = new Messenger(acquireVsCodeApi());
messenger.start();

const rootElement = document.getElementById('root');
if (!rootElement) {
  throw new Error('Root element not found');
}
initTranslation();
createRoot(rootElement).render(
  <StrictMode>
    <ThemeProvider disabled={true}>
      <VscodeMessengerProvider messenger={messenger}>
        <QueryClientProvider client={new QueryClient()}>
          <DmnRulePage />
        </QueryClientProvider>
      </VscodeMessengerProvider>
    </ThemeProvider>
  </StrictMode>
);
