package com.project.quizmasterbackend.services;

import com.project.quizmasterbackend.dto.QuestionView;
import com.project.quizmasterbackend.dto.QuizView;
import com.project.quizmasterbackend.models.Category;
import com.project.quizmasterbackend.models.Organisation;
import com.project.quizmasterbackend.models.Question;
import com.project.quizmasterbackend.models.Quiz;
import com.project.quizmasterbackend.models.QuizStatus;
import com.project.quizmasterbackend.models.User;
import com.project.quizmasterbackend.repository.CategoryRepository;
import com.project.quizmasterbackend.repository.OrganisationRepository;
import com.project.quizmasterbackend.repository.QuizQuestionRepository;
import com.project.quizmasterbackend.repository.UserRepository;
import com.project.quizmasterbackend.support.CreatorSlugs;
import com.project.quizmasterbackend.tenant.QuizActor;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * Builds the staff views of quizzes and questions for a whole page at once: author names, owners, categories, question
 * counts and usage come from one batched query each (never one per row). Call it inside a transaction (options load lazily in batches).
 */
@Component
public class CatalogViews {

    private final UserRepository users;
    private final OrganisationRepository organisations;
    private final CategoryRepository categories;
    private final QuizQuestionRepository links;
    private final String publicBaseUrl;

    public CatalogViews(UserRepository users, OrganisationRepository organisations, CategoryRepository categories,
                        QuizQuestionRepository links,
                        @org.springframework.beans.factory.annotation.Value("${app.public-base-url:http://localhost:3000}") String publicBaseUrl) {
        this.publicBaseUrl = publicBaseUrl.replaceAll("/+$", "");
        this.users = users;
        this.organisations = organisations;
        this.categories = categories;
        this.links = links;
    }

    public static String displayName(User u) {
        String full = ((u.getFirstName() == null ? "" : u.getFirstName()) + " " + (u.getLastName() == null ? "" : u.getLastName())).trim();
        return full.isEmpty() ? u.getUsername() : full;
    }

    public Map<Long, String> userNames(Collection<Long> ids) {
        Set<Long> wanted = ids.stream().filter(Objects::nonNull).collect(Collectors.toSet());
        if (wanted.isEmpty()) return java.util.Collections.emptyMap();
        return users.findAllById(wanted).stream().collect(Collectors.toMap(User::getUserId, CatalogViews::displayName));
    }

    // ---------------------------------------------------------------- questions

    public List<QuestionView> questions(List<Question> list, QuizActor actor) {
        if (list.isEmpty()) return List.of();
        List<Long> ids = list.stream().map(Question::getQuesId).toList();
        Map<Long, String> names = userNames(list.stream().map(Question::getCreatedBy).toList());
        Map<Long, String> categoryTitles = categoryTitles(list.stream().map(Question::getCategoryId).toList());
        Map<Long, long[]> usage = new HashMap<>();
        for (Object[] row : links.usageOf(ids)) usage.put((Long) row[0], new long[]{(Long) row[1], ((Number) row[2]).longValue()});
        return list.stream().map(q -> {
            long[] u = usage.getOrDefault(q.getQuesId(), new long[]{0, 0});
            return new QuestionView(q.getQuesId(), q.getType(), q.getContent(), q.getMarks(), q.getNegativeMarks(),
                    q.getExplanation(), q.getImageKey(), q.getCategoryId(), categoryTitles.get(q.getCategoryId()), q.getStatus(),
                    q.getOptions().stream().sorted(java.util.Comparator.comparingInt(com.project.quizmasterbackend.models.QuestionOption::getPosition)).map(o -> new QuestionView.OptionView(o.getPosition(), o.getText(), o.isCorrect())).toList(),
                    q.getAcceptedAnswers().stream().map(a -> new QuestionView.AcceptedAnswerView(a.getAnswer(), a.isCaseSensitive())).toList(),
                    q.getCreatedBy(), names.get(q.getCreatedBy()), q.getOwnerOrganisationId(), q.getCreatedAt(), q.getUpdatedAt(),
                    actor != null && actor.organisationId() == q.getOwnerOrganisationId() && actor.canEdit(q.getCreatedBy())
                            && q.getStatus() == com.project.quizmasterbackend.models.QuestionStatus.ACTIVE && u[1] == 0,
                    (int) u[0], u[1] > 0);
        }).toList();
    }

