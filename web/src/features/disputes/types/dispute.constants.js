/**
 * Enums and constants for Dispute & Resolution
 */

export const DISPUTE_STATUS_CONFIG = {
  OPEN: { label: 'Mới tiếp nhận', badgeClass: 'badge-status-open' },
  INVESTIGATING: { label: 'Đang điều tra', badgeClass: 'badge-status-investigating' },
  RESOLVED: { label: 'Đã giải quyết', badgeClass: 'badge-status-resolved' },
  UNVERIFIED: { label: 'Không đủ căn cứ xác minh', badgeClass: 'badge-status-unverified' },
  ESCALATED: { label: 'Kháng nghị lên Quản trị viên', badgeClass: 'badge-status-escalated' },
  FINAL_RESOLVED: { label: 'Phán quyết cuối cùng', badgeClass: 'badge-status-final' },
};

export const DISPUTE_TYPES = {
  PAYMENT: 'PAYMENT',
  WORK_QUALITY: 'WORK_QUALITY',
  ATTENDANCE: 'ATTENDANCE',
  CONDUCT: 'CONDUCT',
  OTHER: 'OTHER',
};

export const DISPUTE_TYPE_LABELS = {
  PAYMENT: 'Tranh chấp thù lao / Tiền công',
  WORK_QUALITY: 'Chất lượng công việc',
  ATTENDANCE: 'Điểm danh / Bỏ ca / Đi trễ',
  CONDUCT: 'Hành vi / Ứng xử vi phạm',
  OTHER: 'Khác',
};

export const DISPUTE_OUTCOMES = {
  EO_FAULT: 'EO_FAULT',
  WORKER_FAULT: 'WORKER_FAULT',
  PARTIAL: 'PARTIAL',
  UNVERIFIED: 'UNVERIFIED',
  UPHOLD: 'UPHOLD',
};

export const DISPUTE_OUTCOME_LABELS = {
  EO_FAULT: 'Lỗi thuộc về Ban tổ chức',
  WORKER_FAULT: 'Lỗi thuộc về Nhân sự',
  PARTIAL: 'Lỗi từ cả hai phía',
  UNVERIFIED: 'Không đủ căn cứ xác minh',
  UPHOLD: 'Bác khiếu nại (Giữ nguyên phán quyết ban đầu)',
};

export const DISPUTE_EVIDENCE_TYPES = {
  IMAGE: 'IMAGE',
  VIDEO: 'VIDEO',
  DOCUMENT: 'DOCUMENT',
  TRANSACTION_RECORD: 'TRANSACTION_RECORD',
};

export const DISPUTE_EVIDENCE_LABELS = {
  IMAGE: 'Hình ảnh, biên lai',
  VIDEO: 'Video clip',
  DOCUMENT: 'Tài liệu, biên bản',
  TRANSACTION_RECORD: 'Bản ghi giao dịch ngân hàng',
};

