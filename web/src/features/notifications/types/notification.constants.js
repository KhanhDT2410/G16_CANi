import {
  AlertTriangle,
  Bell,
  Briefcase,
  CalendarClock,
  CreditCard,
  Info,
  LifeBuoy,
  Mail,
  MessageSquare,
  ShieldAlert,
  Siren,
  Star,
  Users,
} from 'lucide-react';

/**
 * Cấu hình hiển thị theo từng loại thông báo nghiệp vụ (SRS UC-117)
 */
export const NOTIFICATION_TYPE_CONFIG = {
  PROPOSAL: {
    label: 'Lời mời nhận ca',
    Icon: Mail,
    badgeClass: 'notif-type-proposal',
  },
  ASSIGNMENT: {
    label: 'Ca làm việc',
    Icon: Briefcase,
    badgeClass: 'notif-type-assignment',
  },
  REMINDER: {
    label: 'Nhắc nhở ca làm',
    Icon: CalendarClock,
    badgeClass: 'notif-type-reminder',
  },
  PAYMENT: {
    label: 'Thanh toán & Gói',
    Icon: CreditCard,
    badgeClass: 'notif-type-payment',
  },
  DISPUTE: {
    label: 'Tranh chấp khiếu nại',
    Icon: AlertTriangle,
    badgeClass: 'notif-type-dispute',
  },
  RATING: {
    label: 'Đánh giá & Uy tín',
    Icon: Star,
    badgeClass: 'notif-type-rating',
  },
  SYSTEM: {
    label: 'Hệ thống',
    Icon: Info,
    badgeClass: 'notif-type-system',
  },
  GROUP: {
    label: 'Nhóm nhân sự',
    Icon: Users,
    badgeClass: 'notif-type-group',
  },
  SUPPORT_TICKET: {
    label: 'Phiếu hỗ trợ',
    Icon: LifeBuoy,
    badgeClass: 'notif-type-ticket',
  },
  RS_APPEAL: {
    label: 'Kháng cáo điểm uy tín',
    Icon: ShieldAlert,
    badgeClass: 'notif-type-appeal',
  },
  EMERGENCY: {
    label: 'Điều phối khẩn cấp',
    Icon: Siren,
    badgeClass: 'notif-type-emergency',
  },
  CHAT_MESSAGE: {
    label: 'Tin nhắn trực tiếp',
    Icon: MessageSquare,
    badgeClass: 'notif-type-chat',
  },
  DEFAULT: {
    label: 'Thông báo',
    Icon: Bell,
    badgeClass: 'notif-type-system',
  },
};

/**
 * Kiểm tra xem thông báo có thuộc sự kiện Emergency Dispatch hay không (Ticket EO-011)
 */
export const isEmergencyNotification = (notification) => {
  if (!notification) return false;
  const title = String(notification.title || '').toUpperCase();
  if (
    title.includes('KHẨN CẤP') ||
    title.includes('CỨU TRỢ') ||
    title.includes('EMERGENCY')
  ) {
    return true;
  }
  let parsedData = {};
  if (notification.data) {
    try {
      parsedData = typeof notification.data === 'string' ? JSON.parse(notification.data) : notification.data;
    } catch {
      // ignore
    }
  }
  const type = String(parsedData?.type || '').toUpperCase();
  return type.startsWith('EMERGENCY') || type === 'UNDERSTAFFED_NEAR_START';
};

/**
 * Kiểm tra xem thông báo có phải tin nhắn trực tiếp EO <-> Worker hay không
 */
export const isChatNotification = (notification) => {
  if (!notification) return false;
  if (String(notification.referenceType || '').toUpperCase() === 'CHAT_MESSAGE') {
    return true;
  }
  let parsedData = {};
  if (notification.data) {
    try {
      parsedData = typeof notification.data === 'string' ? JSON.parse(notification.data) : notification.data;
    } catch {
      // ignore
    }
  }
  return String(parsedData?.type || '').toUpperCase() === 'CHAT_MESSAGE';
};

/**
 * Định dạng thời gian tương đối thân thiện bằng tiếng Việt
 */
export const formatRelativeTime = (dateInput) => {
  if (!dateInput) return '';
  const date = new Date(dateInput);
  if (isNaN(date.getTime())) return '';

  const now = new Date();
  const diffInSeconds = Math.floor((now.getTime() - date.getTime()) / 1000);

  if (diffInSeconds < 0) return 'Vừa xong';
  if (diffInSeconds < 60) return 'Vừa xong';
  const diffInMinutes = Math.floor(diffInSeconds / 60);
  if (diffInMinutes < 60) return `${diffInMinutes} phút trước`;
  const diffInHours = Math.floor(diffInMinutes / 60);
  if (diffInHours < 24) return `${diffInHours} giờ trước`;
  const diffInDays = Math.floor(diffInHours / 24);
  if (diffInDays < 7) return `${diffInDays} ngày trước`;

  const day = String(date.getDate()).padStart(2, '0');
  const month = String(date.getMonth() + 1).padStart(2, '0');
  const year = date.getFullYear();
  const hours = String(date.getHours()).padStart(2, '0');
  const minutes = String(date.getMinutes()).padStart(2, '0');
  return `${day}/${month}/${year} ${hours}:${minutes}`;
};
