package com.project.quizmasterbackend.repository;

import com.project.quizmasterbackend.models.Quiz;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.Repository;
import org.springframework.data.repository.query.Param;

import java.util.Collection;
import java.util.List;

/**
 * Read-only queries for the public pages. "Public" means one thing everywhere: PUBLISHED, PUBLIC, has a public link and the
 * owner organisation is ACTIVE ({@link #PUBLIC_QUIZ}). Anything else is invisible, exactly like a quiz that does not exist.
 */
public interface PublicQuizRepository extends Repository<Quiz, Long> {

    String PUBLIC_QUIZ = "q.status = com.project.quizmasterbackend.models.QuizStatus.PUBLISHED "
            + "and q.visibility = com.project.quizmasterbackend.models.QuizVisibility.PUBLIC "
            + "and q.publicSlug is not null "
            + "and exists (select 1 from Organisation o where o.id = q.ownerOrganisationId "
            + "and o.status = com.project.quizmasterbackend.models.OrganisationStatus.ACTIVE)";

    /** The given quizzes (with their category) that are public, in no particular order. */
    @Query("select q from Quiz q left join fetch q.category where q.quizId in :ids and " + PUBLIC_QUIZ)
    List<Quiz> publicByIds(@Param("ids") Collection<Long> ids);

    /** Pinned public quizzes in pin order. */
    @Query("select q from Quiz q left join fetch q.category where q.featuredRank is not null and " + PUBLIC_QUIZ
            + " order by q.featuredRank, q.quizId")
    List<Quiz> featured(Pageable page);

    /** The most recently published public quizzes. */
    @Query("select q from Quiz q left join fetch q.category where " + PUBLIC_QUIZ + " order by q.publishedAt desc, q.quizId desc")
    List<Quiz> latest(Pageable page);

    /** Sitemap: [quizId, publicSlug, updatedAt] of public quizzes below the cursor, highest id first. */
    @Query("select q.quizId, q.publicSlug, q.updatedAt from Quiz q where q.quizId < :cursor and " + PUBLIC_QUIZ + " order by q.quizId desc")
    List<Object[]> sitemapRows(@Param("cursor") long cursor, Pageable page);
}