export const DISPUTE_RULES = [
  {
    id: 'RULE_NO_SHOW_1',
    code: 'RULE_NO_SHOW',
    behavior: 'Đi làm trễ trên 30 phút hoặc không đến ca làm việc không có lý do bất khả kháng',
    violatingParty: 'WORKER',
    sanctionForm: 'Khấu trừ điểm uy tín (Có xét miễn trừ trùng lặp)',
    specificPenalty: 'Hệ thống tự động trừ 25 điểm uy tín. Miễn trừ thêm để tránh xử phạt trùng lặp.',
    ruleType: 'ATTENDANCE',
    faultOutcome: 'WORKER_FAULT',
    repeatWindowDays: null,
    repeatIndex: 1,
    sanctionText: 'Hệ thống tự động khấu trừ 25 điểm uy tín. Kích hoạt miễn trừ để tránh xử phạt trùng lặp cho cùng một sự việc.',
    adminActionText: 'Không cần can thiệp (Hệ thống tự động xử lý)',
    defaultWaiverReason: 'Đã xử lý phạt vắng mặt không phép trước đó, áp dụng miễn trừ để tránh xử phạt trùng lặp.',
  },
  {
    id: 'RULE_ABANDON_LT50_1',
    code: 'RULE_ABANDON_LT50',
    behavior: 'Rời ca làm việc giữa chừng khi thời lượng thực tế dưới 50%',
    violatingParty: 'WORKER',
    sanctionForm: 'Khấu trừ điểm uy tín',
    specificPenalty: 'Khấu trừ 25 điểm uy tín qua quyết định của Quản trị viên',
    ruleType: 'ATTENDANCE',
    faultOutcome: 'WORKER_FAULT',
    repeatWindowDays: null,
    repeatIndex: 1,
    sanctionText: 'Lần 1: Khấu trừ 25 điểm uy tín (mức phạt tương đương vắng mặt không phép).',
    adminActionText: 'Quản trị viên điều chỉnh giảm 25 điểm uy tín',
  },
  {
    id: 'RULE_ABANDON_LT50_2',
    code: 'RULE_ABANDON_LT50',
    behavior: 'Rời ca làm việc giữa chừng khi thời lượng thực tế dưới 50%',
    violatingParty: 'WORKER',
    sanctionForm: 'Khấu trừ điểm uy tín + Tạm khóa tài khoản',
    specificPenalty: 'Khấu trừ 25 điểm uy tín và tạm khóa tài khoản 7 ngày',
    ruleType: 'ATTENDANCE',
    faultOutcome: 'WORKER_FAULT',
    repeatWindowDays: 60,
    repeatIndex: 2,
    sanctionText: 'Lần 2 trong 60 ngày: Khấu trừ 25 điểm uy tín và tạm khóa tài khoản 7 ngày.',
    adminActionText: 'Quản trị viên điều chỉnh giảm 25 điểm uy tín và tạm khóa tài khoản 7 ngày',
  },
  {
    id: 'RULE_ABANDON_GTE50_1',
    code: 'RULE_ABANDON_GTE50',
    behavior: 'Rời ca làm việc giữa chừng khi đã hoàn thành từ 50% thời lượng trở lên',
    violatingParty: 'WORKER',
    sanctionForm: 'Khấu trừ điểm uy tín mặc định',
    specificPenalty: 'Tự động khấu trừ 10 điểm uy tín theo quy định',
    ruleType: 'ATTENDANCE',
    faultOutcome: 'WORKER_FAULT',
    repeatWindowDays: null,
    repeatIndex: 1,
    sanctionText: 'Tự động khấu trừ 10 điểm uy tín theo quy định chung.',
    adminActionText: 'Không cần can thiệp (Tự động thực thi)',
  },
  {
    id: 'RULE_INCOMPLETE_DUTY_1',
    code: 'RULE_INCOMPLETE_DUTY',
    behavior: 'Có mặt tại địa điểm nhưng không thực hiện nhiệm vụ hoặc làm việc không đạt yêu cầu',
    violatingParty: 'WORKER',
    sanctionForm: 'Cảnh cáo + Khấu trừ điểm uy tín',
    specificPenalty: 'Cảnh cáo và khấu trừ 10 điểm uy tín theo quy định',
    ruleType: 'WORK_QUALITY',
    faultOutcome: 'WORKER_FAULT',
    repeatWindowDays: null,
    repeatIndex: 1,
    sanctionText: 'Lần 1: Cảnh cáo và khấu trừ 10 điểm uy tín.',
    adminActionText: 'Không cần can thiệp (Khấu trừ theo phán quyết)',
  },
  {
    id: 'RULE_INCOMPLETE_DUTY_2',
    code: 'RULE_INCOMPLETE_DUTY',
    behavior: 'Có mặt tại địa điểm nhưng không thực hiện nhiệm vụ hoặc làm việc không đạt yêu cầu',
    violatingParty: 'WORKER',
    sanctionForm: 'Khấu trừ điểm uy tín mức tăng nặng',
    specificPenalty: 'Khấu trừ 15 điểm uy tín do Quản trị viên điều chỉnh',
    ruleType: 'WORK_QUALITY',
    faultOutcome: 'WORKER_FAULT',
    repeatWindowDays: 60,
    repeatIndex: 2,
    sanctionText: 'Lần 2 trong 60 ngày: Khấu trừ 15 điểm uy tín.',
    adminActionText: 'Quản trị viên điều chỉnh giảm 15 điểm uy tín',
  },
  {
    id: 'RULE_INCOMPLETE_DUTY_3',
    code: 'RULE_INCOMPLETE_DUTY',
    behavior: 'Có mặt tại địa điểm nhưng không thực hiện nhiệm vụ hoặc làm việc không đạt yêu cầu',
    violatingParty: 'WORKER',
    sanctionForm: 'Tạm khóa tài khoản',
    specificPenalty: 'Khấu trừ 15 điểm uy tín và tạm khóa tài khoản 14 ngày',
    ruleType: 'WORK_QUALITY',
    faultOutcome: 'WORKER_FAULT',
    repeatWindowDays: 90,
    repeatIndex: 3,
    sanctionText: 'Lần 3 trong 90 ngày: Khấu trừ 15 điểm uy tín và tạm khóa tài khoản 14 ngày.',
    adminActionText: 'Quản trị viên điều chỉnh giảm 15 điểm uy tín và tạm khóa tài khoản 14 ngày',
  },
  {
    id: 'RULE_ATTENDANCE_FRAUD_1',
    code: 'RULE_ATTENDANCE_FRAUD',
    behavior: 'Quét mã QR chấm công hộ, giả mạo định vị GPS điểm danh vào ca từ xa hoặc mạo danh định danh',
    violatingParty: 'WORKER',
    sanctionForm: 'Hủy công ca + Khấu trừ điểm + Tạm khóa tài khoản',
    specificPenalty: 'Hủy công ca, khấu trừ 25 điểm uy tín và tạm khóa tài khoản 14 ngày',
    ruleType: 'ATTENDANCE',
    faultOutcome: 'WORKER_FAULT',
    repeatWindowDays: null,
    repeatIndex: 1,
    sanctionText: 'Lần 1: Hủy công ca, khấu trừ 25 điểm uy tín và tạm khóa tài khoản 14 ngày.',
    adminActionText: 'Quản trị viên điều chỉnh giảm 25 điểm uy tín và tạm khóa tài khoản 14 ngày',
  },
  {
    id: 'RULE_ATTENDANCE_FRAUD_2',
    code: 'RULE_ATTENDANCE_FRAUD',
    behavior: 'Quét mã QR chấm công hộ, giả mạo định vị GPS điểm danh vào ca từ xa hoặc mạo danh định danh',
    violatingParty: 'WORKER',
    sanctionForm: 'Khóa tài khoản vĩnh viễn + Đưa CCCD vào Danh sách đen',
    specificPenalty: 'Mạo danh danh tính hoặc tái phạm gian lận: Khóa tài khoản vĩnh viễn và đưa CCCD vào Danh sách đen',
    ruleType: 'ATTENDANCE',
    faultOutcome: 'WORKER_FAULT',
    repeatWindowDays: null,
    repeatIndex: 2,
    sanctionText: 'Mạo danh danh tính hoặc tái phạm gian lận: Khóa vĩnh viễn tài khoản và đưa CCCD vào Danh sách đen.',
    adminActionText: 'Quản trị viên khóa vĩnh viễn tài khoản và đưa CCCD vào Danh sách đen',
  },
  {
    id: 'RULE_PROPERTY_DAMAGE_1',
    code: 'RULE_PROPERTY_DAMAGE',
    behavior: 'Làm hư hỏng hoặc làm mất tài sản tại địa điểm diễn ra sự kiện',
    violatingParty: 'WORKER',
    sanctionForm: 'Thỏa thuận đền bù dân sự hoặc Khấu trừ điểm',
    specificPenalty: 'Sơ suất và có hợp tác: thỏa thuận đền bù dân sự. Bất cẩn nghiêm trọng: khấu trừ 10 điểm uy tín.',
    ruleType: 'CONDUCT',
    faultOutcome: 'WORKER_FAULT',
    repeatWindowDays: null,
    repeatIndex: 1,
    sanctionText: 'Sơ suất và có hợp tác: thỏa thuận đền bù dân sự. Bất cẩn nghiêm trọng: khấu trừ 10 điểm uy tín.',
    adminActionText: 'Quản trị viên hỗ trợ can thiệp biên bản thỏa thuận đền bù',
  },
  {
    id: 'RULE_PROPERTY_DAMAGE_2',
    code: 'RULE_PROPERTY_DAMAGE',
    behavior: 'Làm hư hỏng hoặc làm mất tài sản tại địa điểm diễn ra sự kiện',
    violatingParty: 'WORKER',
    sanctionForm: 'Khóa tài khoản vĩnh viễn + Chuyển cơ quan chức năng',
    specificPenalty: 'Cố ý phá hoại tài sản hoặc trộm cắp: Khóa tài khoản vĩnh viễn và lập hồ sơ gửi cơ quan chức năng',
    ruleType: 'CONDUCT',
    faultOutcome: 'WORKER_FAULT',
    repeatWindowDays: null,
    repeatIndex: 2,
    sanctionText: 'Cố ý phá hoại tài sản hoặc trộm cắp: Khóa tài khoản vĩnh viễn và lập hồ sơ gửi cơ quan chức năng.',
    adminActionText: 'Quản trị viên khóa vĩnh viễn tài khoản',
  },
  {
    id: 'RULE_EO_UNPAID_WAGE_1',
    code: 'RULE_EO_UNPAID_WAGE',
    behavior: 'Nhân sự đã hoàn thành ca hợp lệ nhưng Ban tổ chức từ chối thanh toán thù lao',
    violatingParty: 'EO',
    sanctionForm: 'Ghi nhận Cảnh cáo + Tạm khóa tài khoản Ban tổ chức',
    specificPenalty: 'Ghi nhận 1 lần cảnh cáo và gửi thông báo yêu cầu thanh toán trong 48 giờ. Quá thời hạn chưa chi trả: tạm khóa tài khoản Ban tổ chức.',
    ruleType: 'PAYMENT',
    faultOutcome: 'EO_FAULT',
    repeatWindowDays: null,
    repeatIndex: 1,
    sanctionText: 'Ghi nhận 1 lần cảnh cáo. Sau 48 giờ chưa thanh toán: tạm khóa tài khoản Ban tổ chức. Mở khóa khi có xác nhận ủy nhiệm chi hợp lệ.',
    adminActionText: 'Quản trị viên tạm khóa tài khoản Ban tổ chức nếu không thanh toán thù lao, mở lại thủ công khi có ủy nhiệm chi',
  },
  {
    id: 'RULE_EO_UNPAID_WAGE_2',
    code: 'RULE_EO_UNPAID_WAGE',
    behavior: 'Nhân sự đã hoàn thành ca hợp lệ nhưng Ban tổ chức từ chối thanh toán thù lao',
    violatingParty: 'EO',
    sanctionForm: 'Khóa tài khoản vĩnh viễn + Đưa vào Danh sách đen',
    specificPenalty: 'Trốn tránh nghĩa vụ quá 7 ngày hoặc tái phạm: Khóa tài khoản vĩnh viễn và đưa vào Danh sách đen',
    ruleType: 'PAYMENT',
    faultOutcome: 'EO_FAULT',
    repeatWindowDays: 90,
    repeatIndex: 2,
    sanctionText: 'Tái phạm hoặc trốn tránh thanh toán từ 7 ngày trở lên: Khóa tài khoản vĩnh viễn Ban tổ chức và đưa vào Danh sách đen.',
    adminActionText: 'Quản trị viên khóa vĩnh viễn tài khoản Ban tổ chức và đưa thông tin vào Danh sách đen',
  },
  {
    id: 'RULE_EO_UNDERPAY_WAGE_1',
    code: 'RULE_EO_UNDERPAY_WAGE',
    behavior: 'Thanh toán không đúng hoặc thiếu so với cam kết ban đầu trong thỏa thuận ca làm việc',
    violatingParty: 'EO',
    sanctionForm: 'Cảnh cáo + Yêu cầu bổ sung thù lao',
    specificPenalty: 'Cảnh cáo và yêu cầu thanh toán bổ sung đầy đủ trong vòng 48 giờ',
    ruleType: 'PAYMENT',
    faultOutcome: 'EO_FAULT',
    repeatWindowDays: null,
    repeatIndex: 1,
    sanctionText: 'Lần 1: Cảnh cáo, yêu cầu thanh toán bổ sung đầy đủ phần thù lao còn thiếu trong vòng 48 giờ.',
    adminActionText: 'Bộ phận hỗ trợ theo dõi việc thanh toán bổ sung thù lao',
  },
  {
    id: 'RULE_EO_UNDERPAY_WAGE_2',
    code: 'RULE_EO_UNDERPAY_WAGE',
    behavior: 'Thanh toán không đúng hoặc thiếu so với cam kết ban đầu trong thỏa thuận ca làm việc',
    violatingParty: 'EO',
    sanctionForm: 'Ghi nhận Cảnh cáo + Tạm khóa tài khoản Ban tổ chức',
    specificPenalty: 'Ghi nhận 1 lần cảnh cáo và tạm khóa tài khoản Ban tổ chức 14 ngày',
    ruleType: 'PAYMENT',
    faultOutcome: 'EO_FAULT',
    repeatWindowDays: 90,
    repeatIndex: 2,
    sanctionText: 'Lần 2 trong 90 ngày: Ghi nhận 1 lần cảnh cáo và tạm khóa tài khoản Ban tổ chức 14 ngày.',
    adminActionText: 'Quản trị viên tạm khóa tài khoản Ban tổ chức 14 ngày',
  },
  {
    id: 'RULE_EO_MISMATCH_JOB_1',
    code: 'RULE_EO_MISMATCH_JOB',
    behavior: 'Yêu cầu nhân sự thực hiện công việc không đúng cam kết hoặc vượt quá mô tả ban đầu',
    violatingParty: 'EO',
    sanctionForm: 'Cảnh cáo Ban tổ chức + Miễn trừ trách nhiệm cho Nhân sự',
    specificPenalty: 'Cảnh cáo Ban tổ chức. Nhân sự được quyền rời ca và miễn hoàn toàn phạt vắng mặt.',
    ruleType: 'WORK_QUALITY',
    faultOutcome: 'EO_FAULT',
    repeatWindowDays: null,
    repeatIndex: 1,
    sanctionText: 'Lần 1: Cảnh cáo Ban tổ chức. Miễn trừ mọi trách nhiệm cho nhân sự khi rời ca làm việc.',
    adminActionText: 'Ghi nhận hồ sơ cảnh cáo Ban tổ chức',
  },
  {
    id: 'RULE_EO_MISMATCH_JOB_2',
    code: 'RULE_EO_MISMATCH_JOB',
    behavior: 'Yêu cầu nhân sự thực hiện công việc không đúng cam kết hoặc vượt quá mô tả ban đầu',
    violatingParty: 'EO',
    sanctionForm: 'Ghi nhận Cảnh cáo',
    specificPenalty: 'Ghi nhận 1 lần cảnh cáo cho Ban tổ chức',
    ruleType: 'WORK_QUALITY',
    faultOutcome: 'EO_FAULT',
    repeatWindowDays: 60,
    repeatIndex: 2,
    sanctionText: 'Lần 2 trong 60 ngày: Ghi nhận 1 lần cảnh cáo cho Ban tổ chức.',
    adminActionText: 'Hệ thống tự động ghi nhận 1 lần cảnh cáo',
  },
  {
    id: 'RULE_EO_MISMATCH_JOB_3',
    code: 'RULE_EO_MISMATCH_JOB',
    behavior: 'Yêu cầu nhân sự thực hiện công việc không đúng cam kết hoặc vượt quá mô tả ban đầu',
    violatingParty: 'EO',
    sanctionForm: 'Ghi nhận Cảnh cáo + Tạm khóa tài khoản Ban tổ chức',
    specificPenalty: 'Ghi nhận 1 lần cảnh cáo và tạm khóa tài khoản Ban tổ chức 30 ngày',
    ruleType: 'WORK_QUALITY',
    faultOutcome: 'EO_FAULT',
    repeatWindowDays: 90,
    repeatIndex: 3,
    sanctionText: 'Lần 3 trong 90 ngày: Ghi nhận 1 lần cảnh cáo và tạm khóa tài khoản Ban tổ chức 30 ngày.',
    adminActionText: 'Quản trị viên tạm khóa tài khoản Ban tổ chức 30 ngày',
  },
  {
    id: 'RULE_HARASSMENT_1',
    code: 'RULE_HARASSMENT',
    behavior: 'Có hành vi xúc phạm danh dự, đe dọa hoặc quấy rối đối phương',
    violatingParty: 'BOTH',
    sanctionForm: 'Cảnh cáo + Chế tài theo bên có lỗi',
    specificPenalty: 'Xúc phạm lần 1: Cảnh cáo (nếu Ban tổ chức: ghi nhận 1 lần cảnh cáo; nếu Nhân sự: trừ 10 điểm uy tín)',
    ruleType: 'CONDUCT',
    faultOutcome: 'EO_FAULT',
    repeatWindowDays: null,
    repeatIndex: 1,
    sanctionText: 'Xúc phạm lần 1: Cảnh cáo và áp dụng mức chế tài ban đầu theo đối tượng vi phạm.',
    adminActionText: 'Nhân viên hỗ trợ áp dụng theo bên có lỗi',
  },
  {
    id: 'RULE_HARASSMENT_2',
    code: 'RULE_HARASSMENT',
    behavior: 'Có hành vi xúc phạm danh dự, đe dọa hoặc quấy rối đối phương',
    violatingParty: 'BOTH',
    sanctionForm: 'Tạm khóa tài khoản',
    specificPenalty: 'Hành vi xúc phạm tái phạm trong 90 ngày: Tạm khóa tài khoản 14 ngày',
    ruleType: 'CONDUCT',
    faultOutcome: 'EO_FAULT',
    repeatWindowDays: 90,
    repeatIndex: 2,
    sanctionText: 'Tái phạm trong 90 ngày: Tạm khóa tài khoản 14 ngày đối với bên vi phạm.',
    adminActionText: 'Quản trị viên tạm khóa tài khoản bên vi phạm 14 ngày',
  },
  {
    id: 'RULE_HARASSMENT_3',
    code: 'RULE_HARASSMENT',
    behavior: 'Có hành vi xúc phạm danh dự, đe dọa hoặc quấy rối đối phương',
    violatingParty: 'BOTH',
    sanctionForm: 'Khóa tài khoản vĩnh viễn',
    specificPenalty: 'Đe dọa vũ lực, bạo lực hoặc quấy rối nghiêm trọng: Khóa tài khoản vĩnh viễn',
    ruleType: 'CONDUCT',
    faultOutcome: 'EO_FAULT',
    repeatWindowDays: null,
    repeatIndex: 3,
    sanctionText: 'Đe dọa vũ lực hoặc quấy rối nghiêm trọng: Khóa tài khoản vĩnh viễn và lập hồ sơ bảo vệ quyền lợi.',
    adminActionText: 'Quản trị viên khóa vĩnh viễn tài khoản bên vi phạm',
  },
  {
    id: 'RULE_FALSE_DISPUTE_1',
    code: 'RULE_FALSE_DISPUTE',
    behavior: 'Cố ý tạo tranh chấp sai sự thật hoặc vu khống bên còn lại',
    violatingParty: 'BOTH',
    sanctionForm: 'Xử phạt bên khiếu nại sai + Tạm khóa tài khoản 30 ngày',
    specificPenalty: 'Phạt bên khiếu nại sai: Nhân sự giảm 15 điểm uy tín; Ban tổ chức ghi nhận 1 lần cảnh cáo. Tạm khóa tài khoản 30 ngày.',
    ruleType: 'OTHER',
    faultOutcome: 'UPHOLD',
    repeatWindowDays: null,
    repeatIndex: 1,
    sanctionText: 'Lần 1: Xử phạt bên khiếu nại sai (Nhân sự giảm 15 điểm uy tín, Ban tổ chức nhận 1 lần cảnh cáo) và tạm khóa tài khoản 30 ngày.',
    adminActionText: 'Quản trị viên tạm khóa tài khoản 30 ngày và điều chỉnh điểm uy tín hoặc Cảnh cáo vi phạm tương ứng',
  },
  {
    id: 'RULE_FALSE_DISPUTE_2',
    code: 'RULE_FALSE_DISPUTE',
    behavior: 'Cố ý tạo tranh chấp sai sự thật hoặc vu khống bên còn lại',
    violatingParty: 'BOTH',
    sanctionForm: 'Tạm khóa tài khoản nâng cao',
    specificPenalty: 'Tái phạm vu khống trong 90 ngày: Tạm khóa tài khoản',
    ruleType: 'OTHER',
    faultOutcome: 'UPHOLD',
    repeatWindowDays: 90,
    repeatIndex: 2,
    sanctionText: 'Tái phạm vu khống trong 90 ngày: Tạm khóa tài khoản bên có hành vi sai phạm.',
    adminActionText: 'Quản trị viên tạm khóa tài khoản bên vi phạm',
  },
  {
    id: 'RULE_FORGED_EVIDENCE_1',
    code: 'RULE_FORGED_EVIDENCE',
    behavior: 'Cắt ghép ảnh chụp, chỉnh sửa biên lai thanh toán hoặc làm giả tài liệu minh chứng',
    violatingParty: 'BOTH',
    sanctionForm: 'Khóa tài khoản vĩnh viễn + Đưa vào Danh sách đen',
    specificPenalty: 'Khóa vĩnh viễn tài khoản ngay lập tức và đưa thông tin định danh vào Danh sách đen',
    ruleType: 'OTHER',
    faultOutcome: 'UPHOLD',
    repeatWindowDays: null,
    repeatIndex: 1,
    sanctionText: 'Làm giả chứng cứ, tài liệu: Khóa vĩnh viễn tài khoản và đưa thông tin định danh vào Danh sách đen.',
    adminActionText: 'Quản trị viên khóa vĩnh viễn tài khoản và thêm định danh vào Danh sách đen',
  },
];

