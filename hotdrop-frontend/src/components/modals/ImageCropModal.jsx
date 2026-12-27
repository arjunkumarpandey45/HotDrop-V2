import { useState, useRef, useEffect, useCallback } from "react";
import { X, ZoomIn, ZoomOut, Check, RotateCcw } from "lucide-react";

const ASPECT_RATIOS = {
  "16:9": { width: 300, height: 169, outWidth: 1280, outHeight: 720, label: "16:9 (Landscape)" },
  "1:1": { width: 260, height: 260, outWidth: 800, outHeight: 800, label: "1:1 (Square)" },
  "4:3": { width: 280, height: 210, outWidth: 1024, outHeight: 768, label: "4:3 (Standard)" },
};

function ImageCropModal({
  isOpen,
  imageSrc,
  onClose,
  onCropComplete,
  aspectRatio = "1:1",
  shape = "circle",
  allowAspectChange = false,
  title = "Crop Image",
}) {
  const [currentRatio, setCurrentRatio] = useState(aspectRatio);
  const [imageLoaded, setImageLoaded] = useState(false);
  const [imgDimensions, setImgDimensions] = useState({ width: 0, height: 0 });
  const [zoom, setZoom] = useState(1);
  const [pan, setPan] = useState({ x: 0, y: 0 });
  const [isDragging, setIsDragging] = useState(false);

  const cropBoxRef = useRef(null);
  const imgRef = useRef(null);
  const panRef = useRef({ x: 0, y: 0 });
  const zoomRef = useRef(1);
  const isDraggingRef = useRef(false);
  const dragStartRef = useRef({ x: 0, y: 0 });
  const panStartRef = useRef({ x: 0, y: 0 });
  const pinchDistRef = useRef(0);
  const zoomStartRef = useRef(1);

  // Sync aspect ratio prop
  useEffect(() => {
    if (aspectRatio && ASPECT_RATIOS[aspectRatio]) {
      setCurrentRatio(aspectRatio);
    }
  }, [aspectRatio]);

  const config = ASPECT_RATIOS[currentRatio] || ASPECT_RATIOS["1:1"];
  const CROP_BOX_W = config.width;
  const CROP_BOX_H = config.height;

  // Calculate base scale so the image completely fills the crop box
  const baseScale =
    imgDimensions.width && imgDimensions.height
      ? Math.max(
          CROP_BOX_W / imgDimensions.width,
          CROP_BOX_H / imgDimensions.height
        )
      : 1;

  const currentScale = baseScale * zoom;
  const scaledWidth = imgDimensions.width * currentScale;
  const scaledHeight = imgDimensions.height * currentScale;

  // Clamp pan so the image always covers the entire crop box without black borders
  const clampPan = useCallback(
    (x, y, scale = currentScale, boxW = CROP_BOX_W, boxH = CROP_BOX_H) => {
      if (!imgDimensions.width || !imgDimensions.height) return { x: 0, y: 0 };
      const sw = imgDimensions.width * scale;
      const sh = imgDimensions.height * scale;
      const maxPanX = Math.max(0, (sw - boxW) / 2);
      const maxPanY = Math.max(0, (sh - boxH) / 2);
      return {
        x: Math.min(maxPanX, Math.max(-maxPanX, x)),
        y: Math.min(maxPanY, Math.max(-maxPanY, y)),
      };
    },
    [currentScale, imgDimensions.width, imgDimensions.height, CROP_BOX_W, CROP_BOX_H]
  );

  // Center image when imageSrc or currentRatio changes or modal opens
  useEffect(() => {
    if (!isOpen || !imageSrc) return;
    setImageLoaded(false);
    setZoom(1);
    zoomRef.current = 1;
    setPan({ x: 0, y: 0 });
    panRef.current = { x: 0, y: 0 };

    const img = new Image();
    img.crossOrigin = "anonymous";
    img.onload = () => {
      setImgDimensions({ width: img.naturalWidth, height: img.naturalHeight });
      setImageLoaded(true);
    };
    img.src = imageSrc;
  }, [isOpen, imageSrc, currentRatio]);

  // Handle Zoom change — zooms symmetrically into the center of the crop viewport
  const handleZoomChange = useCallback(
    (newZoom) => {
      const clampedZoom = Math.min(3, Math.max(1, newZoom));
      const newScale = baseScale * clampedZoom;
      const scaleRatio = currentScale > 0 ? newScale / currentScale : 1;

      // Scale pan relative to center
      const currentP = panRef.current;
      const unclampedX = currentP.x * scaleRatio;
      const unclampedY = currentP.y * scaleRatio;
      const nextPan = clampPan(unclampedX, unclampedY, newScale);

      setZoom(clampedZoom);
      zoomRef.current = clampedZoom;
      setPan(nextPan);
      panRef.current = nextPan;
    },
    [baseScale, currentScale, clampPan]
  );

  // Mouse drag handlers
  const handleMouseDown = (e) => {
    e.preventDefault();
    isDraggingRef.current = true;
    setIsDragging(true);
    dragStartRef.current = {
      x: e.clientX,
      y: e.clientY,
    };
    panStartRef.current = { ...panRef.current };
  };

  const handleMouseMove = useCallback(
    (e) => {
      if (!isDraggingRef.current) return;
      const dx = e.clientX - dragStartRef.current.x;
      const dy = e.clientY - dragStartRef.current.y;
      const nextPan = clampPan(panStartRef.current.x + dx, panStartRef.current.y + dy);
      panRef.current = nextPan;
      setPan(nextPan);
    },
    [clampPan]
  );

  const handleMouseUp = useCallback(() => {
    isDraggingRef.current = false;
    setIsDragging(false);
  }, []);

  // Touch drag & pinch handlers
  const handleTouchStart = (e) => {
    if (e.touches.length === 1) {
      isDraggingRef.current = true;
      setIsDragging(true);
      dragStartRef.current = {
        x: e.touches[0].clientX,
        y: e.touches[0].clientY,
      };
      panStartRef.current = { ...panRef.current };
    } else if (e.touches.length === 2) {
      isDraggingRef.current = false;
      setIsDragging(false);
      const dist = Math.hypot(
        e.touches[0].clientX - e.touches[1].clientX,
        e.touches[0].clientY - e.touches[1].clientY
      );
      pinchDistRef.current = dist;
      zoomStartRef.current = zoomRef.current;
    }
  };

  const handleTouchMove = useCallback(
    (e) => {
      if (e.touches.length === 1 && isDraggingRef.current) {
        if (e.cancelable) e.preventDefault();
        const dx = e.touches[0].clientX - dragStartRef.current.x;
        const dy = e.touches[0].clientY - dragStartRef.current.y;
        const nextPan = clampPan(panStartRef.current.x + dx, panStartRef.current.y + dy);
        panRef.current = nextPan;
        setPan(nextPan);
      } else if (e.touches.length === 2 && pinchDistRef.current > 0) {
        if (e.cancelable) e.preventDefault();
        const dist = Math.hypot(
          e.touches[0].clientX - e.touches[1].clientX,
          e.touches[0].clientY - e.touches[1].clientY
        );
        const factor = dist / pinchDistRef.current;
        handleZoomChange(zoomStartRef.current * factor);
      }
    },
    [clampPan, handleZoomChange]
  );

  const handleTouchEnd = useCallback(() => {
    isDraggingRef.current = false;
    setIsDragging(false);
    pinchDistRef.current = 0;
  }, []);

  // Attach global drag listeners while dragging
  useEffect(() => {
    if (isDragging) {
      window.addEventListener("mousemove", handleMouseMove);
      window.addEventListener("mouseup", handleMouseUp);
      window.addEventListener("touchmove", handleTouchMove, { passive: false });
      window.addEventListener("touchend", handleTouchEnd);
      window.addEventListener("touchcancel", handleTouchEnd);
    }
    return () => {
      window.removeEventListener("mousemove", handleMouseMove);
      window.removeEventListener("mouseup", handleMouseUp);
      window.removeEventListener("touchmove", handleTouchMove);
      window.removeEventListener("touchend", handleTouchEnd);
      window.removeEventListener("touchcancel", handleTouchEnd);
    };
  }, [isDragging, handleMouseMove, handleMouseUp, handleTouchMove, handleTouchEnd]);

  // Wheel zoom handler on crop viewport
  useEffect(() => {
    const el = cropBoxRef.current;
    if (!el) return;

    const onWheel = (e) => {
      e.preventDefault();
      const zoomDelta = -e.deltaY * 0.002;
      handleZoomChange(zoomRef.current + zoomDelta);
    };

    el.addEventListener("wheel", onWheel, { passive: false });
    return () => el.removeEventListener("wheel", onWheel);
  }, [handleZoomChange]);

  // Reset to default zoom and centered position
  const handleReset = () => {
    setZoom(1);
    zoomRef.current = 1;
    setPan({ x: 0, y: 0 });
    panRef.current = { x: 0, y: 0 };
  };

  // Export cropped image slice with pixel-perfect match to viewport
  const handleApplyCrop = () => {
    if (!imageLoaded || !imgRef.current) return;

    const canvas = document.createElement("canvas");
    canvas.width = config.outWidth;
    canvas.height = config.outHeight;
    const ctx = canvas.getContext("2d");

    // In preview coordinates, image top-left is at:
    // left: (CROP_BOX_W - scaledWidth) / 2 + pan.x
    // top: (CROP_BOX_H - scaledHeight) / 2 + pan.y
    // Distance from image top-left to crop box top-left:
    const cropBoxLeftInImage = (scaledWidth - CROP_BOX_W) / 2 - pan.x;
    const cropBoxTopInImage = (scaledHeight - CROP_BOX_H) / 2 - pan.y;

    // Convert to natural original image dimensions:
    const naturalCropW = CROP_BOX_W / currentScale;
    const naturalCropH = CROP_BOX_H / currentScale;

    const sourceX = Math.max(
      0,
      Math.min(imgDimensions.width - naturalCropW, cropBoxLeftInImage / currentScale)
    );
    const sourceY = Math.max(
      0,
      Math.min(imgDimensions.height - naturalCropH, cropBoxTopInImage / currentScale)
    );
    const sourceWidth = Math.min(imgDimensions.width - sourceX, naturalCropW);
    const sourceHeight = Math.min(imgDimensions.height - sourceY, naturalCropH);

    ctx.imageSmoothingEnabled = true;
    ctx.imageSmoothingQuality = "high";
    ctx.drawImage(
      imgRef.current,
      sourceX,
      sourceY,
      sourceWidth,
      sourceHeight,
      0,
      0,
      config.outWidth,
      config.outHeight
    );

    canvas.toBlob(
      (blob) => {
        if (!blob) return;
        const croppedFile = new File([blob], `cropped-${Date.now()}.jpg`, {
          type: "image/jpeg",
          lastModified: Date.now(),
        });
        onCropComplete(croppedFile);
        onClose();
      },
      "image/jpeg",
      0.92
    );
  };

  if (!isOpen || !imageSrc) return null;

  const isCircle = shape === "circle" && currentRatio === "1:1";

  return (
    <div className="fixed inset-0 z-[1350] flex items-center justify-center p-3 sm:p-4 bg-slate-950/75 backdrop-blur-md animate-in fade-in duration-200">
      <div className="fixed inset-0" onClick={onClose} />

      <div className="relative z-10 w-full max-w-sm rounded-3xl bg-white border border-slate-100 shadow-2xl overflow-hidden flex flex-col animate-in zoom-in-95 duration-200">
        {/* Header */}
        <div className="flex items-center justify-between px-5 py-3.5 border-b border-slate-100 bg-slate-50/50">
          <div>
            <h3 className="text-sm font-extrabold text-slate-900">{title}</h3>
            <p className="text-[11px] text-slate-500 font-medium">
              {isCircle ? "1:1 Circular Avatar" : `${currentRatio} Aspect Ratio`}
            </p>
          </div>
          <button
            type="button"
            onClick={onClose}
            className="p-1 rounded-full text-slate-400 hover:text-slate-600 hover:bg-slate-100 transition cursor-pointer"
          >
            <X size={18} />
          </button>
        </div>

        {/* Aspect Ratio Picker (if allowed) */}
        {allowAspectChange && (
          <div className="px-5 pt-3 flex items-center justify-center gap-1.5">
            {Object.keys(ASPECT_RATIOS).map((ratioKey) => (
              <button
                key={ratioKey}
                type="button"
                onClick={() => {
                  setCurrentRatio(ratioKey);
                  setZoom(1);
                  zoomRef.current = 1;
                  setPan({ x: 0, y: 0 });
                  panRef.current = { x: 0, y: 0 };
                }}
                className={`px-3 py-1 text-xs font-bold rounded-xl transition cursor-pointer ${
                  currentRatio === ratioKey
                    ? "bg-blue-600 text-white shadow-xs"
                    : "bg-slate-100 text-slate-600 hover:bg-slate-200"
                }`}
              >
                {ratioKey}
              </button>
            ))}
          </div>
        )}

        {/* Crop Viewport */}
        <div className="p-4 sm:p-5 flex flex-col items-center">
          <div
            ref={cropBoxRef}
            className="relative overflow-hidden rounded-2xl bg-slate-950 select-none shadow-inner cursor-grab active:cursor-grabbing border border-slate-200 touch-none"
            style={{ width: CROP_BOX_W, height: CROP_BOX_H }}
            onMouseDown={handleMouseDown}
            onTouchStart={handleTouchStart}
          >
            {imageLoaded && (
              <img
                ref={imgRef}
                src={imageSrc}
                crossOrigin="anonymous"
                alt="Crop preview"
                draggable={false}
                style={{
                  position: "absolute",
                  width: `${scaledWidth}px`,
                  height: `${scaledHeight}px`,
                  left: `${(CROP_BOX_W - scaledWidth) / 2 + pan.x}px`,
                  top: `${(CROP_BOX_H - scaledHeight) / 2 + pan.y}px`,
                  maxWidth: "none",
                  maxHeight: "none",
                  userSelect: "none",
                  pointerEvents: "none",
                }}
                className="pointer-events-none select-none"
              />
            )}

            {/* Mask with darkened outer area */}
            <div
              className={`pointer-events-none absolute inset-0 border-2 border-white/90 shadow-[0_0_0_9999px_rgba(15,23,42,0.6)] ${
                isCircle ? "rounded-full" : "rounded-2xl"
              }`}
            />

            {/* Crosshair guidelines */}
            <div className="pointer-events-none absolute inset-0 flex items-center justify-center opacity-30">
              <div className="w-full h-px bg-white/70" />
              <div className="h-full w-px bg-white/70 absolute" />
            </div>
          </div>

          <p className="mt-2 text-[11px] text-slate-400 font-medium">
            Drag to reposition • Scroll or use slider to zoom
          </p>

          {/* Controls: Zoom slider & Reset */}
          <div className="w-full mt-3.5 space-y-1.5">
            <div className="flex items-center justify-between text-xs font-semibold text-slate-600 px-1">
              <span>Zoom</span>
              <span>{Math.round(zoom * 100)}%</span>
            </div>

            <div className="flex items-center gap-2">
              <button
                type="button"
                onClick={() => handleZoomChange(zoom - 0.2)}
                disabled={zoom <= 1}
                className="p-1.5 rounded-lg text-slate-500 hover:bg-slate-100 disabled:opacity-30 disabled:pointer-events-none cursor-pointer"
              >
                <ZoomOut size={16} />
              </button>

              <input
                type="range"
                min="1"
                max="3"
                step="0.02"
                value={zoom}
                onChange={(e) => handleZoomChange(parseFloat(e.target.value))}
                className="flex-1 h-1.5 bg-slate-200 rounded-lg appearance-none cursor-pointer accent-blue-600"
              />

              <button
                type="button"
                onClick={() => handleZoomChange(zoom + 0.2)}
                disabled={zoom >= 3}
                className="p-1.5 rounded-lg text-slate-500 hover:bg-slate-100 disabled:opacity-30 disabled:pointer-events-none cursor-pointer"
              >
                <ZoomIn size={16} />
              </button>

              <button
                type="button"
                onClick={handleReset}
                title="Reset zoom & position"
                className="p-1.5 rounded-lg text-slate-500 hover:bg-slate-100 cursor-pointer ml-1"
              >
                <RotateCcw size={16} />
              </button>
            </div>
          </div>
        </div>

        {/* Footer Actions */}
        <div className="flex items-center justify-end gap-2.5 px-5 py-3 border-t border-slate-100 bg-slate-50/50">
          <button
            type="button"
            onClick={onClose}
            className="px-4 py-2 text-xs font-bold text-slate-600 hover:bg-slate-200/70 rounded-xl transition cursor-pointer"
          >
            Cancel
          </button>
          <button
            type="button"
            onClick={handleApplyCrop}
            className="inline-flex items-center gap-1.5 px-4 py-2 text-xs font-bold text-white bg-blue-600 hover:bg-blue-700 active:scale-95 rounded-xl shadow-md shadow-blue-500/20 transition cursor-pointer"
          >
            <Check size={14} />
            Apply Crop
          </button>
        </div>
      </div>
    </div>
  );
}

export default ImageCropModal;
