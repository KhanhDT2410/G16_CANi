/**
 * Single Source of Truth cho 2 trục độc lập trên Web EO CANi:
 * 1) 7 Hạng năng lực theo điểm SP (SkillTier: Khởi đầu -> Tinh anh)
 * 2) 3 Mức xác minh bằng chứng (VerificationTier: Tự khai báo / Chứng chỉ AI / Chứng minh qua ca làm)
 */

export const TIER_TITLE_VI = {
  STARTER: 'Khởi đầu',
  BRONZE: 'Đồng',
  SILVER: 'Bạc',
  GOLD: 'Vàng',
  PLATINUM: 'Bạch kim',
  DIAMOND: 'Kim cương',
  MASTER: 'Tinh anh',
};

const SKILL_TIER_STYLE = {
  STARTER: { color: '#0284c7', bg: '#e0f2fe' },
  BRONZE: { color: '#b45309', bg: '#ffedd5' },
  SILVER: { color: '#475569', bg: '#f1f5f9' },
  GOLD: { color: '#d97706', bg: '#fef3c7' },
  PLATINUM: { color: '#0f766e', bg: '#ccfbf1' },
  DIAMOND: { color: '#0e7490', bg: '#cffafe' },
  MASTER: { color: '#6d28d9', bg: '#f3e8ff' },
};

/**
 * 2 mức Hard Filter khi EO tạo ca (bỏ PLATFORM_PROVEN để tránh lỗi chết thanh khoản matching;
 * nhân sự đạt PLATFORM_PROVEN đương nhiên vượt qua mốc AI_DOCUMENT và được cộng Soft Boost 1.0).
 */
export const VERIFICATION_TIER_OPTIONS = [
  { value: 'SELF_DECLARED', label: 'Có kỹ năng (chấp nhận tự khai)' },
  { value: 'AI_DOCUMENT', label: 'Đã xác thực (Chứng chỉ AI / Thực chiến)' },
];

export const getSkillTierInfo = (skillTier) => {
  const code = (skillTier || 'STARTER').toUpperCase();
  const tierName = TIER_TITLE_VI[code] || 'Khởi đầu';
  const style = SKILL_TIER_STYLE[code] || SKILL_TIER_STYLE.STARTER;
  return {
    code,
    tierName,
    label: `Hạng ${tierName}`,
    color: style.color,
    bg: style.bg,
  };
};

export const getDevelopmentLevelInfo = (skillTier) => {
  const info = getSkillTierInfo(skillTier);
  return {
    code: info.code,
    label: info.label,
    tierName: info.tierName,
    color: info.color,
    bg: info.bg,
  };
};

export const formatDevelopmentAndRank = (skillTier) => {
  return getSkillTierInfo(skillTier).label;
};

export const getVerificationTierInfo = (verificationTier) => {
  switch ((verificationTier || 'SELF_DECLARED').toUpperCase()) {
    case 'PLATFORM_PROVEN':
      return { label: 'Đã chứng minh qua ca làm', color: '#047857', bg: '#ecfdf5', border: '#a7f3d0' };
    case 'AI_DOCUMENT':
      return { label: 'Đã xác thực tài liệu', color: '#0369a1', bg: '#e0f2fe', border: '#bae6fd' };
    case 'SELF_DECLARED':
    default:
      return { label: 'Tự khai báo', color: '#475569', bg: '#f1f5f9', border: '#cbd5e1' };
  }
};

export const normalizeVietnameseText = (str = '') => {
  return String(str)
    .normalize('NFD')
    .replace(/[\u0300-\u036f]/g, '')
    .replace(/đ/g, 'd')
    .replace(/Đ/g, 'd')
    .toLowerCase()
    .replace(/[^a-z0-9\s]/g, ' ')
    .replace(/\s+/g, ' ')
    .trim();
};

const NEGATION_PATTERN = /(^|\s)(khong can|khong yeu cau|khong phai)(\s|$)/;

const JOB_ALIAS_HINTS = {
  'phuc vu ban': ['phuc vu ban', 'phuc vu tiec', 'phuc vu', 'chay ban', 'waiter', 'waitress'],
  'phu bep': ['phu bep', 'kitchen'],
  'pha che': ['pha che', 'bartender', 'barista'],
  'thu ngan': ['thu ngan', 'cashier'],
  'le tan': ['le tan', 'check in', 'checkin', 'don khach'],
  'dieu phoi su kien': ['dieu phoi su kien', 'dieu phoi', 'coordinator'],
  'ky thuat am thanh': ['ky thuat am thanh', 'am thanh', 'anh sang', 'sound', 'lighting'],
  'bao ve': ['bao ve', 'an ninh', 'security'],
  'hau can': ['hau can', 'setup', 'logistics'],
  'pg': ['pg', 'pb'],
  'an toan ve sinh thuc pham': ['an toan ve sinh thuc pham', 'atvstp'],
};

const matchesWholePhrase = (text, phrase) => {
  if (!text || !phrase) return false;
  if (text === phrase) return true;
  const escaped = phrase.replace(/[.*+?^${}()|[\]\\]/g, '\\$&');
  return new RegExp(`(^|\\s)${escaped}(\\s|$)`).test(text);
};

/**
 * Tìm các Skill chuẩn đang active phù hợp với vị trí công việc hoặc chuỗi tìm kiếm.
 */
export const suggestSkillsForQuery = (query, taxonomy = []) => {
  const list = Array.isArray(taxonomy) ? taxonomy.filter((s) => s && s.skillId && s.isActive !== false) : [];
  const qNorm = normalizeVietnameseText(query);
  if (!qNorm) return [];

  const matched = [];
  const seen = new Set();

  for (const sk of list) {
    const skNorm = normalizeVietnameseText(sk.name);
    const primarySeg = normalizeVietnameseText(String(sk.name || '').split(/[/(]/, 1)[0]);
    if (!skNorm) continue;
    if (skNorm === qNorm || (primarySeg && primarySeg === qNorm)) {
      if (!seen.has(sk.skillId)) {
        seen.add(sk.skillId);
        matched.push(sk);
      }
    }
  }

  if (!NEGATION_PATTERN.test(qNorm)) {
    for (const sk of list) {
      if (seen.has(sk.skillId)) continue;
      const skNorm = normalizeVietnameseText(sk.name);
      for (const [key, hints] of Object.entries(JOB_ALIAS_HINTS)) {
        if (skNorm.includes(key) && hints.some((h) => matchesWholePhrase(qNorm, h))) {
          seen.add(sk.skillId);
          matched.push(sk);
          break;
        }
      }
    }
  }

  return matched;
};

/**
 * Tự động suy luận kỹ năng tích lũy +20 SP cho ca (khớp logic Backend EoEventService):
 * 1) Khớp jobType với Taxonomy chuẩn
 * 2) Fallback sang requiredSkills[0] nếu jobType tự do không khớp alias nào
 */
export const resolveAutoPerformedSkill = (jobType, requiredSkills = [], taxonomy = []) => {
  const active = Array.isArray(taxonomy) ? taxonomy.filter((s) => s && s.skillId && s.isActive !== false) : [];
  if (active.length === 0) return null;

  const byJob = suggestSkillsForQuery(jobType, active);
  if (byJob.length > 0) {
    return byJob[0];
  }

  const reqIds = Array.isArray(requiredSkills) ? requiredSkills.filter(Boolean) : [];
  if (reqIds.length > 0) {
    return active.find((sk) => sk.skillId === reqIds[0]) || null;
  }
  return null;
};
