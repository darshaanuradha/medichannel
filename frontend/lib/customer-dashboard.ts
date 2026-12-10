export interface CustomerDashboardAppointment {
  appointmentId: number;
  bookingReference: string;
  sessionId: number;
  doctorId: number;
  doctorName: string;
  specialisationName: string;
  sessionDate: string;
  startTime: string;
  endTime: string;
  sessionType: string;
  roomNumber?: string | null;
  roomLocation?: string | null;
  appointmentNumber: number;
  estimatedTime: string;
  estimatedDateTime: string;
  fee: number;
  status: string;
  paymentStatus: string;
  sessionStatus: string;
  delayMinutes: number;
  nowServingNumber?: number | null;
  patientsAhead?: number | null;
  bookedAt: string;
  cancelledAt?: string | null;
}

export interface CustomerDashboardNotification {
  notificationId: number;
  notificationType: string;
  message: string;
  read: boolean;
  createdAt: string;
}

export interface CustomerDashboardData {
  totalAppointments: number;
  upcomingAppointments: number;
  completedAppointments: number;
  cancelledAppointments: number;
  consultedDoctors: number;
  unreadNotifications: number;
  upcomingPreview: CustomerDashboardAppointment[];
  recentAppointments: CustomerDashboardAppointment[];
  recentNotifications: CustomerDashboardNotification[];
}
