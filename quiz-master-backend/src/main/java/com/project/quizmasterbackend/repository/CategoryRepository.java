package com.project.quizmasterbackend.repository;

import com.project.quizmasterbackend.models.Category;
import com.project.quizmasterbackend.models.CategoryStatus;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Collection;
import java.util.List;

public interface CategoryRepository extends JpaRepository<Category, Long> {

    /** The whole tree in display order (one query; the tree has at most two levels). */
    @Query("select c from Category c where (:includeArchived = true or c.status = com.project.quizmasterbackend.models.CategoryStatus.ACTIVE) "
            + "order by c.sortOrder, c.title, c.catId")
    List<Category> findAllOrdered(@Param("includeArchived") boolean includeArchived);

    List<Category> findByParentId(Long parentId);

    /** Top-level subjects in the given status (legacy /api/category list). */
    @Query("select c from Category c where c.parentId is null and c.status = :status order by c.catId")
    List<Category> findTopLevel(@Param("status") CategoryStatus status);

    @Query("select c.catId from Category c where c.catId = :id or c.parentId = :id")
    List<Long> findIdWithChildren(@Param("id") Long id);

    boolean existsByParentId(Long parentId);

    @Query("select count(c) > 0 from Category c where c.parentId is null and c.slug = :slug and c.catId <> :exceptId")
    boolean topLevelSlugTaken(@Param("slug") String slug, @Param("exceptId") long exceptId);

    @Query("select count(c) > 0 from Category c where c.parentId = :parentId and c.slug = :slug and c.catId <> :exceptId")
    boolean childSlugTaken(@Param("parentId") long parentId, @Param("slug") String slug, @Param("exceptId") long exceptId);

    /** Slug taken among the siblings (same parent, or both top-level when parentId is null). */
    default boolean slugTaken(Long parentId, String slug, long exceptId) {
        return parentId == null ? topLevelSlugTaken(slug, exceptId) : childSlugTaken(parentId, slug, exceptId);
    }

    List<Category> findByCatIdIn(Collection<Long> ids);
}
