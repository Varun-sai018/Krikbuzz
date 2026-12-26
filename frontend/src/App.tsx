import { BrowserRouter, Routes, Route } from "react-router-dom";
import Header from "./components/Header";
import Login from "./pages/Login";
import Signup from "./pages/Signup";
import MatchList from "./pages/MatchList";
import MatchCentre from "./pages/MatchCentre";

export default function App() {
  return (
    <BrowserRouter>
      <div className="app-shell">
        <Header />
        <main className="app-main">
          <Routes>
            <Route path="/login" element={<Login />} />
            <Route path="/signup" element={<Signup />} />
            <Route path="/" element={<MatchList />} />
            <Route path="/matches/:id" element={<MatchCentre />} />
          </Routes>
        </main>
      </div>
    </BrowserRouter>
  );
}
