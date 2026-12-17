export const DEFAULT_SHIFT_RECRUITMENT_RADIUS_KM = 5;

export function resolveShiftRecruitmentRadius(value) {
  const radius = Number(value);
  return Number.isFinite(radius) && radius >= 1
    ? radius
    : DEFAULT_SHIFT_RECRUITMENT_RADIUS_KM;
}
