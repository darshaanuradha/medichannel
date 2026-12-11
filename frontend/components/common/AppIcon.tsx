import {
    Activity,
    AlertTriangle,
    ArrowLeft,
    ArrowRight,
    Award,
    BadgeCheck,
    Banknote,
    BarChart3,
    Bell,
    Building2,
    CalendarCheck,
    CalendarClock,
    CalendarDays,
    CalendarX2,
    CheckCircle2,
    ChevronRight,
    ClipboardList,
    Clock,
    CreditCard,
    DoorOpen,
    Eye,
    EyeOff,
    FileText,
    HeartPulse,
    History,
    KeyRound,
    LayoutDashboard,
    LogOut,
    Megaphone,
    Menu,
    MessageSquareHeart,
    MessagesSquare,
    Play,
    RefreshCw,
    Send,
    ShieldCheck,
    Square,
    Star,
    Stethoscope,
    TrendingUp,
    UserCircle2,
    UserCog,
    UserPlus,
    UserRoundCheck,
    Users,
    UserX,
    Video,
    Wallet,
    X,
    type LucideIcon,
} from "lucide-react";

export const APP_ICONS = {
    activity: Activity,
    "alert-triangle": AlertTriangle,
    "arrow-left": ArrowLeft,
    "arrow-right": ArrowRight,
    award: Award,
    "badge-check": BadgeCheck,
    banknote: Banknote,
    reports: BarChart3,
    bell: Bell,
    building: Building2,
    appointments: CalendarCheck,
    "calendar-clock": CalendarClock,
    calendar: CalendarDays,
    "calendar-x": CalendarX2,
    "check-circle": CheckCircle2,
    "chevron-right": ChevronRight,
    reception: ClipboardList,
    clock: Clock,
    "credit-card": CreditCard,
    rooms: DoorOpen,
    eye: Eye,
    "eye-off": EyeOff,
    "file-text": FileText,
    "heart-pulse": HeartPulse,
    history: History,
    "key-round": KeyRound,
    dashboard: LayoutDashboard,
    logout: LogOut,
    notices: Megaphone,
    menu: Menu,
    feedback: MessageSquareHeart,
    chat: MessagesSquare,
    play: Play,
    "refresh-cw": RefreshCw,
    send: Send,
    "shield-check": ShieldCheck,
    square: Square,
    star: Star,
    stethoscope: Stethoscope,
    "trending-up": TrendingUp,
    profile: UserCircle2,
    "user-cog": UserCog,
    "user-plus": UserPlus,
    doctors: UserRoundCheck,
    users: Users,
    "user-x": UserX,
    video: Video,
    wallet: Wallet,
    close: X,
} as const satisfies Record<string, LucideIcon>;

export type IconName = keyof typeof APP_ICONS;

export function isIconName(value: unknown): value is IconName {
    return typeof value === "string" && value in APP_ICONS;
}

interface AppIconProps {
    name: IconName;
    size?: number;
    strokeWidth?: number;
    className?: string;
}

export default function AppIcon({
    name,
    size = 18,
    strokeWidth = 1.85,
    className,
}: AppIconProps) {
    const IconComponent = APP_ICONS[name];
    return (
        <IconComponent
            size={size}
            strokeWidth={strokeWidth}
            className={className ? `mc-icon ${className}` : "mc-icon"}
            aria-hidden="true"
        />
    );
}

interface BrandMarkProps {
    light?: boolean;
    size?: "sm" | "md";
}

export function BrandMark({ light = false, size = "md" }: BrandMarkProps) {
    const iconPx = size === "sm" ? 17 : 18;
    return (
        <span
            className={light ? "mc-brand-mark mc-brand-mark-light" : "mc-brand-mark"}
            aria-hidden="true"
        >
            <svg
                width={iconPx}
                height={iconPx}
                viewBox="0 0 24 24"
                fill="none"
                aria-hidden="true"
            >
                <rect x="9.75" y="3.5" width="4.5" height="17" rx="1.6" fill="currentColor" />
                <rect x="3.5" y="9.75" width="17" height="4.5" rx="1.6" fill="currentColor" />
            </svg>
        </span>
    );
}

interface StarRatingProps {
    rating: number;
    max?: number;
    size?: number;
    showLabel?: boolean;
}

export function StarRating({
    rating,
    max = 5,
    size = 14,
    showLabel = false,
}: StarRatingProps) {
    const filled = Math.min(Math.max(Math.round(rating), 0), max);
    return (
        <span
            className="mc-star-rating"
            aria-label={`${filled} out of ${max} stars`}
            title={`${rating} / ${max}`}
        >
            {Array.from({ length: max }, (_, idx) => {
                const active = idx < filled;
                return (
                    <Star
                        key={idx}
                        size={size}
                        strokeWidth={1.85}
                        className={active ? "mc-star-filled" : "mc-star-empty"}
                        fill={active ? "currentColor" : "none"}
                        aria-hidden="true"
                    />
                );
            })}
            {showLabel && <span className="mc-star-label">{rating} / {max}</span>}
        </span>
    );
}
