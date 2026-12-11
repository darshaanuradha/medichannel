"use client";

import { useCallback, useEffect, useState, type FormEvent } from "react";
import { useRouter } from "next/navigation";
import {
  createSpecialisation,
  extractManagerApiError,
  listSpecialisations,
  updateSpecialisation,
  updateSpecialisationStatus,
  type ManagerSpecialisation,
} from "@/lib/manager-api";

export default function ManagerSpecialisationsPanel() {
  const router = useRouter();
  const [items, setItems] = useState<ManagerSpecialisation[]>([]);
  const [page, setPage] = useState(0);
  const [totalPages, setTotalPages] = useState(0);
  const [search, setSearch] = useState("");
  const [activeFilter, setActiveFilter] = useState<"all" | "active" | "inactive">("all");
  const [loading, setLoading] = useState(true);
  const [saving, setSaving] = useState(false);
  const [error, setError] = useState("");
  const [fieldErrors, setFieldErrors] = useState<Record<string, string>>({});
  const [notice, setNotice] = useState("");

  const [editingId, setEditingId] = useState<number | null>(null);
  const [name, setName] = useState("");
  const [description, setDescription] = useState("");

  const loadSpecialisations = useCallback(async () => {
    setLoading(true);
    setError("");
    try {
      const response = await listSpecialisations({
        page,
        size: 20,
        active: activeFilter === "all" ? undefined : activeFilter === "active",
        search: search.trim() || undefined,
      });
      setItems(response.content);
      setTotalPages(response.totalPages);
    } catch (err) {
      const info = extractManagerApiError(err, "Unable to load specialisations.");
      if (info.unauthorized) {
        router.replace("/login");
        router.refresh();
        return;
      }
      setError(info.message);
    } finally {
      setLoading(false);
    }
  }, [activeFilter, page, router, search]);

  useEffect(() => {
    let active = true;
    async function fetchSpecialisations() {
      try {
        const response = await listSpecialisations({
          page,
          size: 20,
          active: activeFilter === "all" ? undefined : activeFilter === "active",
          search: search.trim() || undefined,
        });
        if (!active) return;
        setError("");
        setItems(response.content);
        setTotalPages(response.totalPages);
      } catch (err) {
        if (!active) return;
        const info = extractManagerApiError(err, "Unable to load specialisations.");
        if (info.unauthorized) {
          router.replace("/login");
          router.refresh();
          return;
        }
        setError(info.message);
      } finally {
        if (active) {
          setLoading(false);
        }
      }
    }
    void fetchSpecialisations();
    return () => {
      active = false;
    };
  }, [activeFilter, page, router, search]);

  async function handleSubmit(event: FormEvent<HTMLFormElement>) {
    event.preventDefault();
    const trimmedName = name.trim();
    if (!trimmedName) {
      setFieldErrors({ name: "Specialisation name is required." });
      setError("Please correct the highlighted fields.");
      return;
    }
    setSaving(true);
    setError("");
    setFieldErrors({});
    setNotice("");
    try {
      const payload = {
        name: trimmedName,
        description: description.trim() || null,
      };
      if (editingId !== null) {
        await updateSpecialisation(editingId, payload);
        setNotice("Specialisation updated.");
      } else {
        await createSpecialisation({ ...payload, active: true });
        setNotice("Specialisation created.");
      }
      setEditingId(null);
      setName("");
      setDescription("");
      setFieldErrors({});
      await loadSpecialisations();
    } catch (err) {
      const info = extractManagerApiError(err, "Unable to save specialisation.");
      if (info.unauthorized) {
        router.replace("/login");
        router.refresh();
        return;
      }
      setError(info.message);
      if (Object.keys(info.fieldErrors).length > 0) {
        setFieldErrors(info.fieldErrors);
      }
    } finally {
      setSaving(false);
    }
  }

  async function handleToggleActive(spec: ManagerSpecialisation) {
    setSaving(true);
    setError("");
    setNotice("");
    try {
      await updateSpecialisationStatus(spec.id, !spec.active);
      setNotice(`Specialisation "${spec.name}" ${spec.active ? "deactivated" : "activated"}.`);
      await loadSpecialisations();
    } catch (err) {
      const info = extractManagerApiError(err, "Unable to update status.");
      if (info.unauthorized) {
        router.replace("/login");
        router.refresh();
        return;
      }
      setError(info.message);
    } finally {
      setSaving(false);
    }
  }

  return (
    <>
      <section className="content-panel">
        <h3>{editingId !== null ? "Edit Specialisation" : "Add Specialisation"}</h3>
        {error && (
          <p className="booking-notice booking-notice-error" role="alert" style={{ marginBottom: "12px" }}>
            {error}
          </p>
        )}
        {notice && (
          <p className="booking-notice booking-notice-success" role="status" style={{ marginBottom: "12px" }}>
            {notice}
          </p>
        )}
        <form onSubmit={(e) => void handleSubmit(e)} noValidate style={{ display: "grid", gap: "12px", maxWidth: "560px" }}>
          <label className="booking-field">
            <span>Specialisation Name</span>
            <input
              type="text"
              value={name}
              maxLength={150}
              required
              aria-invalid={Boolean(fieldErrors.name)}
              onChange={(e) => {
                setName(e.target.value);
                setFieldErrors((prev) => ({ ...prev, name: "" }));
              }}
              placeholder="e.g., Cardiology"
              disabled={saving}
            />
            {fieldErrors.name && (
              <span className="staff-create-field-error" role="alert">{fieldErrors.name}</span>
            )}
          </label>
          <label className="booking-field">
            <span>Description (optional)</span>
            <input
              type="text"
              value={description}
              maxLength={500}
              aria-invalid={Boolean(fieldErrors.description)}
              onChange={(e) => {
                setDescription(e.target.value);
                setFieldErrors((prev) => ({ ...prev, description: "" }));
              }}
              placeholder="Short clinical department description"
              disabled={saving}
            />
            {fieldErrors.description && (
              <span className="staff-create-field-error" role="alert">{fieldErrors.description}</span>
            )}
          </label>
          <div className="booking-actions">
            <button
              type="submit"
              className="booking-button booking-button-primary"
              disabled={saving}
            >
              {saving ? "Saving..." : editingId !== null ? "Update Specialisation" : "Create Specialisation"}
            </button>
            {editingId !== null && (
              <button
                type="button"
                className="booking-button"
                disabled={saving}
                onClick={() => {
                  setEditingId(null);
                  setName("");
                  setDescription("");
                }}
              >
                Cancel Edit
              </button>
            )}
          </div>
        </form>
      </section>

      <section className="content-panel">
        <div className="booking-card-heading">
          <h3>All Specialisations</h3>
          <div className="booking-actions">
            <input
              type="search"
              aria-label="Search specialisations"
              value={search}
              onChange={(e) => {
                setLoading(true);
                setError("");
                setSearch(e.target.value);
                setPage(0);
              }}
              placeholder="Search name..."
              style={{ minHeight: "38px", padding: "6px 10px", border: "1px solid var(--border)", borderRadius: "8px" }}
            />
            <select
              aria-label="Filter by status"
              value={activeFilter}
              onChange={(e) => {
                setLoading(true);
                setError("");
                setActiveFilter(e.target.value as "all" | "active" | "inactive");
                setPage(0);
              }}
              style={{ minHeight: "38px", padding: "6px 10px", border: "1px solid var(--border)", borderRadius: "8px" }}
            >
              <option value="all">All statuses</option>
              <option value="active">Active only</option>
              <option value="inactive">Inactive only</option>
            </select>
          </div>
        </div>

        {loading && <p className="booking-empty" style={{ marginTop: "12px" }}>Loading specialisations...</p>}
        {!loading && items.length === 0 && (
          <p className="booking-empty" style={{ marginTop: "12px" }}>No specialisations found.</p>
        )}

        {!loading && items.length > 0 && (
          <div className="table-scroll" style={{ marginTop: "12px" }}>
            <table>
              <thead>
                <tr>
                  <th scope="col">Name</th>
                  <th scope="col">Description</th>
                  <th scope="col">Status</th>
                  <th scope="col">Actions</th>
                </tr>
              </thead>
              <tbody>
                {items.map((spec) => (
                  <tr key={spec.id}>
                    <td>{spec.name}</td>
                    <td style={{ whiteSpace: "normal" }}>{spec.description || "—"}</td>
                    <td>{spec.active ? "Active" : "Inactive"}</td>
                    <td>
                      <div className="row-actions">
                        <button
                          type="button"
                          disabled={saving}
                          onClick={() => {
                            setEditingId(spec.id);
                            setName(spec.name);
                            setDescription(spec.description ?? "");
                            setNotice("");
                            setError("");
                          }}
                        >
                          Edit
                        </button>
                        <button
                          type="button"
                          disabled={saving}
                          onClick={() => void handleToggleActive(spec)}
                        >
                          {spec.active ? "Deactivate" : "Activate"}
                        </button>
                      </div>
                    </td>
                  </tr>
                ))}
              </tbody>
            </table>
          </div>
        )}

        {totalPages > 1 && (
          <div className="booking-pagination" style={{ marginTop: "14px" }}>
            <button
              type="button"
              disabled={loading || page === 0}
              onClick={() => setPage((p) => Math.max(0, p - 1))}
            >
              Previous
            </button>
            <span>Page {page + 1} of {totalPages}</span>
            <button
              type="button"
              disabled={loading || page + 1 >= totalPages}
              onClick={() => setPage((p) => p + 1)}
            >
              Next
            </button>
          </div>
        )}
      </section>
    </>
  );
}
