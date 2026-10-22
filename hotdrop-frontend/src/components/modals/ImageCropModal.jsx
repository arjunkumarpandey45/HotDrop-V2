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
  const [offset, setOffset] = useState({ x: 0, y: 0 });
  const [isDragging, setIsDragging] = useState(false);
  const dragStartRef = useRef({ x: 0, y: 0 });
  const offsetRef = useRef({ x: 0, y: 0 });
  const imgRef = useRef(null);

  // Sync aspect ratio prop
  useEffect(() => {
    if (aspectRatio && ASPECT_RATIOS[aspectRatio]) {
      setCurrentRatio(aspectRatio);
    }
  }, [aspectRatio]);

  // Keep offsetRef in sync
  useEffect(() => {
    offsetRef.current = offset;
  }, [offset]);

  const config = ASPECT_RATIOS[currentRatio] || ASPECT_RATIOS["1:1"];
  const CROP_BOX_W = config.width;
  const CROP_BOX_H = config.height;

  // Calculate base scale so image completely covers the crop box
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

  // Clamp offsets so crop area is always covered
  const clampOffset = useCallback(
    (x, y, scale = currentScale, boxW = CROP_BOX_W, boxH = CROP_BOX_H) => {
      const sw = imgDimensions.width * scale;
      const sh = imgDimensions.height * scale;
      const minX = boxW - sw;
      const maxX = 0;
      const minY = boxH - sh;
      const maxY = 0;
      return {
        x: Math.min(maxX, Math.max(minX, x)),
        y: Math.min(maxY, Math.max(minY, y)),
      };
    },
    [currentScale, imgDimensions.width, imgDimensions.height, CROP_BOX_W, CROP_BOX_H]
  );

  // Center image when imageSrc or currentRatio changes
  useEffect(() => {
    if (!imageSrc) return;
    // eslint-disable-next-line react-hooks/set-state-in-effect
    setImageLoaded(false);
    setZoom(1);

    const img = new Image();
    img.onload = () => {
      setImgDimensions({ width: img.naturalWidth, height: img.naturalHeight });
      const bScale = Math.max(
        CROP_BOX_W / img.naturalWidth,
        CROP_BOX_H / img.naturalHeight
      );
      const initialW = img.naturalWidth * bScale;
      const initialH = img.naturalHeight * bScale;
      const initialOffset = {
        x: (CROP_BOX_W - initialW) / 2,
        y: (CROP_BOX_H - initialH) / 2,
      };
      setOffset(initialOffset);
      offsetRef.current = initialOffset;
      setImageLoaded(true);
    };
    img.src = imageSrc;
  }, [imageSrc, currentRatio, CROP_BOX_W, CROP_BOX_H]);

  // Handle Zoom change
  const handleZoomChange = (newZoom) => {
    const clampedZoom = Math.min(3, Math.max(1, newZoom));
    const newScale = baseScale * clampedZoom;
    const centerPointX = CROP_BOX_W / 2;
    const centerPointY = CROP_BOX_H / 2;
    const currentRelX = (centerPointX - offset.x) / currentScale;
    const currentRelY = (centerPointY - offset.y) / currentScale;

    const newX = centerPointX - currentRelX * newScale;
    const newY = centerPointY - currentRelY * newScale;

    setZoom(clampedZoom);
    setOffset(clampOffset(newX, newY, newScale));
  };

  // Mouse Drag handlers
  const handleMouseDown = (e) => {
    e.preventDefault();
    setIsDragging(true);
    dragStartRef.current = {
      x: e.clientX - offsetRef.current.x,
      y: e.clientY - offsetRef.current.y,
    };
  };

  const handleMouseMove = useCallback(
    (e) => {
      if (!isDragging) return;
      const nextX = e.clientX - dragStartRef.current.x;
      const nextY = e.clientY - dragStartRef.current.y;
      setOffset(clampOffset(nextX, nextY));
    },
    [isDragging, clampOffset]
  );

  const handleMouseUp = useCallback(() => {
    setIsDragging(false);
  }, []);

  // Touch Drag handlers
  const handleTouchStart = (e) => {
    if (e.touches.length === 1) {
      setIsDragging(true);
      dragStartRef.current = {
        x: e.touches[0].clientX - offsetRef.current.x,
        y: e.touches[0].clientY - offsetRef.current.y,
      };
    }
  };

  const handleTouchMove = useCallback(
    (e) => {
      if (!isDragging || e.touches.length !== 1) return;
      const nextX = e.touches[0].clientX - dragStartRef.current.x;
      const nextY = e.touches[0].clientY - dragStartRef.current.y;
      setOffset(clampOffset(nextX, nextY));
    },
    [isDragging, clampOffset]
  );

  const handleTouchEnd = useCallback(() => {
    setIsDragging(false);
  }, []);

  // Reset to default crop position
  const handleReset = () => {
    setZoom(1);
    const initialOffset = {
      x: (CROP_BOX_W - imgDimensions.width * baseScale) / 2,
      y: (CROP_BOX_H - imgDimensions.height * baseScale) / 2,
    };
    setOffset(initialOffset);
  };

  // Export cropped image
  const handleApplyCrop = () => {
    if (!imageLoaded || !imgRef.current) return;

    const canvas = document.createElement("canvas");
    canvas.width = config.outWidth;
    canvas.height = config.outHeight;
    const ctx = canvas.getContext("2d");

    const sourceX = Math.max(0, -offset.x / currentScale);
    const sourceY = Math.max(0, -offset.y / currentScale);
    const sourceWidth = CROP_BOX_W / currentScale;
    const sourceHeight = CROP_BOX_H / currentScale;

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

  useEffect(() => {
    if (isDragging) {
      window.addEventListener("mousemove", handleMouseMove);
      window.addEventListener("mouseup", handleMouseUp);
      window.addEventListener("touchmove", handleTouchMove);
      window.addEventListener("touchend", handleTouchEnd);
    }
    return () => {
      window.removeEventListener("mousemove", handleMouseMove);
      window.removeEventListener("mouseup", handleMouseUp);
      window.removeEventListener("touchmove", handleTouchMove);
      window.removeEventListener("touchend", handleTouchEnd);
    };
  }, [isDragging, handleMouseMove, handleMouseUp, handleTouchMove, handleTouchEnd]);

  if (!isOpen || !imageSrc) return null;

  const isCircle = shape === "circle" && currentRatio === "1:1";

  return (
    <div className="fixed inset-0 z-[150] flex items-center justify-center p-3 sm:p-4 bg-slate-950/75 backdrop-blur-md animate-in fade-in duration-200">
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
                onClick={() => setCurrentRatio(ratioKey)}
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
            className="relative overflow-hidden rounded-2xl bg-slate-950 select-none shadow-inner cursor-grab active:cursor-grabbing border border-slate-200 flex items-center justify-center"
            style={{ width: CROP_BOX_W, height: CROP_BOX_H }}
            onMouseDown={handleMouseDown}
            onTouchStart={handleTouchStart}
          >
            {imageLoaded && (
              <img
                ref={imgRef}
                src={imageSrc}
                alt="Crop preview"
                draggable={false}
                style={{
                  width: `${scaledWidth}px`,
                  height: `${scaledHeight}px`,
                  transform: `translate(${offset.x}px, ${offset.y}px)`,
                  maxWidth: "none",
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
            Drag to reposition image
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