/**
 * Loại bỏ các đoạn đóng mở ngoặc chứa tiếng Anh hoặc mã kỹ thuật
 * (vd: (lockUntil = now + 7d), (tương đương no-show), (ATTENDANCE)...)
 * Giữ nguyên các chú thích thuần tiếng Việt như (mặc định), (Tự động), (60 ngày), (Có xét...)
 */
export const stripEnglishParentheses = (text) => {
  if (!text || typeof text !== 'string') return text;
  return text
    .replace(/\s*\([^)]*(?:lockUntil|now|no-show|null)[^)]*\)/gi, '')
    .replace(/\s*\([A-Z0-9_]{3,}\)/g, '')
    .trim();
};

export const ESCALATION_WINDOW_MS = 7 * 24 * 60 * 60 * 1000;

export const getEscalationEligibility = (dispute) => {
  if (!dispute) return { canEscalate: false, isExpired: false };
  const statusOk = dispute.status === 'RESOLVED' || dispute.status === 'UNVERIFIED';
  if (!statusOk) return { canEscalate: false, isExpired: false };
  const resolvedMs = dispute.resolvedAt ? new Date(dispute.resolvedAt).getTime() : 0;
  if (resolvedMs > 0 && Date.now() - resolvedMs > ESCALATION_WINDOW_MS) {
    return { canEscalate: false, isExpired: true };
  }
  return { canEscalate: true, isExpired: false };
};

