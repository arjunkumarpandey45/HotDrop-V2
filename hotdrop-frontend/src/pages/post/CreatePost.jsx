import { useState, useEffect } from "react";
import {
    X,
    Type,
    AlignLeft,
    Link as LinkIcon,
    Hash,
    ImagePlus,
    CheckCircle2,
    XCircle,
    ArrowRight,
    Globe,
    AlertCircle,
    Loader2,
    Tag,
    Info,
    Crop,
} from "lucide-react";
import ImageCropModal from "../../components/modals/ImageCropModal";
import API from "../../api/Api";
import { useAuthStore } from "../../store/useAuthStore";
import { showPostErrorToast, showPostSuccessToast } from "../../toast/Toast";
import {
    MAX_POST_IMAGES,
    MAX_SINGLE_IMAGE_SIZE_BYTES,
    MAX_SINGLE_IMAGE_SIZE_MB,
    MAX_IMAGE_SIZE_BYTES,
    MAX_IMAGE_SIZE_MB,
    getFilesTotalBytes,
    validateImageFiles,
} from "../../utils/postHelpers";

const PostPreview = ({ data, previews, isOpen, onConfirm, onClose, loading }) => {
    if (!isOpen) return null;

    return (
        <div className="fixed inset-0 z-[110] flex items-center justify-center p-4 bg-slate-950/60 backdrop-blur-md animate-in fade-in duration-200">
            <div className="w-full max-w-xl rounded-3xl border border-slate-100 bg-white shadow-2xl overflow-hidden animate-in zoom-in-95 duration-200">

                <div className="flex justify-between items-center px-6 py-4 border-b border-slate-100 bg-slate-50/50">
                    <div>
                        <p className="text-[10px] font-black uppercase tracking-widest text-slate-400">
                            Preview
                        </p>
                        <h2 className="text-base font-extrabold text-slate-900">
                            Review Your Project
                        </h2>
                    </div>

                    <button
                        onClick={onClose}
                        disabled={loading}
                        className="p-1.5 rounded-full hover:bg-slate-200/60 text-slate-500 transition disabled:opacity-50"
                    >
                        <X className="h-5 w-5" />
                    </button>
                </div>

                <div className="px-6 py-5 overflow-y-auto max-h-[55vh] space-y-5">

                    <div className="grid grid-cols-2 sm:grid-cols-4 gap-3">
                        {data.images.length > 0 ? (
                            data.images.slice(0, MAX_POST_IMAGES).map((img, i) => (
                                <div
                                    key={`${img.name || 'preview'}-${img.size || i}-${i}`}
                                    className="aspect-video rounded-xl overflow-hidden border border-slate-200/80 shadow-sm bg-slate-100"
                                >
                                    <img
                                        src={previews?.[i] || ""}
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
                        <p className="text-slate-600 text-xs leading-relaxed line-clamp-3 font-normal whitespace-pre-wrap break-words">
                            {data.description || "No description provided."}
                        </p>
                    </div>

                    <div className="flex flex-wrap gap-1.5">
                        {data.tags ? (
                            data.tags.split(",").map((tag, idx) => (
                                <span
                                    key={`${tag.trim()}-${idx}`}
                                    className="inline-flex items-center gap-1 px-2.5 py-1 text-[11px] font-bold rounded-lg bg-blue-50 text-blue-600 border border-blue-100"
                                >
                                    <Tag className="h-3 w-3" />
                                    {tag.trim()}
                                </span>
                            ))
                        ) : (
                            <span className="text-slate-400 text-xs italic">No tags added</span>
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
                            className={`inline-flex items-center gap-1.5 px-3 py-1 text-[10px] font-extrabold rounded-full shrink-0 ${data.isLinkDead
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
                        onClick={onClose}
                        disabled={loading}
                        className="flex-1 py-2.5 rounded-xl border border-slate-200 text-slate-700 text-xs font-bold hover:bg-slate-100 transition disabled:opacity-50"
                    >
                        Back to Edit
                    </button>

                    <button
                        onClick={onConfirm}
                        disabled={loading}
                        className="flex-[1.5] py-2.5 rounded-xl bg-gradient-to-r from-blue-600 to-indigo-600 text-white text-xs font-bold hover:opacity-95 transition flex items-center justify-center gap-2 disabled:opacity-50 shadow-lg shadow-blue-500/20"
                    >
                        {loading ? (
                            <>
                                <Loader2 className="h-4 w-4 animate-spin" />
                                Publishing Project...
                            </>
                        ) : (
                            "Publish project"
                        )}
                    </button>
                </div>
            </div>
        </div>
    );
};



const CreatePost = ({ isOpen, onClose }) => {
    const [showPreview, setShowPreview] = useState(false);
    const [loading, setLoading] = useState(false);
    const [verifyingLink, setVerifyingLink] = useState(false);
    const [isLinkVerified, setIsLinkVerified] = useState(false);
    const [tags, setTags] = useState([]);
    const initialFormState = {
        title: "",
        description: "",
        projectUrl: "",
        isLinkDead: true,
        tags: "",
        images: [],
    };

    const [formData, setFormData] = useState(initialFormState);
    const [imagePreviews, setImagePreviews] = useState([]);
    const [imageToCrop, setImageToCrop] = useState(null);
    const [isCropModalOpen, setIsCropModalOpen] = useState(false);
    const [croppingIndex, setCroppingIndex] = useState(null);

    useEffect(() => {
        const urls = formData.images.map((img) => URL.createObjectURL(img));
        setImagePreviews(urls);
        return () => {
            urls.forEach((url) => {
                try {
                    URL.revokeObjectURL(url);
                } catch {}
            });
        };
    }, [formData.images]);

    const resetForm = () => {
        setFormData(initialFormState);
        setIsLinkVerified(false);
        setVerifyingLink(false);
        setTags([]);
        setShowPreview(false);
    };

    const handleCloseModal = () => {
        resetForm();
        onClose();
    };

    useEffect(() => {
        document.body.style.overflow = isOpen ? "hidden" : "auto";
        return () => {
            document.body.style.overflow = "auto";
        };
    }, [isOpen]);

    if (!isOpen) return null;

    const isValidUrl = (urlString) => {
        try {
            const parsed = new URL(urlString);
            return (parsed.protocol === "http:" || parsed.protocol === "https:") && Boolean(parsed.hostname);
        } catch {
            return false;
        }
    };

    const checkUrl = async (url) => {
        if (!url || url.trim() === "") return;

        let formattedUrl = url.trim();

        if (!/^https?:\/\//i.test(formattedUrl)) {
            formattedUrl = `https://${formattedUrl}`;
        }

        if (!isValidUrl(formattedUrl)) {
            setFormData((prev) => ({ ...prev, isLinkDead: true }));
            setIsLinkVerified(false);
            showPostErrorToast("Please enter a valid URL");
            return;
        }

        setFormData((prev) => ({ ...prev, projectUrl: formattedUrl }));
        setVerifyingLink(true);

        try {
            const res = await API.post(
                "/posts/verify-link",
                { url: formattedUrl },
                { withCredentials: true }
            );

            const isLive = res.data?.live === true;
            const isDead = !isLive;
            const detected = res.data?.detectedTags || [];
            setFormData((prev) => {
                // Purane manual tags aur auto tags ko merge karo bina duplicate ke
                const existing = prev.tags ? prev.tags.split(",").map(t => t.trim()).filter(Boolean) : [];
                const merged = Array.from(new Set([...existing, ...detected]));
                return {
                    ...prev,
                    isLinkDead: isDead,
                    projectUrl: formattedUrl,
                    tags: merged.join(", "), // 👈 string update
                };
            });
            setIsLinkVerified(isLive);
            if (detected.length > 0) {
                setTags((prev) => Array.from(new Set([...prev, ...detected])));
            }
            if (isDead) {
                showPostErrorToast("Project link is not working.");
            }
        } catch (error) {
            console.error("Link check failed:", error);
            setFormData((prev) => ({ ...prev, isLinkDead: true }));
            setIsLinkVerified(false);
            if (error.response?.status !== 429) {
                showPostErrorToast("Could not check link. Please verify the URL.");
            }
        } finally {
            setVerifyingLink(false);
        }
    };

    const handleImageChange = (e) => {
        const rawFiles = Array.from(e.target.files || []);
        e.target.value = "";
        if (rawFiles.length === 0) return;

        const existingBytes = getFilesTotalBytes(formData.images);
        const validation = validateImageFiles(rawFiles, formData.images.length, MAX_POST_IMAGES, existingBytes);
        if (!validation.valid) {
            showPostErrorToast(validation.error);
            return;
        }

        // If 1 image selected, open cropper directly
        if (rawFiles.length === 1) {
            const reader = new FileReader();
            reader.onload = () => {
                setImageToCrop(reader.result);
                setCroppingIndex(null);
                setIsCropModalOpen(true);
            };
            reader.readAsDataURL(rawFiles[0]);
            return;
        }

        setFormData((prev) => ({
            ...prev,
            images: [...prev.images, ...rawFiles],
        }));
    };

    const handleStartCropExisting = (index) => {
        const file = formData.images[index];
        if (!file) return;

        const reader = new FileReader();
        reader.onload = () => {
            setImageToCrop(reader.result);
            setCroppingIndex(index);
            setIsCropModalOpen(true);
        };
        reader.readAsDataURL(file);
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
        const remainingBytes = croppingIndex !== null
            ? getFilesTotalBytes(formData.images.filter((_, i) => i !== croppingIndex))
            : getFilesTotalBytes(formData.images);
        if (remainingBytes + croppedFile.size > MAX_IMAGE_SIZE_BYTES) {
            showPostErrorToast(`Total images size cannot exceed ${MAX_IMAGE_SIZE_MB} MB.`);
            return;
        }
        if (croppingIndex !== null) {
            setFormData((prev) => {
                const updated = [...prev.images];
                updated[croppingIndex] = croppedFile;
                return { ...prev, images: updated };
            });
        } else {
            if (formData.images.length >= MAX_POST_IMAGES) {
                showPostErrorToast(`Maximum ${MAX_POST_IMAGES} images allowed!`);
                return;
            }
            setFormData((prev) => ({
                ...prev,
                images: [...prev.images, croppedFile],
            }));
        }
        setIsCropModalOpen(false);
        setCroppingIndex(null);
    };

    const removeImage = (index) => {
        const updated = formData.images.filter((_, i) => i !== index);
        setFormData((prev) => ({ ...prev, images: updated }));
    };

    const isFormValid =
        formData.title.trim() !== "" &&
        formData.description.trim() !== "" &&
        isLinkVerified &&
        !formData.isLinkDead &&
        !verifyingLink &&
        formData.images.length >= 1;

    const handleFinalSubmit = async () => {
        setLoading(true);
        try {
            const data = new FormData();
            data.append("title", formData.title.trim());
            data.append("description", formData.description.trim());
            data.append("projectUrl", formData.projectUrl.trim());
            const cleanedTags = tags.length > 0
                ? tags.join(",")
                : formData.tags.trim();
            data.append("tags", cleanedTags);
            formData.images.forEach((file) => {
                const fileName = file.name || "screenshot.jpg";
                data.append("files", file, fileName);
            });

            const response = await API.post("/posts/create", data);

            if (response.status === 201 || response.status === 200) {
                const createdPost = response.data?.data || response.data;
                useAuthStore.getState().updatePostCountLocally(createdPost);

                showPostSuccessToast(formData.title);

                resetForm();
                onClose();
            }
        } catch (error) {
            if (error.response?.status !== 429) {
                showPostErrorToast(
                    error.response?.data?.message || "Project posting failed!"
                );
            }
        } finally {
            setLoading(false);
        }
    };

    return (
        <div className="fixed inset-0 z-[100] flex items-center justify-center p-3 sm:p-4">
            <button
                type="button"
                aria-label="Close create post modal"
                className="absolute inset-0 bg-slate-950/50 backdrop-blur-md animate-in fade-in duration-200 cursor-pointer border-0 p-0"
                onClick={handleCloseModal}
                onKeyDown={(e) => {
                    if (e.key === "Enter" || e.key === " " || e.key === "Escape") {
                        handleCloseModal();
                    }
                }}
            />

            <div
                className="relative w-full max-w-lg bg-white rounded-3xl shadow-2xl border border-slate-100 overflow-hidden animate-in zoom-in-95 duration-200"
            >

                <div className="bg-gradient-to-r from-blue-600 via-blue-500 to-indigo-600 px-6 py-4 text-white flex justify-between items-center shadow-sm">
                    <div>
                        <h2 className="text-sm font-black uppercase tracking-wider">
                        Project Your Project
                        </h2>
                        <p className="text-[10px] text-blue-100 font-medium">
                            Share your live build link with the community
                        </p>
                    </div>
                    <button
                        onClick={handleCloseModal}
                        className="p-1.5 bg-white/10 hover:bg-white/20 rounded-full transition"
                    >
                        <X className="h-4 w-4 text-white" />
                    </button>
                </div>

                <div className="p-6 space-y-4 max-h-[60vh] overflow-y-auto">

                    <div className="relative">
                        <Type className="absolute left-3.5 top-3.5 h-4 w-4 text-slate-400" />
                        <input
                            type="text"
                            placeholder="Project Name (e.g. HotDrop)"
                            value={formData.title}
                            className="w-full bg-slate-50 border border-slate-200 rounded-xl py-2.5 pl-10 pr-3 text-sm font-medium text-slate-800 outline-none transition focus:border-blue-500 focus:bg-white focus:ring-4 focus:ring-blue-100"
                            onChange={(e) =>
                                setFormData({ ...formData, title: e.target.value })
                            }
                        />
                    </div>

                    <div className="relative">
                        <AlignLeft className="absolute left-3.5 top-3.5 h-4 w-4 text-slate-400" />
                        <textarea
                            placeholder="Short project overview & key features..."
                            value={formData.description}
                            className="w-full bg-slate-50 border border-slate-200 rounded-xl py-2.5 pl-10 pr-3 h-24 text-sm font-medium text-slate-800 resize-none outline-none transition focus:border-blue-500 focus:bg-white focus:ring-4 focus:ring-blue-100"
                            onChange={(e) =>
                                setFormData({ ...formData, description: e.target.value })
                            }
                        />
                    </div>

                    <div className="flex gap-2">
                        <div className="relative flex-1">
                            <LinkIcon className="absolute left-3.5 top-3.5 h-4 w-4 text-slate-400" />
                            <input
                                type="text"
                                placeholder="https://yourproject.com"
                                value={formData.projectUrl}
                                className="w-full bg-slate-50 border border-slate-200 rounded-xl py-2.5 pl-10 pr-3 text-sm font-medium text-slate-800 outline-none transition focus:border-blue-500 focus:bg-white focus:ring-4 focus:ring-blue-100"
                                onChange={(e) => {
                                    setFormData({ ...formData, projectUrl: e.target.value });
                                    setIsLinkVerified(false);
                                }}
                            />
                        </div>

                        <button
                            type="button"
                            disabled={verifyingLink || !formData.projectUrl}
                            onClick={() => checkUrl(formData.projectUrl)}
                            className={`px-3.5 rounded-xl border flex items-center gap-1.5 text-[10px] font-black tracking-wide transition min-w-[110px] justify-center ${verifyingLink
                                ? "bg-slate-100 text-slate-400 border-slate-200"
                                : isLinkVerified
                                    ? formData.isLinkDead
                                        ? "bg-red-50 text-red-600 border-red-200"
                                        : "bg-emerald-50 text-emerald-600 border-emerald-200"
                                    : "bg-blue-50 text-blue-600 border-blue-200 hover:bg-blue-100"
                                }`}
                        >
                            {verifyingLink ? (
                                <span className="animate-pulse italic">Verifying...</span>
                            ) : isLinkVerified ? (
                                <>
                                    {formData.isLinkDead ? (
                                        <XCircle className="h-3.5 w-3.5" />
                                    ) : (
                                        <CheckCircle2 className="h-3.5 w-3.5" />
                                    )}
                                    {formData.isLinkDead ? "DEAD" : "LIVE"}
                                </>
                            ) : (
                                <>
                                    <Globe className="h-3.5 w-3.5" />
                                    VERIFY LINK
                                </>
                            )}
                        </button>
                    </div>

                    <div className="space-y-1.5">
                        <div className="relative">
                            <Hash className="absolute left-3.5 top-3.5 h-4 w-4 text-slate-400" />
                            <input
                                type="text"
                                placeholder="React, Tailwind, Spring Boot..."
                                value={formData.tags}
                                className="w-full bg-slate-50 border border-slate-200 rounded-xl py-2.5 pl-10 pr-3 text-sm font-medium text-slate-800 outline-none transition focus:border-blue-500 focus:bg-white focus:ring-4 focus:ring-blue-100"
                                onChange={(e) => {
                                    const val = e.target.value;
                                    setFormData({ ...formData, tags: val });
                                    const parsed = val.includes(",")
                                        ? val.split(",").map(t => t.trim().replace(/^#+/, "")).filter(Boolean)
                                        : val.includes("#")
                                            ? val.split(/[\s,#]+/).map(t => t.trim()).filter(Boolean)
                                            : val.split(",").map(t => t.trim().replace(/^#+/, "")).filter(Boolean);
                                    setTags(parsed);
                                }}
                            />
                        </div>

                        {/* 🌟 Auto-Detected Chips UI */}
                        {tags.length > 0 && (
                            <div className="flex flex-wrap gap-1.5 pt-0.5">
                                {tags.map((tag, idx) => {
                                    const cleanTag = String(tag).replace(/^#+/, "");
                                    return (
                                        <span
                                            key={`${cleanTag}-${idx}`}
                                            className="inline-flex items-center gap-1 px-2.5 py-0.5 text-[11px] font-bold rounded-lg bg-blue-50 text-blue-600 border border-blue-200"
                                        >
                                            #{cleanTag}
                                            <button
                                                type="button"
                                                onClick={() => {
                                                    const updated = tags.filter((_, i) => i !== idx);
                                                    setTags(updated);
                                                    setFormData({ ...formData, tags: updated.join(", ") });
                                                }}
                                                className="hover:text-red-500 ml-0.5 cursor-pointer"
                                            >
                                                <X className="h-3 w-3" />
                                            </button>
                                        </span>
                                    );
                                })}
                            </div>
                        )}

                        <p className="flex items-start gap-1.5 text-[11px] text-slate-500 font-medium leading-relaxed pt-0.5">
                            <Info className="h-3.5 w-3.5 text-blue-500 shrink-0 mt-0.5" />
                            <span>
                                <span className="text-slate-700 font-bold">Note:</span> If your web app uses more tech stack than detected, please add them using <span className="font-semibold text-blue-600">#tags</span> or separated by commas (<span className="font-semibold text-slate-700">,</span>).
                            </span>
                        </p>
                    </div>
                   

                    <div>
                        <div className="flex items-center justify-between mb-2">
                            <span className="text-xs font-bold text-slate-700">
                                Screenshots <span className="text-red-500">*</span>
                            </span>
                            <span className="text-[10px] font-semibold text-slate-400">
                                {formData.images.length}/{MAX_POST_IMAGES} Uploaded • {(getFilesTotalBytes(formData.images) / (1024 * 1024)).toFixed(1)}/{MAX_IMAGE_SIZE_MB} MB
                            </span>
                        </div>

                        <div className="flex gap-2.5 flex-wrap">
                            {formData.images.map((img, i) => (
                                <div
                                    key={`${img.name || 'upload'}-${img.size || i}-${i}`}
                                    className="relative w-24 h-16 rounded-xl overflow-hidden border border-slate-200 shadow-sm group bg-slate-900"
                                >
                                    <img
                                        src={imagePreviews[i] || ""}
                                        className="w-full h-full object-cover"
                                        alt="preview"
                                    />
                                    {/* Hover overlay with Crop & Remove buttons */}
                                    <div className="absolute inset-0 bg-slate-950/60 opacity-0 group-hover:opacity-100 transition flex items-center justify-center gap-1.5 z-10">
                                        <button
                                            type="button"
                                            onClick={() => handleStartCropExisting(i)}
                                            title="Crop / Adjust image"
                                            className="p-1.5 rounded-lg bg-blue-600 hover:bg-blue-700 text-white shadow-md transition cursor-pointer"
                                        >
                                            <Crop className="h-3.5 w-3.5" />
                                        </button>
                                        <button
                                            type="button"
                                            onClick={() => removeImage(i)}
                                            title="Remove image"
                                            className="p-1.5 rounded-lg bg-red-500 hover:bg-red-600 text-white shadow-md transition cursor-pointer"
                                        >
                                            <X className="h-3.5 w-3.5" />
                                        </button>
                                    </div>
                                    {/* Mobile remove button */}
                                    <button
                                        type="button"
                                        onClick={() => removeImage(i)}
                                        className="absolute top-1 right-1 bg-red-500 text-white p-1 rounded-full shadow-md sm:hidden z-20"
                                    >
                                        <X className="h-2.5 w-2.5" />
                                    </button>
                                </div>
                            ))}

                            {formData.images.length < MAX_POST_IMAGES && (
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

                <div className="px-6 py-4 bg-slate-50 border-t border-slate-100 flex gap-3">
                    <button
                        type="button"
                        onClick={handleCloseModal}
                        className="flex-1 py-2.5 rounded-xl border border-slate-200 text-xs font-bold text-slate-600 hover:bg-slate-100 transition"
                    >
                        Cancel
                    </button>
                    <button
                        type="button"
                        disabled={!isFormValid}
                        onClick={() => setShowPreview(true)}
                        className={`flex-1 py-2.5 rounded-xl text-xs font-black flex items-center justify-center gap-1.5 transition ${isFormValid
                            ? "bg-blue-600 text-white shadow-md shadow-blue-500/20 hover:bg-blue-700"
                            : "bg-slate-200 text-slate-400 cursor-not-allowed"
                            }`}
                    >
                        Preview <ArrowRight className="h-3.5 w-3.5" />
                    </button>
                </div>
            </div>

            <ImageCropModal
                isOpen={isCropModalOpen}
                imageSrc={imageToCrop}
                onClose={() => {
                    setIsCropModalOpen(false);
                    setCroppingIndex(null);
                }}
                onCropComplete={handleCropComplete}
                aspectRatio="16:9"
                shape="rect"
                allowAspectChange={true}
                title="Crop Project Screenshot"
            />

            <PostPreview
                isOpen={showPreview}
                data={formData}
                previews={imagePreviews}
                onClose={() => setShowPreview(false)}
                onConfirm={handleFinalSubmit}
                loading={loading}
            />
        </div>
    );
};

export default CreatePost;
