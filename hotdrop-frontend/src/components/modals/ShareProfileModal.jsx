import ShareModal from "./ShareModal";

function ShareProfileModal({ isOpen, onClose, user }) {
  if (!isOpen) return null;

  const handle = (user?.hotdropId || user?.username || "").trim();
  const profileUrl = handle
    ? `${window.location.origin}/user/userprofile/${encodeURIComponent(handle)}`
    : `${window.location.origin}/profile/me`;

  return (
    <ShareModal
      shareUrl={profileUrl}
      title="Share profile"
      copyLabel="Copy Profile Link"
      qrCaption="Scan QR code to open profile"
      onClose={onClose}
    />
  );
}

export default ShareProfileModal;
