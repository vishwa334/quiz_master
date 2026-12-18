import { BrowserRouter as Router, Navigate, Route, Routes } from "react-router-dom";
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
import UserProfilePage from "./pages/users/UserProfilePage";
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



// Existing pages still draw their own sidebar (`ownSidebar`); 3d-2 restyles them and moves them to the shared sidebar.
const AdminArea = () => (
  <ProtectedRoute roles={["ADMIN"]}>
    <AppShell ownSidebar />
  </ProtectedRoute>
);
const MemberArea = () => (
  <ProtectedRoute>
    <AppShell ownSidebar />
  </ProtectedRoute>
);
const AccountArea = () => (
  <ProtectedRoute>
    <AppShell />
  </ProtectedRoute>
);

const App = () => {
  return (
    <Router>
      <ToastContainer />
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
        <Route path="/college-registration" element={<CollegeRegistrationPage />} />
        <Route path="/login" element={<LoginPage />} />
        <Route path="/register" element={<RegisterPage />} />

        {/* Any logged-in person */}
        <Route element={<AccountArea />}>
          <Route path="/change-password" element={<ChangePasswordPage />} />
        </Route>

        {/* Platform admin */}
        <Route element={<AdminArea />}>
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

        {/* Logged-in students and other members */}
        <Route element={<MemberArea />}>
          <Route path="/profile" element={<UserProfilePage />} />
          <Route path="/quizzes" element={<UserQuizzesPage />} />
          <Route path="/quiz/*" element={<UserQuizzesPage />} />
          <Route path="/quizManual/" element={<UserQuizManualPage />} />
          <Route path="/questions/" element={<UserQuestionsPage />} />
          <Route path="/quizResults/" element={<UserQuizResultPage />} />
        </Route>

        <Route path="*" element={<Navigate to="/" replace />} />
      </Routes>
    </Router>
  );
};

export default App;
