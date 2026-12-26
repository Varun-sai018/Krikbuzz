import { BrowserRouter, Route, Routes } from "react-router-dom";
import Header from "./components/Header";
import LoginPage from "./features/auth/LoginPage";
import SignupPage from "./features/auth/SignupPage";
import MatchCentrePage from "./features/match-centre/MatchCentrePage";
import MatchListPage from "./features/matches/MatchListPage";

export default function App() {
  return (
    <BrowserRouter>
      <div className="app-shell">
        <Header />
        <main className="app-main">
          <Routes>
            <Route path="/login" element={<LoginPage />} />
            <Route path="/signup" element={<SignupPage />} />
            <Route path="/" element={<MatchListPage />} />
            <Route path="/matches/:id" element={<MatchCentrePage />} />
          </Routes>
        </main>
      </div>
    </BrowserRouter>
  );
}
