import { useMutation, useQuery } from '@tanstack/react-query';
import { HOST_EXTENSION } from 'vscode-messenger-common';
import { ApplyRequest, PageDataRequest, type Selection, SkipNotification } from '../protocol';
import { useMessenger } from './useMessenger';

export const usePage = () => {
  const messenger = useMessenger();
  const data = useQuery({
    queryKey: ['dmn-rule-page', 'data'],
    queryFn: () => messenger.sendRequest(PageDataRequest, HOST_EXTENSION)
  });
  const apply = useMutation({
    mutationFn: async (selection: Selection) => {
      const result = await messenger.sendRequest(ApplyRequest, HOST_EXTENSION, selection);
      if (result.error) {
        throw new Error(result.error);
      }
    }
  });
  const skip = () => messenger.sendNotification(SkipNotification, HOST_EXTENSION);
  return { data, apply, skip };
};
