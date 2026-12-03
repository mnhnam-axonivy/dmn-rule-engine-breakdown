import { expect, test } from 'vitest';
import { isRuleName } from './rule-name';

test('isRuleName: words separated by single dots or dashes', () => {
  expect(['member-discount', 'pricing', 'invoice.discount_2'].every(isRuleName)).toBe(true);
  expect(['', 'member discount', 'member--discount', '-pricing', 'pricing.', 'prïcing'].some(isRuleName)).toBe(false);
});
