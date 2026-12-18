package com.project.quizmasterbackend.services.implementation;

import com.project.quizmasterbackend.exceptions.NotFoundException;
import com.project.quizmasterbackend.models.Question;
import com.project.quizmasterbackend.models.Quiz;
import com.project.quizmasterbackend.repository.QuestionRepository;
import com.project.quizmasterbackend.repository.QuizRepository;
import com.project.quizmasterbackend.services.QuestionService;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

@Service
@Transactional
public class QuestionServiceImpl implements QuestionService {

    private final QuestionRepository questionRepository;
    private final QuizRepository quizRepository;

    public QuestionServiceImpl(QuestionRepository questionRepository, QuizRepository quizRepository) {
        this.questionRepository = questionRepository;
        this.quizRepository = quizRepository;
    }

    private Quiz resolveQuiz(Quiz ref) {
        if (ref == null || ref.getQuizId() == null) {
            throw new IllegalArgumentException("quiz.quizId is required");
        }
        return quizRepository.findById(ref.getQuizId()).orElseThrow(() -> new NotFoundException("Quiz", ref.getQuizId()));
    }

    @Override
    public Question addQuestion(Question question) {
        question.setQuesId(null);
        question.setQuiz(resolveQuiz(question.getQuiz()));
        return questionRepository.save(question);
    }

    @Override
    @Transactional(readOnly = true)
    public List<Question> getQuestions() {
        return questionRepository.findAll();
    }

    @Override
    @Transactional(readOnly = true)
    public Question getQuestion(Long quesId) {
        return questionRepository.findById(quesId).orElseThrow(() -> new NotFoundException("Question", quesId));
    }

    @Override
    public Question updateQuestion(Long quesId, Question changes) {
        Question existing = getQuestion(quesId);
        existing.setContent(changes.getContent());
        existing.setImage(changes.getImage());
        existing.setOption1(changes.getOption1());
        existing.setOption2(changes.getOption2());
        existing.setOption3(changes.getOption3());
        existing.setOption4(changes.getOption4());
        existing.setAnswer(changes.getAnswer());
        if (changes.getQuiz() != null && changes.getQuiz().getQuizId() != null) {
            existing.setQuiz(resolveQuiz(changes.getQuiz()));
        }
        return questionRepository.save(existing);
    }

    @Override
    public void deleteQuestion(Long questionId) {
        Question question = getQuestion(questionId);
        // Detach from the quiz's cascading collection first; otherwise Hibernate silently cancels the delete.
        if (question.getQuiz() != null) {
            question.getQuiz().getQuestions().remove(question);
        }
        questionRepository.delete(question);
    }

    @Override
    @Transactional(readOnly = true)
    public List<Question> getQuestionsByQuiz(Quiz quiz) {
        return questionRepository.findByQuiz(quiz);
    }
}
