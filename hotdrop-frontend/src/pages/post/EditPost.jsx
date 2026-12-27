import { useEffect, useMemo, useRef, useState } from "react";
import {
  X,
  Type,
  AlignLeft,
  Link as LinkIcon,
  Hash,
  ImagePlus,
  CheckCircle2,
  XCircle,
  Globe,
  AlertCircle,
  Loader2,
  Tag,
  Info,
  Crop,
  Save,
  Eye,
} from "lucide-react";
import ImageCropModal from "../../components/modals/ImageCropModal";
import API from "../../api/Api";
import { showPostErrorToast, showPostUpdatedToast } from "../../toast/Toast";
import {
  MAX_IMAGE_SIZE_BYTES,
  MAX_IMAGE_SIZE_MB,
  MAX_POST_IMAGES,
  MAX_SINGLE_IMAGE_SIZE_BYTES,
  MAX_SINGLE_IMAGE_SIZE_MB,
  MAX_TAG_LENGTH,
  MAX_TAGS_COUNT,
  getFilesTotalBytes,
  normalizePostUrlForCompare,
  syncUpdatedPostAcrossApp,
  validateImageFiles,
} from "../../utils/postHelpers";

const parseTagsList = (rawValue) => {
  if (!rawValue) return [];
  const rawParts = rawValue.includes(",")
    ? rawValue.split(",")
    : rawValue.includes("#")
      ? rawValue.split(/[\s,#]+/)
      : rawValue.split(",");

  const seen = new Set();
  const parsed = [];
  for (const part of rawParts) {
    const clean = part.trim().replace(/^#+/, "");
    const lower = clean.toLowerCase();
    if (clean && !seen.has(lower)) {
      seen.add(lower);
      parsed.push(clean);
    }
  }
  return parsed;
};

const EditPostPreview = ({
  data,
  imageItems,
  isOpen,
  onConfirm,
  onClose,
  loading,
}) => {
  if (!isOpen) return null;

  return (
    <div className="fixed inset-0 z-[1300] flex items-center justify-center p-4 bg-slate-950/60 backdrop-blur-md animate-in fade-in duration-200">
      <div className="w-full max-w-xl rounded-3xl border border-slate-100 bg-white shadow-2xl overflow-hidden animate-in zoom-in-95 duration-200">
        <div className="flex justify-between items-center px-6 py-4 border-b border-slate-100 bg-slate-50/50">
          <div>
            <p className="text-[10px] font-black uppercase tracking-widest text-slate-400">
              Preview Changes
            </p>
            <h2 className="text-base font-extrabold text-slate-900">
              Review Updated Project
            </h2>
          </div>

          <button
            type="button"
            onClick={onClose}
            disabled={loading}
            className="p-1.5 rounded-full hover:bg-slate-200/60 text-slate-500 transition disabled:opacity-50 cursor-pointer"
          >
            <X className="h-5 w-5" />
          </button>
        </div>

        <div className="px-6 py-5 overflow-y-auto max-h-[55vh] space-y-5">
          <div className="grid grid-cols-2 sm:grid-cols-4 gap-3">
            {imageItems.length > 0 ? (
              imageItems.slice(0, MAX_POST_IMAGES).map((item) => (
                <div
                  key={item.id}
                  className="aspect-video rounded-xl overflow-hidden border border-slate-200/80 shadow-sm bg-slate-100"
                >
                  <img
                    src={item.preview}
                    className="w-full h-full object-cover"
                    alt="preview"
                  />
                </div>
              ))
            ) : (
              <div className="col-span-2 sm:col-span-4 h-24 bg-slate-50 border-2 border-dashed border-slate-200 rounded-2xl flex items-center justify-center text-slate-400 text-xs font-semibold">
                No Screenshots Attached
              </div>
            )}
          </div>

          <div>
            <h1 className="text-lg font-bold text-slate-900 mb-1 truncate">
              {data.title || "Untitled Project"}
            </h1>
            <p className="text-slate-600 text-xs leading-relaxed line-clamp-4 font-normal whitespace-pre-wrap break-words">
              {data.description || "No description provided."}
            </p>
          </div>

          <div className="flex flex-wrap gap-1.5">
            {data.tagsList.length > 0 ? (
              data.tagsList.map((tag, idx) => (
                <span
                  key={`${tag}-${idx}`}
                  className="inline-flex items-center gap-1 px-2.5 py-1 text-[11px] font-bold rounded-lg bg-blue-50 text-blue-600 border border-blue-100"
                >
                  <Tag className="h-3 w-3" />
                  {tag}
                </span>
              ))
            ) : (
              <span className="text-slate-400 text-xs italic">No tags</span>
            )}
          </div>

          <div className="flex items-center justify-between bg-slate-50 border border-slate-200/80 rounded-2xl px-4 py-3">
            <div className="flex items-center gap-3 truncate pr-2">
              <Globe className="h-4 w-4 text-slate-500 shrink-0" />
              <div className="truncate">
                <p className="text-[9px] font-bold text-slate-400 uppercase tracking-wider">
                  Target URL
                </p>
                <p className="text-xs font-medium text-slate-800 truncate">
                  {data.projectUrl || "Not provided"}
                </p>
              </div>
            </div>

            <div
              className={`inline-flex items-center gap-1.5 px-3 py-1 text-[10px] font-extrabold rounded-full shrink-0 ${
                data.isLinkDead
                  ? "bg-red-50 text-red-600 border border-red-200"
                  : "bg-emerald-50 text-emerald-600 border border-emerald-200"
              }`}
            >
              {data.isLinkDead ? (
                <AlertCircle className="h-3 w-3" />
              ) : (
                <CheckCircle2 className="h-3 w-3" />
              )}
              {data.isLinkDead ? "DEAD" : "LIVE"}
            </div>
          </div>
        </div>

        <div className="px-6 py-4 border-t border-slate-100 flex gap-3 bg-slate-50/50">
          <button
            type="button"
            onClick={onClose}
            disabled={loading}
            className="flex-1 py-2.5 rounded-xl border border-slate-200 text-slate-700 text-xs font-bold hover:bg-slate-100 transition disabled:opacity-50 cursor-pointer"
          >
            Back to Edit
          </button>

          <button
            type="button"
            onClick={onConfirm}
            disabled={loading}
            className="flex-[1.5] py-2.5 rounded-xl bg-gradient-to-r from-blue-600 to-indigo-600 text-white text-xs font-bold hover:opacity-95 transition flex items-center justify-center gap-2 disabled:opacity-50 shadow-lg shadow-blue-500/20 cursor-pointer"
          >
            {loading ? (
              <>
                <Loader2 className="h-4 w-4 animate-spin" />
                Saving Changes...
              </>
            ) : (
              <>
                <Save className="h-4 w-4" />
                Save Changes
              </>
            )}
          </button>
        </div>
      </div>
    </div>
  );
};

const EditPost = ({ isOpen, post, onClose }) => {
  const initialProjectUrl = post?.projectUrl || post?.projectLink || "";
  const initialCanonicalUrl = useMemo(
    () => normalizePostUrlForCompare(initialProjectUrl),
    [initialProjectUrl]
  );
  const initialTags = useMemo(() => {
    const raw = post?.tags || post?.tagsList || [];
    if (Array.isArray(raw)) {
      return raw.map((t) => String(t).trim().replace(/^#+/, "")).filter(Boolean);
    }
    if (typeof raw === "string") {
      return parseTagsList(raw);
    }
    return [];
  }, [post]);

  const [title, setTitle] = useState(() => post?.title || "");
  const [description, setDescription] = useState(() => post?.description || "");
  const [projectUrl, setProjectUrl] = useState(() => initialProjectUrl);
  const [isLinkDead, setIsLinkDead] = useState(
    () => Boolean(post?.isLinkDead ?? post?.linkDead ?? false)
  );
  const [verifiedCanonicalUrl, setVerifiedCanonicalUrl] = useState("");
  const [verifyingLink, setVerifyingLink] = useState(false);

  const [tagsInput, setTagsInput] = useState(() => initialTags.join(", "));
  const [tagsList, setTagsList] = useState(() => initialTags);

  const [imageItems, setImageItems] = useState(() => {
    const rawImages = post?.imageUrls || post?.images || [];
    return (Array.isArray(rawImages) ? rawImages : [])
      .map((img, idx) => {
        const url = typeof img === "string" ? img : img?.url;
        if (!url) return null;
        return {
          id: `existing-${idx}-${url}`,
          kind: "existing",
          url,
          preview: url,
        };
      })
      .filter(Boolean)
      .slice(0, MAX_POST_IMAGES);
  });

  const [showPreview, setShowPreview] = useState(false);
  const [saving, setSaving] = useState(false);
  const [imageToCrop, setImageToCrop] = useState(null);
  const [isCropModalOpen, setIsCropModalOpen] = useState(false);
  const [croppingItemId, setCroppingItemId] = useState(null);

  const blobUrlsRef = useRef(new Set());

  useEffect(() => {
    const activeUrls = blobUrlsRef.current;
    return () => {
      activeUrls.forEach((blobUrl) => {
        try {
          URL.revokeObjectURL(blobUrl);
        } catch {
          // Ignore already-revoked object URLs
        }
      });
      activeUrls.clear();
    };
  }, []);

  useEffect(() => {
    if (!isOpen) return undefined;
    const prevOverflow = document.body.style.overflow;
    document.body.style.overflow = "hidden";
    return () => {
      document.body.style.overflow = prevOverflow || "auto";
    };
  }, [isOpen]);

  if (!isOpen || !post) return null;

  const currentCanonicalUrl = normalizePostUrlForCompare(projectUrl);
  const urlChanged = currentCanonicalUrl !== initialCanonicalUrl;
  const isCurrentUrlVerified =
    !urlChanged ||
    (Boolean(verifiedCanonicalUrl) &&
      verifiedCanonicalUrl === currentCanonicalUrl &&
      !isLinkDead);

  const isValidHttpUrl = (urlString) => {
    try {
      const parsed = new URL(urlString);
      return (
        (parsed.protocol === "http:" || parsed.protocol === "https:") &&
        Boolean(parsed.hostname)
      );
    } catch {
      return false;
    }
  };

  const handleVerifyLink = async () => {
    if (!projectUrl || !projectUrl.trim()) return;

    let formattedUrl = projectUrl.trim();
    if (!/^https?:\/\//i.test(formattedUrl)) {
      formattedUrl = `https://${formattedUrl}`;
    }

    if (!isValidHttpUrl(formattedUrl)) {
      setIsLinkDead(true);
      setVerifiedCanonicalUrl("");
      showPostErrorToast("Please enter a valid HTTP or HTTPS URL.");
      return;
    }

    setProjectUrl(formattedUrl);
    setVerifyingLink(true);

    try {
      const res = await API.post(
        "/posts/verify-link",
        { url: formattedUrl },
        { withCredentials: true }
      );

      const isLive = res.data?.live === true;
      const dead = !isLive;
      const detected = Array.isArray(res.data?.detectedTags)
        ? res.data.detectedTags
        : [];

      setIsLinkDead(dead);
      if (isLive) {
        setVerifiedCanonicalUrl(normalizePostUrlForCompare(formattedUrl));
        if (detected.length > 0) {
          const merged = [...tagsList];
          const seen = new Set(merged.map((t) => t.toLowerCase()));
          for (const rawTag of detected) {
            const clean = String(rawTag).trim().replace(/^#+/, "");
            if (
              clean &&
              clean.length <= MAX_TAG_LENGTH &&
              !seen.has(clean.toLowerCase()) &&
              merged.length < MAX_TAGS_COUNT
            ) {
              seen.add(clean.toLowerCase());
              merged.push(clean);
            }
          }
          setTagsList(merged);
          setTagsInput(merged.join(", "));
        }
      } else {
        setVerifiedCanonicalUrl("");
        showPostErrorToast("Project link is not working.");
      }
    } catch (error) {
      setIsLinkDead(true);
      setVerifiedCanonicalUrl("");
      if (error.response?.status !== 429) {
        showPostErrorToast(
          error.response?.data?.message ||
            "Could not check link. Please verify the URL."
        );
      }
    } finally {
      setVerifyingLink(false);
    }
  };

  const newFilesBytes = getFilesTotalBytes(
    imageItems.filter((i) => i.kind === "new" && i.file).map((i) => i.file)
  );

  const handleImageChange = (e) => {
    const rawFiles = Array.from(e.target.files || []);
    e.target.value = "";
    if (rawFiles.length === 0) return;

    const validation = validateImageFiles(
      rawFiles,
      imageItems.length,
      MAX_POST_IMAGES,
      newFilesBytes
    );
    if (!validation.valid) {
      showPostErrorToast(validation.error);
      return;
    }

    if (rawFiles.length === 1) {
      const reader = new FileReader();
      reader.onload = () => {
        setImageToCrop(reader.result);
        setCroppingItemId(null);
        setIsCropModalOpen(true);
      };
      reader.readAsDataURL(rawFiles[0]);
      return;
    }

    const newItems = rawFiles.map((file, idx) => {
      const preview = URL.createObjectURL(file);
      blobUrlsRef.current.add(preview);
      return {
        id: `new-${Date.now()}-${idx}-${file.name}`,
        kind: "new",
        file,
        preview,
      };
    });

    setImageItems((prev) => [...prev, ...newItems]);
  };

  const handleStartCropNewItem = (item) => {
    if (!item || item.kind !== "new" || !item.file) return;
    const reader = new FileReader();
    reader.onload = () => {
      setImageToCrop(reader.result);
      setCroppingItemId(item.id);
      setIsCropModalOpen(true);
    };
    reader.readAsDataURL(item.file);
  };

  const handleCropComplete = (croppedFile) => {
    if (!croppedFile) {
      showPostErrorToast("Invalid image file.");
      return;
    }

    if (croppedFile.size === 0) {
      showPostErrorToast("Selected image file is empty.");
      return;
    }

    if (croppedFile.size > MAX_SINGLE_IMAGE_SIZE_BYTES) {
      showPostErrorToast(`Each image must be smaller than ${MAX_SINGLE_IMAGE_SIZE_MB} MB.`);
      return;
    }

    const remainingNewBytes = croppingItemId
      ? getFilesTotalBytes(
          imageItems
            .filter((item) => item.kind === "new" && item.file && item.id !== croppingItemId)
            .map((item) => item.file)
        )
      : newFilesBytes;

    if (remainingNewBytes + croppedFile.size > MAX_IMAGE_SIZE_BYTES) {
      showPostErrorToast(`Total images size cannot exceed ${MAX_IMAGE_SIZE_MB} MB.`);
      return;
    }

    const newPreview = URL.createObjectURL(croppedFile);
    blobUrlsRef.current.add(newPreview);

    if (croppingItemId) {
      setImageItems((prev) =>
        prev.map((item) => {
          if (item.id !== croppingItemId) return item;
          if (item.kind === "new" && item.preview) {
            try {
              URL.revokeObjectURL(item.preview);
              blobUrlsRef.current.delete(item.preview);
            } catch {
              // Ignore revoke failure
            }
          }
          return {
            ...item,
            file: croppedFile,
            preview: newPreview,
          };
        })
      );
    } else {
      if (imageItems.length >= MAX_POST_IMAGES) {
        try {
          URL.revokeObjectURL(newPreview);
          blobUrlsRef.current.delete(newPreview);
        } catch {
          // Ignore revoke failure
        }
        showPostErrorToast(`Maximum ${MAX_POST_IMAGES} images allowed!`);
        return;
      }
      setImageItems((prev) => [
        ...prev,
        {
          id: `new-${Date.now()}-${croppedFile.name}`,
          kind: "new",
          file: croppedFile,
          preview: newPreview,
        },
      ]);
    }

    setIsCropModalOpen(false);
    setCroppingItemId(null);
  };

  const handleRemoveImage = (targetItem) => {
    if (targetItem.kind === "new" && targetItem.preview) {
      try {
        URL.revokeObjectURL(targetItem.preview);
        blobUrlsRef.current.delete(targetItem.preview);
      } catch {
        // Ignore revoke failure
      }
    }
    setImageItems((prev) => prev.filter((item) => item.id !== targetItem.id));
  };

  const handleTagsChange = (val) => {
    setTagsInput(val);
    setTagsList(parseTagsList(val));
  };

  const handleRemoveTag = (idxToRemove) => {
    const updated = tagsList.filter((_, idx) => idx !== idxToRemove);
    setTagsList(updated);
    setTagsInput(updated.join(", "));
  };

  const validateBeforeSubmit = () => {
    const cleanTitle = title.trim();
    const cleanDesc = description.trim();
    const cleanUrl = projectUrl.trim();

    if (!cleanTitle) {
      showPostErrorToast("Title cannot be empty.");
      return false;
    }
    if (cleanTitle.length > 255) {
      showPostErrorToast("Title cannot exceed 255 characters.");
      return false;
    }
    if (!cleanDesc) {
      showPostErrorToast("Description cannot be empty.");
      return false;
    }
    if (cleanDesc.length > 5000) {
      showPostErrorToast("Description cannot exceed 5000 characters.");
      return false;
    }
    if (!cleanUrl) {
      showPostErrorToast("Project URL is mandatory.");
      return false;
    }
    if (cleanUrl.length > 512) {
      showPostErrorToast("URL size exceeds limits.");
      return false;
    }
    if (urlChanged && !isCurrentUrlVerified) {
      showPostErrorToast("Please verify your new project link before saving.");
      return false;
    }
    if (tagsList.length > MAX_TAGS_COUNT) {
      showPostErrorToast(`A post cannot have more than ${MAX_TAGS_COUNT} tags.`);
      return false;
    }
    const oversizedTag = tagsList.find((t) => t.length > MAX_TAG_LENGTH);
    if (oversizedTag) {
      showPostErrorToast(`Each tag cannot exceed ${MAX_TAG_LENGTH} characters.`);
      return false;
    }
    if (imageItems.length < 1) {
      showPostErrorToast("At least 1 image must remain on the post.");
      return false;
    }
    if (imageItems.length > MAX_POST_IMAGES) {
      showPostErrorToast(`Maximum ${MAX_POST_IMAGES} images allowed!`);
      return false;
    }
    const oversizedNewFile = imageItems.find(
      (item) => item.kind === "new" && item.file && item.file.size > MAX_SINGLE_IMAGE_SIZE_BYTES
    );
    if (oversizedNewFile) {
      showPostErrorToast(`Each image must be smaller than ${MAX_SINGLE_IMAGE_SIZE_MB} MB.`);
      return false;
    }
    if (newFilesBytes > MAX_IMAGE_SIZE_BYTES) {
      showPostErrorToast(`Total images size cannot exceed ${MAX_IMAGE_SIZE_MB} MB.`);
      return false;
    }
    return true;
  };

  const isFormValid =
    title.trim().length > 0 &&
    title.trim().length <= 255 &&
    description.trim().length > 0 &&
    description.trim().length <= 5000 &&
    projectUrl.trim().length > 0 &&
    projectUrl.trim().length <= 512 &&
    !verifyingLink &&
    (!urlChanged || isCurrentUrlVerified) &&
    imageItems.length >= 1 &&
    imageItems.length <= MAX_POST_IMAGES;

  const handleSubmitUpdate = async () => {
    if (!validateBeforeSubmit() || saving) return;

    const targetId = post.id || post._id;
    if (!targetId) {
      showPostErrorToast("Post ID is missing.");
      return;
    }

    setSaving(true);
    try {
      const data = new FormData();
      data.append("title", title.trim());
      data.append("description", description.trim());
      data.append("projectUrl", projectUrl.trim());
      data.append("tags", tagsList.join(","));

      const keptUrls = imageItems
        .filter((item) => item.kind === "existing")
        .map((item) => item.url);
      const newFiles = imageItems
        .filter((item) => item.kind === "new" && item.file)
        .map((item) => item.file);

      if (keptUrls.length === 0) {
        data.append("replaceImages", "true");
      } else {
        keptUrls.forEach((url, idx) => {
          data.append(`keepImageUrls[${idx}]`, url);
        });
      }

      newFiles.forEach((file) => {
        data.append("files", file, file.name || "screenshot.jpg");
      });

      const response = await API.put(`/posts/edit-post/${targetId}`, data);
      const updatedPost = response.data?.data || response.data;

      if (updatedPost) {
        syncUpdatedPostAcrossApp(updatedPost);
      }
      showPostUpdatedToast(updatedPost?.title || title.trim());
      setShowPreview(false);
      onClose();
    } catch (error) {
      if (error.response?.status !== 429) {
        const errData = error.response?.data;
        const firstValidationErr =
          errData?.validationErrors &&
          Object.values(errData.validationErrors)[0];
        showPostErrorToast(
          firstValidationErr ||
            errData?.message ||
            errData?.error ||
            "Failed to update project!"
        );
      }
    } finally {
      setSaving(false);
    }
  };

  return (
    <div className="fixed inset-0 z-[1250] flex items-center justify-center p-3 sm:p-4">
      <button
        type="button"
        aria-label="Close edit post modal"
        disabled={saving}
        className="absolute inset-0 bg-slate-950/55 backdrop-blur-md animate-in fade-in duration-200 cursor-pointer border-0 p-0"
        onClick={() => !saving && onClose()}
      />

      <div className="relative w-full max-w-lg bg-white rounded-3xl shadow-2xl border border-slate-100 overflow-hidden animate-in zoom-in-95 duration-200">
        <div className="bg-gradient-to-r from-blue-600 via-indigo-600 to-violet-600 px-6 py-4 text-white flex justify-between items-center shadow-sm">
          <div>
            <h2 className="text-sm font-black uppercase tracking-wider">
              Edit Project Drop
            </h2>
            <p className="text-[10px] text-blue-100 font-medium">
              Update title, details, live link, tags, and screenshots
            </p>
          </div>
          <button
            type="button"
            disabled={saving}
            onClick={onClose}
            className="p-1.5 bg-white/10 hover:bg-white/20 rounded-full transition cursor-pointer disabled:opacity-50"
          >
            <X className="h-4 w-4 text-white" />
          </button>
        </div>

        <div className="p-6 space-y-4 max-h-[65vh] overflow-y-auto">
          <div className="relative">
            <Type className="absolute left-3.5 top-3.5 h-4 w-4 text-slate-400" />
            <input
              type="text"
              maxLength={255}
              placeholder="Project Name"
              value={title}
              onChange={(e) => setTitle(e.target.value)}
              className="w-full bg-slate-50 border border-slate-200 rounded-xl py-2.5 pl-10 pr-3 text-sm font-medium text-slate-800 outline-none transition focus:border-blue-500 focus:bg-white focus:ring-4 focus:ring-blue-100"
            />
          </div>

          <div className="space-y-1">
            <div className="relative">
              <AlignLeft className="absolute left-3.5 top-3.5 h-4 w-4 text-slate-400" />
              <textarea
                maxLength={5000}
                placeholder="Project overview & key features..."
                value={description}
                onChange={(e) => setDescription(e.target.value)}
                className="w-full bg-slate-50 border border-slate-200 rounded-xl py-2.5 pl-10 pr-3 h-24 text-sm font-medium text-slate-800 resize-none outline-none transition focus:border-blue-500 focus:bg-white focus:ring-4 focus:ring-blue-100"
              />
            </div>
            <div className="text-right text-[10px] font-medium text-slate-400">
              {description.length}/5000
            </div>
          </div>

          <div className="space-y-1.5">
            <div className="flex gap-2">
              <div className="relative flex-1">
                <LinkIcon className="absolute left-3.5 top-3.5 h-4 w-4 text-slate-400" />
                <input
                  type="text"
                  maxLength={512}
                  placeholder="https://yourproject.com"
                  value={projectUrl}
                  onChange={(e) => {
                    const nextVal = e.target.value;
                    setProjectUrl(nextVal);
                    const nextCanonical = normalizePostUrlForCompare(nextVal);
                    if (nextCanonical !== initialCanonicalUrl) {
                      setVerifiedCanonicalUrl("");
                    } else {
                      setIsLinkDead(
                        Boolean(post?.isLinkDead ?? post?.linkDead ?? false)
                      );
                    }
                  }}
                  className="w-full bg-slate-50 border border-slate-200 rounded-xl py-2.5 pl-10 pr-3 text-sm font-medium text-slate-800 outline-none transition focus:border-blue-500 focus:bg-white focus:ring-4 focus:ring-blue-100"
                />
              </div>

              <button
                type="button"
                disabled={verifyingLink || !projectUrl.trim()}
                onClick={handleVerifyLink}
                className={`px-3.5 rounded-xl border flex items-center gap-1.5 text-[10px] font-black tracking-wide transition min-w-[110px] justify-center cursor-pointer disabled:opacity-50 ${
                  verifyingLink
                    ? "bg-slate-100 text-slate-400 border-slate-200"
                    : urlChanged
                      ? isCurrentUrlVerified
                        ? "bg-emerald-50 text-emerald-600 border-emerald-200"
                        : isLinkDead && verifiedCanonicalUrl === ""
                          ? "bg-blue-50 text-blue-600 border-blue-200 hover:bg-blue-100"
                          : "bg-red-50 text-red-600 border-red-200"
                      : isLinkDead
                        ? "bg-amber-50 text-amber-700 border-amber-200 hover:bg-amber-100"
                        : "bg-emerald-50 text-emerald-600 border-emerald-200 hover:bg-emerald-100"
                }`}
              >
                {verifyingLink ? (
                  <span className="animate-pulse italic">Verifying...</span>
                ) : urlChanged ? (
                  isCurrentUrlVerified ? (
                    <>
                      <CheckCircle2 className="h-3.5 w-3.5" />
                      LIVE
                    </>
                  ) : (
                    <>
                      <Globe className="h-3.5 w-3.5" />
                      VERIFY LINK
                    </>
                  )
                ) : isLinkDead ? (
                  <>
                    <XCircle className="h-3.5 w-3.5" />
                    RE-VERIFY
                  </>
                ) : (
                  <>
                    <CheckCircle2 className="h-3.5 w-3.5" />
                    VERIFIED
                  </>
                )}
              </button>
            </div>

            {urlChanged && !isCurrentUrlVerified && (
              <p className="text-[11px] font-semibold text-amber-600 flex items-center gap-1.5">
                <AlertCircle className="h-3.5 w-3.5 shrink-0" />
                <span>
                  Project URL changed — click &ldquo;VERIFY LINK&rdquo; before saving.
                </span>
              </p>
            )}
          </div>

          <div className="space-y-1.5">
            <div className="relative">
              <Hash className="absolute left-3.5 top-3.5 h-4 w-4 text-slate-400" />
              <input
                type="text"
                placeholder="React, Tailwind, Spring Boot..."
                value={tagsInput}
                onChange={(e) => handleTagsChange(e.target.value)}
                className="w-full bg-slate-50 border border-slate-200 rounded-xl py-2.5 pl-10 pr-3 text-sm font-medium text-slate-800 outline-none transition focus:border-blue-500 focus:bg-white focus:ring-4 focus:ring-blue-100"
              />
            </div>

            {tagsList.length > 0 && (
              <div className="flex flex-wrap gap-1.5 pt-0.5">
                {tagsList.map((tag, idx) => (
                  <span
                    key={`${tag}-${idx}`}
                    className="inline-flex items-center gap-1 px-2.5 py-0.5 text-[11px] font-bold rounded-lg bg-blue-50 text-blue-600 border border-blue-200"
                  >
                    #{tag}
                    <button
                      type="button"
                      onClick={() => handleRemoveTag(idx)}
                      className="hover:text-red-500 ml-0.5 cursor-pointer"
                    >
                      <X className="h-3 w-3" />
                    </button>
                  </span>
                ))}
              </div>
            )}

            <p className="flex items-start gap-1.5 text-[11px] text-slate-500 font-medium leading-relaxed pt-0.5">
              <Info className="h-3.5 w-3.5 text-blue-500 shrink-0 mt-0.5" />
              <span>
                Separate tags with commas (max {MAX_TAGS_COUNT} tags, {MAX_TAG_LENGTH} chars each).
              </span>
            </p>
          </div>

          <div>
            <div className="flex items-center justify-between mb-2">
              <span className="text-xs font-bold text-slate-700">
                Screenshots <span className="text-red-500">*</span>
              </span>
              <span className="text-[10px] font-semibold text-slate-400">
                {imageItems.length}/{MAX_POST_IMAGES} Images • {(newFilesBytes / (1024 * 1024)).toFixed(1)}/{MAX_IMAGE_SIZE_MB} MB new
              </span>
            </div>

            <div className="flex gap-2.5 flex-wrap">
              {imageItems.map((item) => (
                <div
                  key={item.id}
                  className="relative w-24 h-16 rounded-xl overflow-hidden border border-slate-200 shadow-sm group bg-slate-900"
                >
                  <img
                    src={item.preview}
                    className="w-full h-full object-cover"
                    alt="Post screenshot"
                  />
                  <span
                    className={`absolute bottom-1 left-1 px-1.5 py-0.5 rounded text-[8px] font-black uppercase ${
                      item.kind === "existing"
                        ? "bg-slate-900/75 text-white"
                        : "bg-blue-600/90 text-white"
                    }`}
                  >
                    {item.kind === "existing" ? "Saved" : "New"}
                  </span>

                  <div className="absolute inset-0 bg-slate-950/60 opacity-0 group-hover:opacity-100 transition flex items-center justify-center gap-1.5 z-10">
                    {item.kind === "new" && (
                      <button
                        type="button"
                        onClick={() => handleStartCropNewItem(item)}
                        title="Crop image"
                        className="p-1.5 rounded-lg bg-blue-600 hover:bg-blue-700 text-white shadow-md transition cursor-pointer"
                      >
                        <Crop className="h-3.5 w-3.5" />
                      </button>
                    )}
                    <button
                      type="button"
                      onClick={() => handleRemoveImage(item)}
                      title="Remove image"
                      className="p-1.5 rounded-lg bg-red-500 hover:bg-red-600 text-white shadow-md transition cursor-pointer"
                    >
                      <X className="h-3.5 w-3.5" />
                    </button>
                  </div>

                  <button
                    type="button"
                    onClick={() => handleRemoveImage(item)}
                    aria-label="Remove image"
                    className="absolute top-1 right-1 bg-red-500 text-white p-1 rounded-full shadow-md sm:hidden z-20"
                  >
                    <X className="h-2.5 w-2.5" />
                  </button>
                </div>
              ))}

              {imageItems.length < MAX_POST_IMAGES && (
                <label className="w-20 h-16 border-2 border-dashed border-slate-300 rounded-xl flex flex-col items-center justify-center cursor-pointer hover:bg-blue-50/50 hover:border-blue-400 transition">
                  <input
                    type="file"
                    multiple
                    accept="image/png,image/jpeg,image/webp,image/gif"
                    onChange={handleImageChange}
                    className="hidden"
                  />
                  <ImagePlus className="h-5 w-5 text-slate-400" />
                  <span className="text-[9px] font-bold text-slate-400 mt-1">
                    Add Image
                  </span>
                </label>
              )}
            </div>
            <p className="text-[10px] text-slate-400 mt-2 italic">
              At least 1 image required. Max {MAX_POST_IMAGES} images, {MAX_SINGLE_IMAGE_SIZE_MB} MB per image ({MAX_IMAGE_SIZE_MB} MB total).
            </p>
          </div>
        </div>

        <div className="px-6 py-4 bg-slate-50 border-t border-slate-100 flex gap-2.5">
          <button
            type="button"
            disabled={saving}
            onClick={onClose}
            className="py-2.5 px-4 rounded-xl border border-slate-200 text-xs font-bold text-slate-600 hover:bg-slate-100 transition cursor-pointer disabled:opacity-50"
          >
            Cancel
          </button>
          <button
            type="button"
            disabled={!isFormValid || saving}
            onClick={() => {
              if (validateBeforeSubmit()) setShowPreview(true);
            }}
            className="py-2.5 px-4 rounded-xl border border-blue-200 bg-blue-50 text-xs font-bold text-blue-700 hover:bg-blue-100 transition flex items-center justify-center gap-1.5 disabled:opacity-40 disabled:cursor-not-allowed cursor-pointer"
          >
            <Eye className="h-3.5 w-3.5" />
            Preview
          </button>
          <button
            type="button"
            disabled={!isFormValid || saving}
            onClick={handleSubmitUpdate}
            className={`flex-1 py-2.5 rounded-xl text-xs font-black flex items-center justify-center gap-1.5 transition ${
              isFormValid && !saving
                ? "bg-gradient-to-r from-blue-600 to-indigo-600 text-white shadow-md shadow-blue-500/20 hover:opacity-95 cursor-pointer"
                : "bg-slate-200 text-slate-400 cursor-not-allowed"
            }`}
          >
            {saving ? (
              <>
                <Loader2 className="h-3.5 w-3.5 animate-spin" />
                Saving...
              </>
            ) : (
              <>
                <Save className="h-3.5 w-3.5" />
                Save Changes
              </>
            )}
          </button>
        </div>
      </div>

      <ImageCropModal
        isOpen={isCropModalOpen}
        imageSrc={imageToCrop}
        onClose={() => {
          setIsCropModalOpen(false);
          setCroppingItemId(null);
        }}
        onCropComplete={handleCropComplete}
        aspectRatio="16:9"
        shape="rect"
        allowAspectChange={true}
        title="Crop Project Screenshot"
      />

      <EditPostPreview
        isOpen={showPreview}
        data={{
          title,
          description,
          projectUrl,
          isLinkDead,
          tagsList,
        }}
        imageItems={imageItems}
        onClose={() => setShowPreview(false)}
        onConfirm={handleSubmitUpdate}
        loading={saving}
      />
    </div>
  );
};

export default EditPost;
