-- Quiz Master schema v3: admin-editable public site content and the media library.
-- Phase 3 addendum (workload 20261218-0005). Never edit this file after it has been applied.

CREATE TABLE site_content (
    id                BIGSERIAL    PRIMARY KEY,
    page              VARCHAR(40)  NOT NULL,
    section           VARCHAR(40)  NOT NULL,
    draft_json        TEXT         NOT NULL,
    published_json    TEXT,
    published_version INT          NOT NULL DEFAULT 0,
    updated_at        TIMESTAMPTZ  NOT NULL DEFAULT now(),
    updated_by        BIGINT REFERENCES users (user_id),
    published_at      TIMESTAMPTZ,
    published_by      BIGINT REFERENCES users (user_id),
    CONSTRAINT uq_site_content UNIQUE (page, section)
);

-- Every publish is kept; a rollback copies a version back into the draft and publishes it again.
CREATE TABLE site_content_history (
    id              BIGSERIAL   PRIMARY KEY,
    site_content_id BIGINT      NOT NULL REFERENCES site_content (id),
    version         INT         NOT NULL,
    content_json    TEXT        NOT NULL,
    published_at    TIMESTAMPTZ NOT NULL DEFAULT now(),
    published_by    BIGINT REFERENCES users (user_id),
    CONSTRAINT uq_site_content_history UNIQUE (site_content_id, version)
);

CREATE TABLE media_asset (
    id            BIGSERIAL    PRIMARY KEY,
    storage_key   VARCHAR(200) NOT NULL UNIQUE,
    original_name VARCHAR(255),
    content_type  VARCHAR(50)  NOT NULL,
    size_bytes    BIGINT       NOT NULL,
    width         INT,
    height        INT,
    uploaded_by   BIGINT REFERENCES users (user_id),
    uploaded_at   TIMESTAMPTZ  NOT NULL DEFAULT now()
);

