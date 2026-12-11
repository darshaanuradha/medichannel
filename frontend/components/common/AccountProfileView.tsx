import Link from "next/link";
import AppIcon from "@/components/common/AppIcon";
import PageHeader from "@/components/common/PageHeader";
import {
    getUserDisplayName,
    getUserInitials,
    roleHome,
    type CurrentUser,
} from "@/lib/auth-contract";

interface AccountProfileViewProps {
    user: CurrentUser;
    portalTitle: string;
    description: string;
}

export default function AccountProfileView({
    user,
    portalTitle,
    description,
}: AccountProfileViewProps) {
    const displayName = getUserDisplayName(user);
    const homeHref = roleHome[user.role];

    return (
        <>
            <PageHeader title="My Profile" description={description} />

            <section className="adm-card" aria-label="Account profile details">
                <div className="adm-card-header">
                    <div style={{ display: "flex", alignItems: "center", gap: "14px" }}>
                        <div
                            className="user-avatar"
                            style={{ width: "48px", height: "48px", fontSize: "16px", fontWeight: 700 }}
                            aria-hidden="true"
                        >
                            {displayName ? (
                                getUserInitials(displayName)
                            ) : (
                                <AppIcon name="profile" size={22} />
                            )}
                        </div>
                        <div>
                            <span className="adm-card-kicker">{portalTitle}</span>
                            <h3>{displayName ?? user.role}</h3>
                        </div>
                    </div>
                    <Link href={homeHref} className="adm-card-link">
                        <span>Back to Dashboard</span>
                        <AppIcon name="arrow-right" size={14} />
                    </Link>
                </div>

                <dl className="detail-grid">
                    {displayName && (
                        <div>
                            <dt>Account Name</dt>
                            <dd>{displayName}</dd>
                        </div>
                    )}
                    <div>
                        <dt>Role</dt>
                        <dd>{user.role}</dd>
                    </div>
                    <div>
                        <dt>Account ID</dt>
                        <dd>#{user.userId}</dd>
                    </div>
                    <div>
                        <dt>Portal Access</dt>
                        <dd>{portalTitle}</dd>
                    </div>
                </dl>
            </section>
        </>
    );
}