    public QuestionView question(Question q, QuizActor actor) {
        return questions(List.of(q), actor).get(0);
    }

    // ---------------------------------------------------------------- quizzes

    public List<QuizView> quizzes(List<Quiz> list, QuizActor actor) {
        if (list.isEmpty()) return List.of();
        List<Long> ids = list.stream().map(Quiz::getQuizId).toList();
        Map<Long, Object[]> stats = new HashMap<>();
        for (Object[] row : links.statsOf(ids)) stats.put((Long) row[0], row);
        Map<Long, String> authors = userNames(list.stream().map(Quiz::getCreatedBy).toList());
        Map<Long, Organisation> owners = organisations.findAllById(
                list.stream().map(Quiz::getOwnerOrganisationId).collect(Collectors.toSet())).stream()
                .collect(Collectors.toMap(Organisation::getId, o -> o));
        java.time.LocalDate today = java.time.LocalDate.now(java.time.ZoneOffset.UTC);
        return list.stream().map(q -> {
            Object[] s = stats.get(q.getQuizId());
            Organisation owner = owners.get(q.getOwnerOrganisationId());
            Category c = q.getCategory();
            java.time.LocalDate nextChange = CreatorSlugs.nextChangeDate(q.getPublicSlugChangedAt());
            return new QuizView(q.getQuizId(), q.getTitle(), q.getSlug(), q.getDescription(), q.getInstructions(), q.getStatus(),
                    q.getVisibility(), q.getDifficulty(), c == null ? null : c.getCatId(), c == null ? null : c.getTitle(),
                    q.getOwnerOrganisationId(), owner == null ? null : owner.getName(), owner == null ? null : owner.getType(),
                    q.getCreatedBy(), authors.get(q.getCreatedBy()), q.getDurationMinutes(), q.getStartsAt(), q.getEndsAt(),
                    q.getMaxAttempts(), q.getPassMarks(), q.isNegativeMarking(), q.isShuffleQuestions(), q.isShuffleOptions(),
                    q.getPricePaise(), q.getCurrency(), q.getPublishedAt(), q.getCreatedAt(), q.getUpdatedAt(), q.getVersion(),
                    s == null ? 0 : ((Long) s[1]).intValue(), s == null ? BigDecimal.ZERO : (BigDecimal) s[2],
                    actor != null && actor.organisationId() == q.getOwnerOrganisationId() && actor.canEdit(q.getCreatedBy())
                            && q.getStatus() != QuizStatus.ARCHIVED,
                    q.getPublicSlug(), q.getPublicSlug() == null ? null : publicBaseUrl + "/quiz/" + q.getPublicSlug(),
                    CreatorSlugs.canChange(q.getPublicSlugChangedAt(), today),
                    nextChange == null || CreatorSlugs.canChange(q.getPublicSlugChangedAt(), today) ? null : nextChange.toString(),
                    q.getFeaturedRank(), q.isHoldResults(), q.isShowGrades(), q.getReviewMode());
        }).toList();
    }

    public QuizView quiz(Quiz q, QuizActor actor) {
        return quizzes(List.of(q), actor).get(0);
    }

    // ---------------------------------------------------------------- helpers

    private Map<Long, String> categoryTitles(Collection<Long> ids) {
        Set<Long> wanted = new HashSet<>(ids);
        wanted.remove(null);
        if (wanted.isEmpty()) return java.util.Collections.emptyMap();
        return categories.findByCatIdIn(wanted).stream().collect(Collectors.toMap(Category::getCatId, Category::getTitle));
    }
}
