import './App.css';
import 'react-toastify/dist/ReactToastify.css';
import { createBrowserRouter, Outlet, RouterProvider, useLocation, Navigate, useNavigate, ScrollRestoration } from 'react-router-dom';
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
import EditPost from './pages/post/EditPost';
import EditUserProfile from './pages/profile/EditUserProfile';
import FromShare from './pages/post/FromShare';
import AllPost from './pages/feed/AllPost';
import SearchPage from './pages/Search/SearchPage';
import NotFoundPage from './pages/error/NotFoundPage';
import DeveloperAnalytics from './pages/dashboard/DeveloperAnalytics';
import SavedPosts from './pages/post/SavedPosts';
import AccountSettings from './pages/settings/AccountSettings';
import AdminUsers from './pages/admin/AdminUsers';
import ContactUs from './pages/contact/ContactUs';
import WhyHotDrop from './pages/about/WhyHotDrop';
import { useAuthStore, useUIStore } from './store/useAuthStore';
import { useThemeStore } from './store/useThemeStore';
import { Slide, ToastContainer } from 'react-toastify';
import { hasVisitedBefore, markAsVisited } from './utils/visitor';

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
    pathname.startsWith('/resend-verification') ||
    pathname.startsWith('/user/')
  );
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

  if (!isLoggedIn && !hasVisitedBefore()) {
    markAsVisited();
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
  const { isCreatePostOpen, closeCreatePost, editingPost, closeEditPost } = useUIStore();

  const showNavbar = location.pathname === '/' || location.pathname === '/feed' || location.pathname === '/saved';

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
    location.pathname === '/saved' ||
    location.pathname === '/search' ||
    isMyProfile ||
    location.pathname === '/settings' ||
    location.pathname === '/account-settings';

  useEffect(() => {
    checkAuth();
  }, [checkAuth]);

  useEffect(() => {
    const handleBanned = () => {
      useAuthStore.setState({
        user: null,
        userPosts: [],
        isLoggedIn: false,
        isCheckingAuth: false,
        hasInitializedAuth: true,
      });
      navigate('/login', { replace: true });
    };
    const handleSessionExpired = () => {
      useAuthStore.setState({
        user: null,
        userPosts: [],
        isLoggedIn: false,
        isCheckingAuth: false,
        hasInitializedAuth: true,
      });
    };
    window.addEventListener('hotdrop:banned', handleBanned);
    window.addEventListener('hotdrop:session-expired', handleSessionExpired);
    return () => {
      window.removeEventListener('hotdrop:banned', handleBanned);
      window.removeEventListener('hotdrop:session-expired', handleSessionExpired);
    };
  }, [navigate]);

  useEffect(() => {
    if (isCheckingAuth) return;

    if (isLoggedIn) {
      markAsVisited();
      return;
    }

    if (!hasVisitedBefore()) {
      const exempt = isExemptPath(location.pathname);
      if (!exempt) {
        markAsVisited();
        navigate('/why-hotdrop', { replace: true });
      } else {
        markAsVisited();
      }
    }
  }, [isCheckingAuth, isLoggedIn, location.pathname, navigate]);

  return (
    <div className="relative min-h-screen w-full overflow-x-hidden">
      <ScrollRestoration />
      {showNavbar && <Navbar />}

      <main className={`w-full ${showNavbar ? "pt-16" : ""} ${showBottomNav ? "pb-20 md:pb-0" : ""}`}>
        <Outlet />
      </main>

      {showBottomNav && <BottomNav />}

      <CreatePost isOpen={isCreatePostOpen} onClose={closeCreatePost} />
      {editingPost && (
        <EditPost
          key={editingPost.id || editingPost._id}
          isOpen={Boolean(editingPost)}
          post={editingPost}
          onClose={closeEditPost}
        />
      )}
    </div>
  );
}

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
          path: '/saved',
          element: <SavedPosts />,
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
          path: '/admin/users',
          element: <AdminUsers />,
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

function App() {
  const theme = useThemeStore((state) => state.theme);

  return (
    <>
      <RouterProvider router={router} />
      <ToastContainer
        position="top-center"
        autoClose={1500}
        hideProgressBar
        closeButton={false}
        theme={theme}
        transition={Slide}
        style={{ zIndex: 9999999 }}
      />
    </>
  );
}

export default App;
