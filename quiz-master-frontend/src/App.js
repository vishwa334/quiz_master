import { useEffect } from "react";
import { BrowserRouter as Router, Navigate, Route, Routes, useNavigate } from "react-router-dom";
import "./App.css";
import AdminAddCategoryPage from "./pages/admin/categories/AdminAddCategoryPage";
import AdminCategoriesPage from "./pages/admin/categories/AdminCategoriesPage";
import AdminUpdateCategoryPage from "./pages/admin/categories/AdminUpdateCategoryPage";
import AdminProfilePage from "./pages/admin/AdminProfilePage";
import LoginPage from "./pages/LoginPage";
import RegisterPage from "./pages/RegisterPage";
import AdminQuizzesPage from "./pages/admin/quizzes/AdminQuizzesPage";
import AdminAddQuiz from "./pages/admin/quizzes/AdminAddQuiz";
import AdminUpdateQuiz from "./pages/admin/quizzes/AdminUpdateQuiz";
import AdminQuestionsPage from "./pages/admin/questions/AdminQuestionsPage";
import AdminAddQuestionsPage from "./pages/admin/questions/AdminAddQuestionsPage";
import AdminUpdateQuestionPage from "./pages/admin/questions/AdminUpdateQuestionPage";
import UserQuizzesPage from "./pages/users/UserQuizzesPage";
import UserQuizManualPage from "./pages/users/UserQuizManualPage";
import UserQuestionsPage from "./pages/users/UserQuestionsPage";
import UserQuizResultPage from "./pages/users/UserQuizResultPage";
import AdminQuizResultPage from "./pages/admin/AdminQuizResultPage";
import { ToastContainer } from "react-toastify";
import "./theme";
import AppShell from "./components/ui/AppShell";
import ProtectedRoute from "./components/ui/ProtectedRoute";
import HomePage from "./pages/public/HomePage";
import ExplorePage from "./pages/public/ExplorePage";
import CollegeRegistrationPage from "./pages/public/CollegeRegistrationPage";
import {
  AboutPage, PricingPage, ContactPage, TermsPage, PrivacyPage, RefundPage, BecomeCreatorPage,
} from "./pages/public/ContentPages";
import ChangePasswordPage from "./pages/ChangePasswordPage";
import ProfilePage from "./pages/ProfilePage";
import MyDevicesPage from "./pages/account/MyDevicesPage";
import AdminDashboardPage from "./pages/admin/AdminDashboardPage";
import AdminUsersPage from "./pages/admin/AdminUsersPage";
import AdminAuditPage from "./pages/admin/AdminAuditPage";
import CollegesPage from "./pages/admin/colleges/CollegesPage";
import ApplicationsPage from "./pages/admin/colleges/ApplicationsPage";
import CollegeDetailPage from "./pages/admin/colleges/CollegeDetailPage";
import CreateCollegePage from "./pages/admin/colleges/CreateCollegePage";
import WebsiteContentPage from "./pages/admin/website/WebsiteContentPage";
import CollegeDashboardPage from "./pages/college/CollegeDashboardPage";
import CollegeProfilePage from "./pages/college/CollegeProfilePage";
import CollegeDepartmentsPage from "./pages/college/CollegeDepartmentsPage";
import CollegeMembersPage from "./pages/college/CollegeMembersPage";
import CollegeAuditPage from "./pages/college/CollegeAuditPage";
import ImportsPage from "./pages/college/ImportsPage";
import ImportWizardPage from "./pages/college/ImportWizardPage";
import ImportDetailPage from "./pages/college/ImportDetailPage";
import CollegeEmailsPage from "./pages/college/CollegeEmailsPage";
import AdminEmailsPage from "./pages/admin/AdminEmailsPage";
import AdminEmailSettingsPage from "./pages/admin/AdminEmailSettingsPage";
import AdminDevMailboxPage from "./pages/admin/AdminDevMailboxPage";
import TeacherStudentsPage from "./pages/teacher/TeacherStudentsPage";
import TeacherDepartmentsPage from "./pages/teacher/TeacherDepartmentsPage";
import StudentDashboardPage from "./pages/student/StudentDashboardPage";
import AdminCreatorsPage from "./pages/admin/AdminCreatorsPage";
import CreateCreatorPage from "./pages/creator/CreateCreatorPage";
import CreatorDashboardPage from "./pages/creator/CreatorDashboardPage";
import CreatorProfilePage from "./pages/creator/CreatorProfilePage";
import CreatorLinkPage from "./pages/creator/CreatorLinkPage";
import PublicCreatorPage from "./pages/creator/PublicCreatorPage";
import QuizzesPage from "./pages/quizzes/QuizzesPage";
import QuizBuilderPage from "./pages/quizzes/QuizBuilderPage";
import AttemptDetailPage from "./pages/quizzes/AttemptDetailPage";
import AdminFeaturedQuizzesPage from "./pages/admin/AdminFeaturedQuizzesPage";
import QuizLandingPage from "./pages/public/QuizLandingPage";
import AllQuizzesPage from "./pages/quizzes/AllQuizzesPage";
import QuestionBankPage from "./pages/questions/QuestionBankPage";
import QuestionImportPage from "./pages/questions/QuestionImportPage";
import CategoryTreePage from "./pages/admin/categories/CategoryTreePage";
import MyExamsPage from "./pages/student/MyExamsPage";
import ResultCardPage from "./pages/results/ResultCardPage";
import ReviewPage from "./pages/results/ReviewPage";
import MyCertificatesPage from "./pages/results/MyCertificatesPage";
import StudentResultsPage from "./pages/results/StudentResultsPage";
import GradeScalePage from "./pages/results/GradeScalePage";
import VerifyPage from "./pages/public/VerifyPage";
import ForgotPasswordPage from "./pages/ForgotPasswordPage";
import ResetPasswordPage from "./pages/ResetPasswordPage";
import VerifyEmailPage from "./pages/VerifyEmailPage";
import AdminEmailTemplatesPage from "./pages/admin/AdminEmailTemplatesPage";
import AdminEmailTemplateEditorPage from "./pages/admin/AdminEmailTemplateEditorPage";
import AdminNotificationSettingsPage from "./pages/admin/AdminNotificationSettingsPage";
import AdminContactMessagesPage from "./pages/admin/AdminContactMessagesPage";
import ChooseWorkspacePage from "./pages/ChooseWorkspacePage";
import PaymentReturnPage from "./pages/payments/PaymentReturnPage";
import MyPurchasesPage from "./pages/payments/MyPurchasesPage";
import CreatorEarningsPage from "./pages/creator/CreatorEarningsPage";
import AdminPaymentsPage from "./pages/admin/payments/AdminPaymentsPage";
import AdminRefundsPage from "./pages/admin/payments/AdminRefundsPage";
import AdminCommissionPage from "./pages/admin/payments/AdminCommissionPage";
import AdminFinancePage from "./pages/admin/payments/AdminFinancePage";
import AdminSettlementsPage from "./pages/admin/payments/AdminSettlementsPage";
import StudioListPage from "./pages/learning/StudioListPage";
import StudioEditorPage from "./pages/learning/StudioEditorPage";
import AdminLearningReviewPage from "./pages/learning/AdminLearningReviewPage";
import AdminLearningItemsPage from "./pages/learning/AdminLearningItemsPage";
import AdminLearningSettingsPage from "./pages/learning/AdminLearningSettingsPage";
import LearnHubPage from "./pages/learning/LearnHubPage";
import LearnListPage from "./pages/learning/LearnListPage";
import LearnDetailPage from "./pages/learning/LearnDetailPage";
import MemberLearningPage from "./pages/learning/MemberLearningPage";
import DashboardPage from "./pages/analytics/DashboardPage";
import { ReportCatalogPage, ReportPage } from "./pages/reports/ReportsPage";
import MyExportsPage from "./pages/reports/MyExportsPage";
import AdminPlatformSettingsPage from "./pages/admin/AdminPlatformSettingsPage";
import { AdminDepartmentsPage, AdminTeachersPage, AdminStudentsPage } from "./pages/admin/AdminDirectoryPages";
import { setApiNavigator } from "./services/apiClient";



