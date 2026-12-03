import { Button, Flex, Message, PanelMessage, Spinner } from '@axonivy/ui-components';
import { IvyIcons } from '@axonivy/ui-icons';
import { useState } from 'react';
import { useTranslation } from 'react-i18next';
import { usePage } from './context/usePage';
import { DataClassPicker } from './DataClassPicker';
import type { PageDataClass } from './protocol';

const Loading = () => (
  <Flex alignItems='center' justifyContent='center' className='h-screen'>
    <Spinner />
  </Flex>
);

const PageHeader = ({ model }: { model: string }) => {
  const { t } = useTranslation();
  return (
    <Flex direction='column' gap={1}>
      <h2 className='m-0 text-lg font-semibold'>{t('title', { model })}</h2>
      <span className='text-n700'>{t('intro')}</span>
    </Flex>
  );
};

const NoDataClasses = ({ model, onSkip }: { model: string; onSkip: () => void }) => {
  const { t } = useTranslation();
  return (
    <Flex direction='column' gap={4} className='max-w-3xl p-6'>
      <PageHeader model={model} />
      <Message variant='warning' message={t('noDataClasses')} />
      <Flex>
        <Button size='large' onClick={onSkip}>
          {t('skip')}
        </Button>
      </Flex>
    </Flex>
  );
};

const hasUsedField = (dataClass?: PageDataClass) => dataClass?.fields.some(field => field.used) ?? false;

export const DmnRulePage = () => {
  const { t } = useTranslation();
  const [input, setInput] = useState<string>();
  const [output, setOutput] = useState<string>();
  const { data, apply, skip } = usePage();

  if (data.isPending) {
    return <Loading />;
  }
  if (data.isError) {
    return <PanelMessage icon={IvyIcons.ErrorXMark} message={t('error', { error: data.error.message })} />;
  }
  const { model, dataClasses } = data.data;
  if (dataClasses.length === 0) {
    return <NoDataClasses model={model} onSkip={skip} />;
  }

  const inputClass = dataClasses.find(dataClass => dataClass.fullQualifiedName === input);
  const outputClass = dataClasses.find(dataClass => dataClass.fullQualifiedName === output);
  const create = () => {
    if (input && output) {
      apply.mutate({ input, output });
    }
  };

  return (
    <Flex direction='column' gap={4} className='max-w-3xl p-6'>
      <PageHeader model={model} />
      <DataClassPicker title={t('input')} help={t('inputHelp')} dataClasses={dataClasses} value={input} onChange={setInput} />
      <DataClassPicker title={t('output')} help={t('outputHelp')} dataClasses={dataClasses} value={output} onChange={setOutput} />
      {apply.isError && <Message variant='error' message={apply.error.message} />}
      <Flex gap={2}>
        <Button
          variant='primary'
          size='large'
          disabled={apply.isPending || !hasUsedField(inputClass) || !hasUsedField(outputClass)}
          icon={apply.isPending ? IvyIcons.Spinner : IvyIcons.Plus}
          spin={apply.isPending}
          onClick={create}
        >
          {t('create')}
        </Button>
        <Button size='large' onClick={skip}>
          {t('skip')}
        </Button>
      </Flex>
    </Flex>
  );
};
