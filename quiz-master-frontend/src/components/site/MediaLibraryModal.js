import React, { useRef, useState } from "react";
import { toast } from "react-toastify";
import Modal from "../ui/Modal";
import Button from "../ui/Button";
import CollectionView from "../ui/CollectionView";
import siteContentServices from "../../services/siteContentServices";
import useCursorList from "../../lib/useCursorList";
import { checkImageFile, IMAGE_RULES } from "../../content/siteContentSchema";

/**
 * Media library: cursor-paged grid of uploaded images, with upload. Calls onSelect(storageKey) when one is chosen.
 * Defaults to the website media library; pass listMedia / uploadMedia for another library (the creator's own images).
 */
const MediaLibraryModal = ({ open, onClose, onSelect, listMedia = siteContentServices.listMedia, uploadMedia = siteContentServices.uploadMedia, title = "Media library", emptyText = "Upload your first image to use it on the website." }) => {
  const { items, loading, error, hasMore, loadMore, setItems } = useCursorList(listMedia, {}, { limit: 24, enabled: open });
  const [uploading, setUploading] = useState(false);
  const [problem, setProblem] = useState(null);
  const input = useRef(null);

  const onFile = async (e) => {
    const file = e.target.files && e.target.files[0];
    e.target.value = "";
    if (!file) return;
    const precheck = checkImageFile(file);
    setProblem(precheck);
    if (precheck) return;
    setUploading(true);
    try {
      const media = await uploadMedia(file);
      setItems((old) => [media, ...old]);
      toast.success("Image uploaded", { position: "top-center" });
      onSelect(media.storageKey);
    } catch (err) {
      setProblem((err.api && err.api.message) || "Upload failed");
    } finally {
      setUploading(false);
    }
  };

  const columns = [
    { key: "preview", header: "Image", render: (m) => <img src={m.url} alt="" loading="lazy" className="h-12 w-16 rounded-qm object-cover" /> },
    { key: "name", header: "Name", render: (m) => <span className="font-semibold">{m.originalName}</span> },
    { key: "size", header: "Size", render: (m) => (m.width && m.height ? `${m.width} x ${m.height}` : "-") },
    { key: "actions", header: "Use", render: (m) => <Button size="sm" variant="secondary" aria-label={`Use image ${m.originalName}`} onClick={() => onSelect(m.storageKey)}>Use image</Button> },
  ];

  return (
    <Modal open={open} title={title} onClose={onClose} wide labelledBy="qm-media-title">
      <div className="mb-qm-4 flex flex-wrap items-center gap-qm-3">
        <input ref={input} type="file" accept="image/png,image/jpeg,image/webp" className="sr-only" id="qm-media-file" onChange={onFile} aria-label="Upload an image" />
        <Button loading={uploading} onClick={() => input.current && input.current.click()}>Upload new image</Button>
        <span className="text-sm text-qm-muted-text">{IMAGE_RULES}</span>
      </div>
      {problem && <p role="alert" className="mb-qm-3 font-semibold text-qm-danger">{problem}</p>}
      <CollectionView
        storageKey="media-library"
        defaultView="grid"
        caption="Images"
        columns={columns}
        items={items}
        getKey={(m) => m.id}
        loading={loading}
        error={error}
        hasMore={hasMore}
        onLoadMore={loadMore}
        emptyTitle="No images yet"
        emptyText={emptyText}
        renderCard={(m) => (
          <button type="button" onClick={() => onSelect(m.storageKey)} className="block w-full rounded-qm border border-qm-border p-qm-2 text-left hover:border-qm-primary-600">
            <img src={m.url} alt="" loading="lazy" className="h-28 w-full rounded-qm object-cover" />
            <span className="mt-1 block truncate text-sm font-semibold">{m.originalName}</span>
            <span className="block text-xs text-qm-muted-text">{m.width && m.height ? `${m.width} x ${m.height}` : ""}</span>
          </button>
        )}
      />
    </Modal>
  );
};
export default MediaLibraryModal;