-- Default content: published (version 1) so the public site works before any edit. JSON is kept in dollar-quoted
-- strings; non-ASCII characters are written as \uXXXX escapes. No prices, no testimonials, no statistics.
WITH seed (page, section, json) AS (VALUES
('home', 'hero', $j$ {"visible":true,"headline":"Run exams and quizzes your college can trust","subheadline":"Quiz Master helps colleges, teachers and creators build question banks, run assessments and see results instantly. Students get one simple place to practise and take their tests.","image":"","ctas":[{"label":"Register your college","link":"/college-registration"},{"label":"Become a creator","link":"/become-a-creator"},{"label":"Explore quizzes","link":"/explore"}]}$j$),
('home', 'audiences', $j$ {"visible":true,"title":"Built for everyone in the classroom","subtitle":"Whether you run a college, teach a class or study for an exam, Quiz Master gives you a place of your own.","items":[{"title":"Colleges","text":"Register your college, organise departments and approve your teachers and students in one place.","image":"","linkLabel":"Register your college","link":"/college-registration"},{"title":"Teachers","text":"Prepare questions and quizzes for your departments and review how your students are doing.","image":"","linkLabel":"Create an account","link":"/register"},{"title":"Students","text":"Join your college with a department code, take your quizzes and see your results straight away.","image":"","linkLabel":"Create an account","link":"/register"},{"title":"Creators","text":"Independent educators and coaches will be able to publish their own quizzes. Creator tools are coming soon.","image":"","linkLabel":"Learn more","link":"/become-a-creator"}]}$j$),
('home', 'how_it_works', $j$ {"visible":true,"title":"How it works","subtitle":"Three simple steps from sign-up to results.","steps":[{"title":"Register or join","text":"A college applies and is approved by our team. Teachers and students join their college with a department code."},{"title":"Prepare and take quizzes","text":"Teachers prepare questions and quizzes for their departments. Students attempt them when they are ready."},{"title":"See results instantly","text":"Scores are calculated as soon as a quiz is submitted, so students and teachers do not have to wait."}]}$j$),
('home', 'features', $j$ {"visible":true,"title":"What you get","subtitle":"We are in early access. Features that are still being built are marked as coming soon.","items":[{"title":"Secure access","text":"Every person signs in with their own account and sees only what their role allows. Each college's data is kept separate.","comingSoon":false},{"title":"Instant results","text":"Quiz scores are worked out the moment a quiz is submitted.","comingSoon":false},{"title":"College workspaces","text":"Departments, teachers and students managed by the college's own administrators.","comingSoon":false},{"title":"Performance analytics","text":"Department and student level reports to understand how learners are doing.","comingSoon":true},{"title":"Learning management","text":"Courses, notes and study material alongside your quizzes.","comingSoon":true}]}$j$),
('home', 'cta', $j$ {"visible":true,"headline":"Ready to bring your college on board?","text":"Tell us about your college. Every application is reviewed by our team before the college is activated.","buttonLabel":"Register your college","buttonLink":"/college-registration"}$j$),
('home', 'footer', $j$ {"visible":true,"tagline":"Quiz Master: quizzes, exams and learning for colleges and creators in India.","copyright":"Quiz Master. All rights reserved.","links":[{"label":"About","link":"/about"},{"label":"Pricing","link":"/pricing"},{"label":"Contact","link":"/contact"},{"label":"Terms","link":"/terms"},{"label":"Privacy","link":"/privacy"},{"label":"Refund policy","link":"/refund-policy"}]}$j$),
('about', 'main', $j$ {"visible":true,"title":"About Quiz Master","intro":"Quiz Master is a quiz, exam and learning platform for colleges, teachers and independent creators in India. We are in early access and are building it together with the institutions that use it.","image":"","sections":[{"heading":"What we do","text":"We give colleges a secure place to run assessments, and give teachers and students a simple way to prepare, attempt and review quizzes."},{"heading":"Where we are","text":"Quiz Master is in early access. Some features, such as analytics, learning content and creator tools, are still being built and are marked as coming soon."},{"heading":"Get in touch","text":"Questions or feedback? Use the Contact page and we will respond."}]}$j$),
('pricing', 'main', $j$ {"visible":true,"title":"Pricing","subtitle":"Quiz Master is free during early access. We will announce any future pricing in advance.","note":"No payment details are collected today.","plans":[{"name":"Individuals and creators","priceLabel":"Free during early access","description":"Create an account and explore the platform.","features":"Create an account\nExplore quizzes\nCreator tools coming soon","ctaLabel":"Create an account","ctaLink":"/register","highlighted":false},{"name":"Colleges","priceLabel":"Contact us","description":"Plans for colleges are discussed with each college.","features":"College workspace with departments\nTeacher and student accounts\nHelp with getting started","ctaLabel":"Contact us","ctaLink":"/contact","highlighted":true}]}$j$),
('contact', 'main', $j$ {"visible":true,"title":"Contact us","intro":"Have a question about Quiz Master, or want to bring your college on board? We would like to hear from you.","email":"","phone":"","address":"","hours":"","formNotice":"Email support is coming soon. Colleges can start by using the college registration form."}$j$),
('terms', 'main', $j$ {"visible":true,"title":"Terms of use","notice":"Draft \u2014 to be reviewed by a lawyer before launch","lastUpdated":"2026-12-18","sections":[{"heading":"Using Quiz Master","text":"By creating an account or using Quiz Master you agree to use it only for lawful learning and assessment purposes."},{"heading":"Your account","text":"You are responsible for keeping your password safe and for what happens under your account. Tell us if you think someone else has used it."},{"heading":"Acceptable use","text":"Do not share quiz questions or answers outside the people they are meant for, try to access other people's data, or disrupt the service."},{"heading":"Early access","text":"Quiz Master is in early access. Features may change, and the service may be unavailable from time to time."},{"heading":"Changes to these terms","text":"We may update these terms. The date of the latest update is shown on this page."}]}$j$),
('privacy', 'main', $j$ {"visible":true,"title":"Privacy policy","notice":"Draft \u2014 to be reviewed by a lawyer before launch","lastUpdated":"2026-12-18","sections":[{"heading":"What we collect","text":"Your name, email address, username, the colleges and departments you belong to, and your quiz attempts and results."},{"heading":"How we use it","text":"To run the service, show results to you and to your college, and keep accounts secure."},{"heading":"Passwords","text":"Passwords are stored in a protected (hashed) form. We cannot see your password."},{"heading":"Who can see your data","text":"Your college administrators and teachers can see information about you that relates to their college and departments. Platform administrators can see account details needed to run the service."},{"heading":"Your choices","text":"To ask for access to, or correction of, your information, contact us using the details on the Contact page."}]}$j$),
('refund', 'main', $j$ {"visible":true,"title":"Refund policy","notice":"Draft \u2014 to be reviewed by a lawyer before launch","lastUpdated":"2026-12-18","sections":[{"heading":"Early access","text":"Quiz Master is currently free, so there is nothing to refund."},{"heading":"Future paid plans","text":"If paid plans are introduced, the refund terms for them will be published on this page before any payment is taken."}]}$j$),
('become_creator', 'main', $j$ {"visible":true,"title":"Become a creator","intro":"Creators are independent educators, coaches and subject experts who publish their own quizzes. Creator tools are being built and will arrive in a later release.","image":"","benefits":[{"title":"Build your own quizzes","text":"Write questions and organise them by category."},{"title":"Reach your learners","text":"Share your quizzes with the people you teach."},{"title":"Stay in control","text":"You decide what to publish and who can take it."}],"ctaLabel":"Create an account","ctaLink":"/register","comingSoonNote":"Creator tools are coming soon. Create an account now so you are ready when they launch."}$j$),
('college_registration', 'intro', $j$ {"visible":true,"title":"Register your college","intro":"Tell us about your college and the person who will administer it. Our team reviews every application.","notice":"After you apply, your application has the status APPLIED until our team approves it. You can sign in with the account you create here.","successMessage":"Application received. Status: APPLIED. We will review it and activate your college once it is approved."}$j$)
),
ins AS (
    INSERT INTO site_content (page, section, draft_json, published_json, published_version, updated_at, published_at)
    SELECT page, section, json, json, 1, now(), now() FROM seed
    RETURNING id, published_json
)
INSERT INTO site_content_history (site_content_id, version, content_json, published_at)
SELECT id, 1, published_json, now() FROM ins;
