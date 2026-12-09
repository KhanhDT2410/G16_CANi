/**
 * Constants & cấu hình cho Quản lý Kỹ năng (Admin Skills)
 */

export const DEFAULT_SKILL_CATEGORIES = [
  'F&B',
  'Guest Services',
  'Logistics',
  'Marketing',
  'Operations',
  'Security',
  'Technical',
  'Khác',
];

export const SKILL_CATEGORY_LABELS = {
  'F&B': 'Ẩm thực & Pha chế',
  'Guest Services': 'Đón tiếp & Dịch vụ khách hàng',
  'Logistics': 'Hậu cần & Vận chuyển',
  'Marketing': 'Tiếp thị & Sự kiện',
  'Operations': 'Vận hành',
  'Security': 'An ninh & Bảo vệ',
  'Technical': 'Kỹ thuật',
  'Khác': 'Khác',
};

export const getSkillCategoryLabel = (category) => {
  if (!category) return 'Khác';
  return SKILL_CATEGORY_LABELS[category] || category;
};

export const CATEGORY_COLOR_MAP = {
  'F&B': { bg: '#ffffff', text: '#b45309', border: '#d1d5db' },
  'Guest Services': { bg: '#ffffff', text: '#1d4ed8', border: '#d1d5db' },
  'Logistics': { bg: '#ffffff', text: '#475569', border: '#d1d5db' },
  'Marketing': { bg: '#ffffff', text: '#be185d', border: '#d1d5db' },
  'Operations': { bg: '#ffffff', text: '#7e22ce', border: '#d1d5db' },
  'Security': { bg: '#ffffff', text: '#b91c1c', border: '#d1d5db' },
  'Technical': { bg: '#ffffff', text: '#1d4ed8', border: '#d1d5db' },
};
