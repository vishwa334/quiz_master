-- Quiz Master schema v9: accurate copy for the public "become a creator" page (workload 20261218-0008, piece 5e).
-- Creators now exist (profile and public link); publishing quizzes arrives with the quiz builder.
-- Updates the section ONLY while it is still the V6 seed: published_version = 2, draft = published and the
-- old "later release" intro, so anything an administrator has edited or published is left alone.
-- Content is plain ASCII. Never edit this file after it has been applied.

WITH new_content (page, section, json) AS (VALUES
('become_creator', 'main', $j$ {"visible":true,"title":"Become a creator","intro":"Creators are independent educators, coaches and subject experts. Create your free creator profile today and get a public link to share with your learners. Publishing your own quizzes arrives with the quiz builder, which is coming soon.","image":"","benefits":[{"title":"Create your profile","text":"Set up a free creator profile with your name, photo and a short introduction."},{"title":"Get a public link","text":"Share one page with your learners, wherever you teach."},{"title":"Publish quizzes soon","text":"Publishing quizzes arrives with the quiz builder. Your profile and link are ready when it does."}],"ctaLabel":"Create your creator profile","ctaLink":"/register","comingSoonNote":"Publishing quizzes is coming with the quiz builder. Create your profile now and your public link works straight away."}$j$)
),
upd AS (
    UPDATE site_content sc
       SET draft_json = n.json, published_json = n.json,
           published_version = sc.published_version + 1, published_at = now(), updated_at = now()
      FROM new_content n
     WHERE sc.page = n.page AND sc.section = n.section
       AND sc.published_version = 2 AND sc.draft_json = sc.published_json
       AND sc.published_json LIKE '%will arrive in a later release%'
    RETURNING sc.id, sc.published_version, sc.published_json
)
INSERT INTO site_content_history (site_content_id, version, content_json, published_at)
SELECT id, published_version, published_json, now() FROM upd;
