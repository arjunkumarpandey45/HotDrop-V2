/**
 * Rock-solid mobile-compatible image compression and normalization utility.
 * Guarantees that compression never hangs, safely handles iOS Safari WebKit quirks
 * (such as lack of support for `new File([blob])`), revokes object URLs, and always
 * falls back to the original file upon any unexpected canvas or decoding failure.
 */

const SUPPORTED_IMAGE_EXTENSIONS = [
  "jpg",
  "jpeg",
  "png",
  "webp",
  "gif",
  "bmp",
  "heic",
  "heif",
];

export const isImageFile = (file) => {
  if (!file) return false;
  if (file.type && file.type.startsWith("image/")) return true;
  const name = file.name || "";
  const ext = name.split(".").pop()?.toLowerCase();
  return SUPPORTED_IMAGE_EXTENSIONS.includes(ext);
};

export const safeCompressImage = async (
  file,
  {
    maxDimension = 1600,
    quality = 0.82,
    thresholdBytes = 2 * 1024 * 1024, // only compress if > 2MB
    timeoutMs = 3500,
  } = {}
) => {
  if (!file) return file;

  // If not an image or already smaller than threshold, return original as-is
  if (!isImageFile(file) || (file.size && file.size <= thresholdBytes)) {
    return file;
  }

  // If running in an environment without DOM/Canvas support (e.g. SSR or test), return file
  if (typeof window === "undefined" || !window.HTMLCanvasElement) {
    return file;
  }

  return new Promise((resolve) => {
    let settled = false;
    let objectUrl = null;
    let timer = null;

    const finalize = (resultFile) => {
      if (settled) return;
      settled = true;
      if (timer) clearTimeout(timer);
      if (objectUrl) {
        try {
          URL.revokeObjectURL(objectUrl);
        } catch {
          // ignore cleanup error
        }
      }
      resolve(resultFile || file);
    };

    // Hard fallback timeout: never let compression hang the UI
    timer = setTimeout(() => {
      console.warn("safeCompressImage timed out, using original file");
      finalize(file);
    }, timeoutMs);

    try {
      objectUrl = URL.createObjectURL(file);
      const img = new Image();

      // Ensure cross-origin handling doesn't block local blob reading
      img.crossOrigin = "anonymous";

      img.onload = () => {
        try {
          let { naturalWidth: width, naturalHeight: height } = img;
          if (!width || !height) {
            width = img.width;
            height = img.height;
          }

          if (!width || !height) {
            finalize(file);
            return;
          }

          if (width > maxDimension || height > maxDimension) {
            if (width > height) {
              height = Math.round((height * maxDimension) / width);
              width = maxDimension;
            } else {
              width = Math.round((width * maxDimension) / height);
              height = maxDimension;
            }
          }

          const canvas = document.createElement("canvas");
          canvas.width = width;
          canvas.height = height;

          const ctx = canvas.getContext("2d", { alpha: false });
          if (!ctx) {
            finalize(file);
            return;
          }

          // Fill white background for potential transparent PNGs converted to JPEG
          ctx.fillStyle = "#FFFFFF";
          ctx.fillRect(0, 0, width, height);
          ctx.drawImage(img, 0, 0, width, height);

          canvas.toBlob(
            (blob) => {
              try {
                if (!blob || (file.size && blob.size >= file.size)) {
                  // Compression did not yield a smaller file or failed
                  finalize(file);
                  return;
                }

                const originalName = file.name || "image.jpg";
                const baseName = originalName.replace(/\.[^/.]+$/, "");
                const newFileName = `${baseName}.jpg`;

                let processedFile = null;

                // Try modern File constructor first
                try {
                  processedFile = new File([blob], newFileName, {
                    type: "image/jpeg",
                    lastModified: Date.now(),
                  });
                } catch {
                  // Fallback for iOS Safari WebKit where `new File([blob])` throws
                  try {
                    blob.name = newFileName;
                    blob.lastModifiedDate = new Date();
                  } catch {
                    // ignore if read-only
                  }
                  processedFile = blob;
                }

                finalize(processedFile || file);
              } catch (blobErr) {
                console.warn("toBlob processing exception, using original:", blobErr);
                finalize(file);
              }
            },
            "image/jpeg",
            quality
          );
        } catch (canvasErr) {
          console.warn("Canvas drawing exception, using original:", canvasErr);
          finalize(file);
        }
      };

      img.onerror = () => {
        console.warn("Image element decoding error, using original file");
        finalize(file);
      };

      img.src = objectUrl;
    } catch (initErr) {
      console.warn("safeCompressImage initialization error, using original:", initErr);
      finalize(file);
    }
  });
};
