import type { CustomerAppointmentSummary } from "@/lib/customer-appointments";
import type { CustomerNotification } from "@/lib/customer-notifications";

export interface CustomerDashboardData {
  totalAppointments: number;
  upcomingAppointments: number;
  completedAppointments: number;
  cancelledAppointments: number;
  consultedDoctors: number;
  unreadNotifications: number;
  upcomingPreview: CustomerAppointmentSummary[];
  recentAppointments: CustomerAppointmentSummary[];
  recentNotifications: CustomerNotification[];
}
