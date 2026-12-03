import i18n from 'i18next';
import { initReactI18next } from 'react-i18next';
import enTranslation from './translation/dmn-rule-page/en.json';

export const initTranslation = () => {
  if (i18n.isInitializing || i18n.isInitialized) return;
  i18n.use(initReactI18next).init({
    debug: false,
    lng: 'en',
    supportedLngs: ['en'],
    fallbackLng: 'en',
    ns: ['dmn-rule-page'],
    defaultNS: 'dmn-rule-page',
    resources: {
      en: { 'dmn-rule-page': enTranslation }
    }
  });
};