export const hasDisputeUnread = (item, isArbitrator = true) => {
  if (!item) return false;
  if (!isArbitrator) return (item.unreadCount || 0) > 0;
  return (item.unreadCount || 0) > 0 || (item.workerUnreadCount || 0) > 0 || (item.eoUnreadCount || 0) > 0;
};

export const filterAndSortDisputes = (scopedList = [], queueFilter = 'ALL', searchTerm = '', isArbitrator = true) => {
  let list = scopedList;
  if (queueFilter === 'UNREAD') {
    list = list.filter((i) => hasDisputeUnread(i, isArbitrator));
  } else if (queueFilter === 'IN_PROGRESS') {
    list = list.filter((i) => ['OPEN', 'INVESTIGATING'].includes(i.status));
  } else if (queueFilter !== 'ALL') {
    list = queueFilter === 'SLA_RISK' ? list.filter((i) => i.slaAtRisk) : list.filter((i) => i.status === queueFilter);
  }
  if (searchTerm.trim()) {
    const q = searchTerm.toLowerCase();
    list = list.filter((i) => i.title?.toLowerCase().includes(q) || i.id?.toLowerCase().includes(q));
  }
  return [...list].sort((a, b) => {
    const aUnread = hasDisputeUnread(a, isArbitrator);
    const bUnread = hasDisputeUnread(b, isArbitrator);
    if (aUnread !== bUnread) return aUnread ? -1 : 1;
    const aMsg = a.lastMessageAt ? new Date(a.lastMessageAt).getTime() : 0;
    const bMsg = b.lastMessageAt ? new Date(b.lastMessageAt).getTime() : 0;
    if (aMsg !== bMsg) return bMsg - aMsg;
    if (a.slaAtRisk !== b.slaAtRisk) return a.slaAtRisk ? -1 : 1;
    return (b.createdAt ? new Date(b.createdAt).getTime() : 0) - (a.createdAt ? new Date(a.createdAt).getTime() : 0);
  });
};

