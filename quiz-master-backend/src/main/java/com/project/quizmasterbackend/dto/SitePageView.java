package com.project.quizmasterbackend.dto;

import java.util.List;

/** Admin view of a page: every section in display order. */
public record SitePageView(String page, List<SiteSectionView> sections) {
}
