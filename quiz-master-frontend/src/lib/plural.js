/** "1 question", "3 questions", "0 marks". Pass `plural` for irregular nouns. */
export const plural = (count, singular, pluralForm) => {
  const n = Number(count) || 0;
  return `${n} ${n === 1 ? singular : pluralForm || `${singular}s`}`;
};
