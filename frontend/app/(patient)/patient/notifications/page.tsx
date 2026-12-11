import PageHeader from "@/components/common/PageHeader";
import NotificationsInboxView from "@/components/patient/NotificationsInboxView";

export default function PatientNotificationsPage() {
  return (
    <>
      <PageHeader
        title="Notifications"
        description="Live queue alerts, session schedule changes, and online consultation notifications sent to your account."
      />
      <NotificationsInboxView />
    </>
  );
}
