package com.project.quizmasterbackend.services;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class SitemapServiceTest {

    final SitemapService sitemap = new SitemapService(null, null, "https://quiz.example/");

    @Test
    void robotsAllowsPublicPagesBlocksPrivateAreasAndLinksTheSitemap() {
        String robots = sitemap.robots();
        assertThat(robots).contains("User-agent: *").contains("Allow: /\n").contains("Disallow: /api/").contains("Disallow: /admin")
                .contains("Disallow: /college").contains("Disallow: /manage").contains("Sitemap: https://quiz.example/sitemap.xml");
    }
}
