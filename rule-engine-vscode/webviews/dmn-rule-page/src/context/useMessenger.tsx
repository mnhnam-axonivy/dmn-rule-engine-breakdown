import { createContext, type ReactNode, use } from 'react';
import type { Messenger } from 'vscode-messenger-webview';

const MessengerContext = createContext<Messenger | undefined>(undefined);

export const VscodeMessengerProvider = ({ messenger, children }: { messenger: Messenger; children: ReactNode }) => (
  <MessengerContext value={messenger}>{children}</MessengerContext>
);

export const useMessenger = () => {
  const messenger = use(MessengerContext);
  if (!messenger) {
    throw new Error('useMessenger must be used within a VscodeMessengerProvider');
  }
  return messenger;
};
