import questionsServices from "../services/questionsServices";
import * as apiClient from "../services/apiClient";

jest.mock("../services/apiClient");

describe("questionsServices (now on the shared apiClient)", () => {
  let errorSpy;
  beforeEach(() => {
    jest.resetAllMocks();
    errorSpy = jest.spyOn(console, "error").mockImplementation(() => {});
  });
  afterEach(() => errorSpy.mockRestore());

  test("delete: same URL, success value", async () => {
    apiClient.del.mockResolvedValue("");
    await expect(questionsServices.deleteQuestion(12)).resolves.toEqual({ isDeleted: true, error: null });
    expect(apiClient.del).toHaveBeenCalledWith("/api/question/12");
  });
  test("delete failure becomes a value with the status text, as before", async () => {
    apiClient.del.mockRejectedValue({ response: { statusText: "Forbidden" } });
    await expect(questionsServices.deleteQuestion(12)).resolves.toEqual({ isDeleted: false, error: "Forbidden" });
  });
  test("fetch by quiz keeps /api/question/?quizId=", async () => {
    apiClient.get.mockResolvedValue([{ quesId: 1 }]);
    await expect(questionsServices.fetchQuestionsByQuiz(5)).resolves.toEqual([{ quesId: 1 }]);
    expect(apiClient.get).toHaveBeenCalledWith("/api/question/", { quizId: 5 });
    apiClient.get.mockRejectedValue({ response: { statusText: "Not Found" } });
    await expect(questionsServices.fetchQuestionsByQuiz(5)).resolves.toBe("Not Found");
  });
  test("add and update keep their result shapes", async () => {
    apiClient.post.mockResolvedValue({ quesId: 9 });
    await expect(questionsServices.addQuestion({ content: "q" })).resolves.toEqual({ data: { quesId: 9 }, isAdded: true, error: null });
    expect(apiClient.post).toHaveBeenCalledWith("/api/question/", { content: "q" });
    apiClient.put.mockResolvedValue({ quesId: 9 });
    await expect(questionsServices.updateQuestion({ quesId: 9, content: "q" })).resolves.toEqual({ data: { quesId: 9 }, isUpdated: true, error: null });
    expect(apiClient.put).toHaveBeenCalledWith("/api/question/9", { quesId: 9, content: "q" });
    apiClient.post.mockRejectedValue({ response: { statusText: "Bad Request" } });
    await expect(questionsServices.addQuestion({})).resolves.toEqual({ data: null, isAdded: false, error: "Bad Request" });
  });
});