const Area = ({ roles }) => (
  <ProtectedRoute roles={roles}>
    <AppShell />
  </ProtectedRoute>
);

/** Lets the shared API helper move around the app without a page reload (401 -> login, forced password change). */
const ApiNavigator = () => {
  const navigate = useNavigate();
  useEffect(() => {
    setApiNavigator((path) => navigate(path, { replace: true }));
    return () => setApiNavigator(null);
  }, [navigate]);
  return null;
};

const App = () => {
  return (
    <Router>
      <ToastContainer />
      <ApiNavigator />
      <Routes>
        {/* Public website */}
        <Route path="/" element={<HomePage />} />
        <Route path="/explore" element={<ExplorePage />} />
        <Route path="/about" element={<AboutPage />} />
        <Route path="/pricing" element={<PricingPage />} />
        <Route path="/contact" element={<ContactPage />} />
        <Route path="/terms" element={<TermsPage />} />
        <Route path="/privacy" element={<PrivacyPage />} />
        <Route path="/refund-policy" element={<RefundPage />} />
        <Route path="/become-a-creator" element={<BecomeCreatorPage />} />
        <Route path="/creator/:slug" element={<PublicCreatorPage />} />
        <Route path="/quiz/:slug" element={<QuizLandingPage />} />
        <Route path="/learn" element={<LearnHubPage />} />
        <Route path="/learn/tutorials" element={<LearnListPage kindWord="tutorials" />} />
        <Route path="/learn/blogs" element={<LearnListPage kindWord="blogs" />} />
        <Route path="/learn/notes" element={<LearnListPage kindWord="notes" />} />
        <Route path="/learn/all" element={<LearnListPage />} />
        <Route path="/learn/:kind/:slug" element={<LearnDetailPage />} />
        <Route path="/choose-workspace" element={<ProtectedRoute><ChooseWorkspacePage /></ProtectedRoute>} />
        <Route path="/college-registration" element={<CollegeRegistrationPage />} />
        <Route path="/verify" element={<VerifyPage />} />
        <Route path="/verify/:code" element={<VerifyPage />} />
        <Route path="/login" element={<LoginPage />} />
        <Route path="/register" element={<RegisterPage />} />
        <Route path="/forgot-password" element={<ForgotPasswordPage />} />
        <Route path="/reset-password" element={<ResetPasswordPage />} />
        <Route path="/verify-email" element={<VerifyEmailPage />} />

        {/* Any logged-in person */}
        <Route element={<Area />}>
          <Route path="/become-a-creator/start" element={<CreateCreatorPage />} />
          <Route path="/change-password" element={<ChangePasswordPage />} />
          <Route path="/profile" element={<ProfilePage />} />
          <Route path="/my-devices" element={<MyDevicesPage />} />
          <Route path="/quizzes" element={<UserQuizzesPage />} />
          <Route path="/quizzes/browse/*" element={<UserQuizzesPage />} />
          {/* Old address of the learner's quiz list: /quiz and /quiz/ still lead there (a slug after it is the public quiz page) */}
          <Route path="/quiz" element={<Navigate to="/quizzes" replace />} />
          <Route path="/quizManual/" element={<UserQuizManualPage />} />
          <Route path="/my-exams" element={<MyExamsPage />} />
          <Route path="/quizResults/" element={<UserQuizResultPage />} />
          <Route path="/results/:attemptId" element={<ResultCardPage />} />
          <Route path="/results/:attemptId/review" element={<ReviewPage />} />
          <Route path="/my-certificates" element={<MyCertificatesPage />} />
          <Route path="/learning" element={<MemberLearningPage />} />
          <Route path="/my-purchases" element={<MyPurchasesPage />} />
          {/* Phase 13: charts, reports and exports. Which ones a person may open is decided by the server from their role. */}
          <Route path="/analytics" element={<DashboardPage />} />
          <Route path="/analytics/:type" element={<DashboardPage />} />
          <Route path="/reports" element={<ReportCatalogPage />} />
          <Route path="/reports/:key" element={<ReportPage />} />
          <Route path="/exports" element={<MyExportsPage />} />
          <Route path="/payments/:ref/return" element={<PaymentReturnPage />} />
        </Route>

        {/* The exam window: full screen, no app menu */}
        <Route path="/questions/" element={<ProtectedRoute><UserQuestionsPage /></ProtectedRoute>} />

        {/* Staff: quiz builder and question bank (college admin, teacher, creator, platform admin) */}
        <Route element={<Area roles={["ADMIN", "COLLEGE_ADMIN", "TEACHER", "CREATOR"]} />}>
          <Route path="/manage/quizzes" element={<QuizzesPage />} />
          <Route path="/manage/quizzes/new" element={<QuizBuilderPage />} />
          <Route path="/manage/quizzes/:id" element={<QuizBuilderPage />} />
          <Route path="/manage/attempts/:id" element={<AttemptDetailPage />} />
          <Route path="/manage/students/:userId/results" element={<StudentResultsPage />} />
          <Route path="/manage/questions" element={<QuestionBankPage />} />
          <Route path="/manage/questions/import" element={<QuestionImportPage />} />
        </Route>

        {/* Learning studio: platform admin, creator, college admin, teacher */}

        <Route element={<Area roles={["ADMIN", "COLLEGE_ADMIN", "TEACHER", "CREATOR"]} />}>

          <Route path="/studio/learning" element={<StudioListPage />} />

          <Route path="/studio/learning/new" element={<StudioEditorPage />} />

          <Route path="/studio/learning/:id" element={<StudioEditorPage />} />

        </Route>


        {/* Grade scale: college admin, creator (own organisation) and platform admin (platform default) */}
        <Route element={<Area roles={["ADMIN", "COLLEGE_ADMIN", "CREATOR"]} />}>
          <Route path="/settings/grade-scale" element={<GradeScalePage />} />
        </Route>

        {/* Platform admin */}
        <Route element={<Area roles={["ADMIN"]} />}>
          <Route path="/admin/dashboard" element={<AdminDashboardPage />} />
          <Route path="/admin/colleges" element={<CollegesPage />} />
          <Route path="/admin/colleges/new" element={<CreateCollegePage />} />
          <Route path="/admin/colleges/:id" element={<CollegeDetailPage />} />
          <Route path="/admin/applications" element={<ApplicationsPage />} />
          <Route path="/admin/creators" element={<AdminCreatorsPage />} />
          <Route path="/admin/users" element={<AdminUsersPage />} />
          <Route path="/admin/departments" element={<AdminDepartmentsPage />} />
          <Route path="/admin/teachers" element={<AdminTeachersPage />} />
          <Route path="/admin/students" element={<AdminStudentsPage />} />
          <Route path="/admin/platform-settings" element={<AdminPlatformSettingsPage />} />
          <Route path="/admin/audit-log" element={<AdminAuditPage />} />
          <Route path="/admin/emails" element={<AdminEmailsPage />} />
          <Route path="/admin/email-settings" element={<AdminEmailSettingsPage />} />
          <Route path="/admin/email-templates" element={<AdminEmailTemplatesPage />} />
          <Route path="/admin/email-templates/:key" element={<AdminEmailTemplateEditorPage />} />
          <Route path="/admin/notification-settings" element={<AdminNotificationSettingsPage />} />
          <Route path="/admin/contact-messages" element={<AdminContactMessagesPage />} />
          <Route path="/admin/dev-mailbox" element={<AdminDevMailboxPage />} />
          <Route path="/admin/website" element={<WebsiteContentPage />} />
          <Route path="/admin/all-quizzes" element={<AllQuizzesPage />} />
          <Route path="/admin/featured-quizzes" element={<AdminFeaturedQuizzesPage />} />
          <Route path="/admin/payments" element={<AdminPaymentsPage />} />
          <Route path="/admin/refunds" element={<AdminRefundsPage />} />
          <Route path="/admin/commission" element={<AdminCommissionPage />} />
          <Route path="/admin/finance" element={<AdminFinancePage />} />
          <Route path="/admin/settlements" element={<AdminSettlementsPage />} />
          <Route path="/admin/learning" element={<AdminLearningItemsPage />} />
          <Route path="/admin/learning/review" element={<AdminLearningReviewPage />} />
          <Route path="/admin/learning/settings" element={<AdminLearningSettingsPage />} />
          <Route path="/manage/categories" element={<CategoryTreePage />} />
          <Route path="/adminProfile" element={<AdminProfilePage />} />
          <Route path="/adminCategories" element={<AdminCategoriesPage />} />
          <Route path="/adminAddCategory" element={<AdminAddCategoryPage />} />
          <Route path="/adminUpdateCategory/:catId" element={<AdminUpdateCategoryPage />} />
          <Route path="/adminQuizzes" element={<AdminQuizzesPage />} />
          <Route path="/adminAddQuiz" element={<AdminAddQuiz />} />
          <Route path="/adminUpdateQuiz/:quizId" element={<AdminUpdateQuiz />} />
          <Route path="/adminQuestions" element={<AdminQuestionsPage />} />
          <Route path="/adminAddQuestion" element={<AdminAddQuestionsPage />} />
          <Route path="/adminallResult" element={<AdminQuizResultPage />} />
          <Route path="/adminUpdateQuestion/:quesId" element={<AdminUpdateQuestionPage />} />
        </Route>

        {/* College admin */}
        <Route element={<Area roles={["COLLEGE_ADMIN"]} />}>
          <Route path="/college/dashboard" element={<CollegeDashboardPage />} />
          <Route path="/college/profile" element={<CollegeProfilePage />} />
          <Route path="/college/departments" element={<CollegeDepartmentsPage />} />
          <Route path="/college/members" element={<CollegeMembersPage />} />
          <Route path="/college/imports" element={<ImportsPage />} />
          <Route path="/college/imports/new" element={<ImportWizardPage />} />
          <Route path="/college/imports/:id" element={<ImportDetailPage />} />
          <Route path="/college/emails" element={<CollegeEmailsPage />} />
          <Route path="/college/audit-log" element={<CollegeAuditPage />} />
        </Route>

        {/* Creator (own workspace) */}
        <Route element={<Area roles={["CREATOR"]} />}>
          <Route path="/creator/dashboard" element={<CreatorDashboardPage />} />
          <Route path="/creator/profile" element={<CreatorProfilePage />} />
          <Route path="/creator/link" element={<CreatorLinkPage />} />
          <Route path="/creator/earnings" element={<CreatorEarningsPage />} />
        </Route>

        {/* Teacher */}
        <Route element={<Area roles={["TEACHER"]} />}>
          <Route path="/teacher/students" element={<TeacherStudentsPage />} />
          <Route path="/teacher/departments" element={<TeacherDepartmentsPage />} />
        </Route>

        {/* Student */}
        <Route element={<Area roles={["STUDENT"]} />}>
          <Route path="/student/dashboard" element={<StudentDashboardPage />} />
        </Route>

        <Route path="*" element={<Navigate to="/" replace />} />
      </Routes>
    </Router>
  );
};

export default App;
