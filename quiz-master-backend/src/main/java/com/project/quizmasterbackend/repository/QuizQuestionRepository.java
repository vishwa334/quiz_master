package com.project.quizmasterbackend.repository;

import com.project.quizmasterbackend.models.QuizQuestion;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Collection;
import java.util.List;

public interface QuizQuestionRepository extends JpaRepository<QuizQuestion, Long> {

    List<QuizQuestion> findByQuizIdOrderByPositionAscQuestionIdAsc(Long quizId);

    List<QuizQuestion> findByQuizIdInOrderByQuizIdAscPositionAscQuestionIdAsc(Collection<Long> quizIds);

    List<QuizQuestion> findByQuestionIdIn(Collection<Long> questionIds);

    /** Per quiz: [quizId, number of links, total marks] counting every linked question (management view). */
    @Query("select qq.quizId, count(qq), coalesce(sum(coalesce(qq.marksOverride, q.marks)), 0) "
            + "from QuizQuestion qq join Question q on q.quesId = qq.questionId where qq.quizId in :ids group by qq.quizId")
    List<Object[]> statsOf(@Param("ids") Collection<Long> ids);

    /** Same, counting only ACTIVE questions (legacy numOfQuestions: an archived question is not shown to students). */
    @Query("select qq.quizId, count(qq), coalesce(sum(coalesce(qq.marksOverride, q.marks)), 0) "
            + "from QuizQuestion qq join Question q on q.quesId = qq.questionId "
            + "where qq.quizId in :ids and q.status = com.project.quizmasterbackend.models.QuestionStatus.ACTIVE group by qq.quizId")
    List<Object[]> activeStatsOf(@Param("ids") Collection<Long> ids);

    /** Per question: [questionId, number of quizzes, number of PUBLISHED quizzes]. */
    @Query("select qq.questionId, count(qq), coalesce(sum(case when z.status = com.project.quizmasterbackend.models.QuizStatus.PUBLISHED then 1 else 0 end), 0) "
            + "from QuizQuestion qq join Quiz z on z.quizId = qq.quizId where qq.questionId in :ids group by qq.questionId")
    List<Object[]> usageOf(@Param("ids") Collection<Long> ids);

    @Query("select count(qq) > 0 from QuizQuestion qq join Quiz z on z.quizId = qq.quizId "
            + "where qq.questionId = :questionId and z.status = com.project.quizmasterbackend.models.QuizStatus.PUBLISHED")
    boolean usedInPublishedQuiz(@Param("questionId") long questionId);

    /**
     * The quizzes among the given ones that the old exam page cannot show: an ACTIVE question that is not single-answer
     * (multiple choice, short answer, descriptive) or has an option beyond the fourth slot.
     */
    @Query("select distinct qq.quizId from QuizQuestion qq join Question q on q.quesId = qq.questionId "
            + "where qq.quizId in :ids and q.status = com.project.quizmasterbackend.models.QuestionStatus.ACTIVE and ("
            + "q.type not in (com.project.quizmasterbackend.models.QuestionType.SINGLE_CHOICE, com.project.quizmasterbackend.models.QuestionType.TRUE_FALSE) "
            + "or exists (select 1 from QuestionOption o where o.question = q and o.position > 4))")
    List<Long> quizIdsNeedingEngine(@Param("ids") Collection<Long> ids);

    @Query("select coalesce(max(qq.position), 0) from QuizQuestion qq where qq.quizId = :quizId")
    int maxPosition(@Param("quizId") long quizId);

    /** Questions linked only to this quiz (legacy quiz delete used to cascade to them). */
    @Query("select qq.questionId from QuizQuestion qq where qq.quizId = :quizId and not exists "
            + "(select 1 from QuizQuestion o where o.questionId = qq.questionId and o.quizId <> :quizId)")
    List<Long> questionIdsOnlyIn(@Param("quizId") long quizId);

    @Modifying
    @Query("delete from QuizQuestion qq where qq.questionId = :questionId")
    int deleteByQuestionId(@Param("questionId") long questionId);
}
