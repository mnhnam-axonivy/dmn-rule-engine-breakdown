import { BasicCombobox, cn, Flex, Label, Message, type BasicComboboxItem } from '@axonivy/ui-components';
import { useMemo } from 'react';
import { useTranslation } from 'react-i18next';
import type { PageDataClass } from './protocol';

const MAX_RESULTS = 50;

type DataClassItem = BasicComboboxItem & { dataClass: PageDataClass };

const dataClassItem = (dataClass: PageDataClass): DataClassItem => ({
  value: dataClass.fullQualifiedName,
  label: dataClass.name,
  dataClass
});

const matchesQuery = ({ dataClass }: DataClassItem, query: string) => {
  const text = `${dataClass.name} ${dataClass.namespace}`.toLowerCase();
  return query
    .toLowerCase()
    .split(' ')
    .every(word => text.includes(word));
};

type DataClassPickerProps = {
  title: string;
  help: string;
  dataClasses: PageDataClass[];
  /** the full qualified name of the chosen data class */
  value?: string;
  onChange: (value?: string) => void;
};

export const DataClassPicker = ({ title, help, dataClasses, value, onChange }: DataClassPickerProps) => {
  const { t } = useTranslation();
  const items = useMemo(() => dataClasses.map(dataClassItem), [dataClasses]);
  const chosen = items.find(item => item.value === value) ?? null;
  return (
    <Flex direction='column' gap={2}>
      <Flex direction='column' gap={1}>
        <Label>{title}</Label>
        <span className='text-xs text-n700'>{help}</span>
      </Flex>
      <BasicCombobox<DataClassItem>
        items={items}
        value={chosen}
        onValueChange={item => onChange(item?.value)}
        filter={matchesQuery}
        limit={MAX_RESULTS}
        autoHighlight
        placeholder={t('searchPlaceholder')}
        emptyLabel={t('noDataClassFound')}
        itemRenderer={({ dataClass }) => (
          <Flex alignItems='center' gap={2} className='w-full min-w-0'>
            <span className='truncate'>{dataClass.name}</span>
            <span className='ml-auto truncate text-n700'>{dataClass.namespace}</span>
          </Flex>
        )}
      />
      {chosen && <Fields dataClass={chosen.dataClass} />}
    </Flex>
  );
};

/** The fields that become columns of the decision table; a field of another type is left out. */
const Fields = ({ dataClass }: { dataClass: PageDataClass }) => {
  const { t } = useTranslation();
  if (!dataClass.fields.some(field => field.used)) {
    return <Message variant='warning' message={t('noSupportedField', { dataClass: dataClass.name })} />;
  }
  return (
    <ul className='m-0 flex list-none flex-col gap-1 p-0 text-xs'>
      {dataClass.fields.map(field => (
        <li key={field.name} className={cn('flex gap-2', !field.used && 'opacity-50')}>
          <span>{field.name}</span>
          <span className='text-n700'>{field.type}</span>
          {!field.used && <span className='text-n700'>{t('leftOut')}</span>}
        </li>
      ))}
    </ul>
  );
};
