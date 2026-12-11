"use client";

import Link from "next/link";
import { useRouter } from "next/navigation";
import { useEffect, useState } from "react";
import PageHeader from "@/components/common/PageHeader";
import ProfileForm from "@/components/patient/ProfileForm";
import { ApiRequestError, apiGet } from "@/lib/api";
import type { CustomerProfile } from "@/lib/profile-validation";

export default function PatientProfilePage() {
  const router = useRouter();
  const [profile, setProfile] = useState<CustomerProfile | null>(null);
  const [loading, setLoading] = useState(true);
  const [loadError, setLoadError] = useState("");
  const [requiresSignIn, setRequiresSignIn] = useState(false);
  const [reloadNonce, setReloadNonce] = useState(0);

  useEffect(() => {
    let cancelled = false;

    async function fetchProfile() {
      try {
        const data = await apiGet<CustomerProfile>("/customers/me/profile");
        if (!cancelled) {
          setProfile(data);
          setLoadError("");
          setRequiresSignIn(false);
        }
      } catch (requestError) {
        if (!cancelled) {
          if (requestError instanceof ApiRequestError && requestError.status === 401) {
            setRequiresSignIn(true);
            setLoadError("Your session has expired. Please sign in again.");
          } else {
            setLoadError(
              requestError instanceof Error
                ? requestError.message
                : "Unable to load your profile. Please try again.",
            );
          }
          setProfile(null);
        }
      } finally {
        if (!cancelled) {
          setLoading(false);
        }
      }
    }

    void fetchProfile();
    return () => {
      cancelled = true;
    };
  }, [reloadNonce]);

  function handleRetry() {
    setLoading(true);
    setLoadError("");
    setRequiresSignIn(false);
    setReloadNonce((current) => current + 1);
  }

  return (
    <div className="dashboard-section">
      <PageHeader
        title="My Profile"
        description="View and update your personal details securely. Personal fields are encrypted at rest."
      />

      <section className="profile-card" aria-label="Patient profile details">
        {loading ? (
          <p className="profile-status" role="status">
            Loading your profile...
          </p>
        ) : loadError ? (
          <div className="profile-state" role="alert">
            <p className="auth-error">{loadError}</p>
            <div className="profile-actions">
              {requiresSignIn ? (
                <Link href="/login" className="primary-button">
                  Sign In
                </Link>
              ) : (
                <button
                  type="button"
                  className="primary-button"
                  onClick={handleRetry}
                >
                  Try Again
                </button>
              )}
            </div>
          </div>
        ) : profile ? (
          <ProfileForm
            initialProfile={profile}
            onSaved={(updatedProfile) => {
              setProfile(updatedProfile);
              router.refresh();
            }}
          />
        ) : (
          <p className="profile-status" role="status">
            No profile information is available for this account.
          </p>
        )}
      </section>
    </div>
  );
}
