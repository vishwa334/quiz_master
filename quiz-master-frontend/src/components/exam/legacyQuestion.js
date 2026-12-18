/** A question of the old /api/question endpoint -> what the exam window shows. Answer values stay "option1".."option4" (what the server scores). */
export const toExamQuestion = (q) => ({
  id: q.quesId,
  content: q.content,
  image: q.image && /^(https?:)?\/|^data:image\//.test(q.image) ? q.image : null,
  marks: q.marks != null ? Number(q.marks) : null,
  options: [1, 2, 3, 4]
    .map((n) => ({ value: `option${n}`, text: q[`option${n}`] }))
    .filter((o) => o.text !== undefined && o.text !== null && String(o.text).trim() !== ""),
});
