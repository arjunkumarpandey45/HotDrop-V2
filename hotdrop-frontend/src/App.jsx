import './App.css';
import 'react-toastify/dist/ReactToastify.css';
import { createBrowserRouter, Outlet, RouterProvider, useLocation, Navigate, useNavigate } from 'react-router-dom';
import { useEffect } from 'react';
import Signup from './pages/auth/Signup';
import Verify from './pages/auth/Verify';
import VerifyLink from './pages/auth/VerifyLink';
import Login from './pages/auth/Login';
import ForgotPassword from './pages/auth/ForgotPassword';
import ResendVerification from './pages/auth/ResendVerification';
import OAuth2Redirect from './pages/auth/OAuth2Redirect';
import Navbar from './components/layout/Navbar';
import BottomNav from './components/layout/BottomNav';
import CreatePost from './pages/post/CreatePost';
import EditUserProfile from './pages/profile/EditUserProfile';
import FromShare from './pages/post/FromShare';
import AllPost from './pages/feed/AllPost';
import SearchPage from './pages/Search/SearchPage';
import NotFoundPage from './pages/error/NotFoundPage';
import DeveloperAnalytics from './pages/dashboard/DeveloperAnalytics';
import AccountSettings from './pages/settings/AccountSettings';
import ContactUs from './pages/contact/ContactUs';
import WhyHotDrop from './pages/about/WhyHotDrop';
import { useAuthStore, useUIStore } from './store/useAuthStore';
import { Slide, ToastContainer } from 'react-toastify';

const isExemptPath = (pathname) => {
  return (
    pathname === '/why-hotdrop' ||
    pathname === '/about' ||
    pathname === '/login' ||
    pathname === '/signup' ||
    pathname === '/contact' ||
    pathname === '/contact-us' ||
    pathname.startsWith('/posts/') ||
    pathname.startsWith('/auth/') ||
    pathname.startsWith('/oauth2/') ||
    pathname.startsWith('/verify') ||
    pathname.startsWith('/forgot-password') ||
    pathname.startsWith('/resend-verification')
  );
};

const isPageReload = () => {
  if (typeof window === 'undefined') return false;
  const navEntries = window.performance?.getEntriesByType?.('navigation');
  if (navEntries && navEntries.length > 0) {
    return navEntries[0].type === 'reload';
  }
  return window.performance?.navigation?.type === 1;
};

function HomePage() {
  const { isLoggedIn, isCheckingAuth } = useAuthStore();

  if (isCheckingAuth) {
    return (
      <div className="flex h-[calc(100vh-4rem)] items-center justify-center bg-slate-50">
        <div className="h-8 w-8 animate-spin rounded-full border-2 border-blue-600 border-t-transparent" />
      </div>
    );
  }

  if (!isLoggedIn) {
    return <Navigate to="/why-hotdrop" replace />;
  }

  return <AllPost />;
}

function AppLayout() {
  const location = useLocation();
  const navigate = useNavigate();
  const checkAuth = useAuthStore((state) => state.checkAuth);

  const user = useAuthStore((state) => state.user);
  const isLoggedIn = useAuthStore((state) => state.isLoggedIn);
  const isCheckingAuth = useAuthStore((state) => state.isCheckingAuth);
  const { isCreatePostOpen, closeCreatePost } = useUIStore();

  const showNavbar = location.pathname === '/' || location.pathname === '/feed';

  const isMyProfile =
    location.pathname === '/profile/me' ||
    Boolean(
      user && (
        (user.hotdropId && location.pathname === `/user/userprofile/${user.hotdropId}`) ||
        (user.username && location.pathname === `/user/userprofile/${user.username}`)
      )
    );
  const showBottomNav =
    location.pathname === '/' ||
    location.pathname === '/feed' ||
    isMyProfile ||
    location.pathname === '/settings' ||
    location.pathname === '/account-settings';

  useEffect(() => {
    checkAuth();
  }, [checkAuth]);

  useEffect(() => {
    if (isCheckingAuth) return;

    if (!isLoggedIn) {
      const isReload = isPageReload();
      const exempt = isExemptPath(location.pathname);

      if ((isReload || location.pathname === '/') && !exempt) {
        navigate('/why-hotdrop', { replace: true });
      }
    }
  }, [isCheckingAuth, isLoggedIn, location.pathname, navigate]);

  return (
    <div className="relative min-h-screen w-full overflow-x-hidden">
      {showNavbar && <Navbar />}

      <main className={`w-full ${showNavbar ? "pt-16" : ""} ${showBottomNav ? "pb-20 md:pb-0" : ""}`}>
        <Outlet />
      </main>

      {showBottomNav && <BottomNav />}

      <CreatePost isOpen={isCreatePostOpen} onClose={closeCreatePost} />
    </div>
  );
}

function App() {
  const router = createBrowserRouter([
    {
      element: <AppLayout />,
      children: [
        {
          path: '/',
          element: <HomePage />,
        },
        {
          path: '/feed',
          element: <AllPost />,
        },
        {
          path: '/search',
          element: <SearchPage />,
        },
        {
          path: '/analytics',
          element: <DeveloperAnalytics />,
        },
        {
          path: '/developer/dashboard',
          element: <DeveloperAnalytics />,
        },
        {
          path: '/settings',
          element: <AccountSettings />,
        },
        {
          path: '/account-settings',
          element: <AccountSettings />,
        },
        {
          path: '/why-hotdrop',
          element: <WhyHotDrop />,
        },
        {
          path: '/about',
          element: <WhyHotDrop />,
        },
        {
          path: '/contact',
          element: <ContactUs />,
        },
        {
          path: '/contact-us',
          element: <ContactUs />,
        },
        {
          path: '/signup',
          element: <Signup />,
        },
        {
          path: '/login',
          element: <Login />,
        },
        {
          path: '/oauth2/redirect',
          element: <OAuth2Redirect />,
        },
        {
          path: '/profile/me',
          element: <EditUserProfile />,
        },
        {
          path: '/user/userprofile/:hotdropId',
          element: <EditUserProfile />,
        },
        {
          path: '/posts/share/:postId',
          element: <FromShare />,
        },
        {
          path: '/posts/share-post/:postId',
          element: <FromShare />,
        },
        {
          path: '/posts/:postId',
          element: <FromShare />,
        },
        {
          path: '/auth/resend-email',
          element: <ResendVerification />,
        },
        {
          path: '/auth/resend-verification',
          element: <ResendVerification />,
        },
        {
          path: '/resend-verification',
          element: <ResendVerification />,
        },
        {
          path: '/verify-email',
          element: <ResendVerification />,
        },
        {
          path: '/auth/verify-email',
          element: <VerifyLink />,
        },
        {
          path: '/auth/forgot-password',
          element: <ForgotPassword />,
        },
        {
          path: '/forgot-password',
          element: <ForgotPassword />,
        },
        {
          path: '/verify',
          element: <Verify />,
        },
        {
          path: '*',
          element: <NotFoundPage />,
        },
      ],
    },
  ]);

  return (
    <>
      <RouterProvider router={router} />
      <ToastContainer
        position="top-center"
        autoClose={3000}
        hideProgressBar
        closeButton={false}
        theme="light"
        transition={Slide}
        style={{ zIndex: 9999999 }}
      />
    </>
  );
}

export default App;