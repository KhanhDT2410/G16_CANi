export const EO_GUIDE_SECTION = 'guide';
export const CREATE_EVENT_GUIDE_ID = 'tao-su-kien-va-ca';

export function getEoGuideUrl(guideId) {
  const params = new URLSearchParams({ tab: 'support', section: EO_GUIDE_SECTION });
  if (guideId) params.set('guide', guideId);
  return `/eo?${params}`;
}

export const EO_GUIDES = [
  {
    id: CREATE_EVENT_GUIDE_ID,
    title: 'Tạo sự kiện và ca làm',
    summary: 'Thiết lập địa điểm, thời gian, công việc và số người cần tuyển.',
    before: 'Tài khoản nhà tổ chức cần hoàn tất xác minh danh tính. Chuẩn bị địa chỉ sự kiện và lịch từng ca.',
    steps: [
      'Vào Quản lý sự kiện và chọn Tạo sự kiện.',
      'Ở bước Sự kiện & Địa điểm, điền thông tin, kiểm tra ghim địa điểm trên bản đồ rồi chọn Tiếp Tục Sang Bước 2.',
      'Ở bước Danh sách ca làm, thêm ca và nhập công việc, giờ làm, số người cần, yêu cầu kỹ năng và mức tiền công. Chọn Lưu Ca Làm Việc cho từng ca.',
      'Chọn Tiếp Tục Sang Bước 3. Kiểm tra lại sự kiện và chi phí dự kiến. Chọn Lưu Bản Nháp nếu bạn muốn đăng tuyển sau.',
    ],
    result: 'Sự kiện và các ca đã lưu hiện trong Quản lý sự kiện. Bạn có thể mở lại bản nháp để chỉnh sửa trước khi đăng tuyển.',
    troubleshooting: 'Nếu chưa sang được bước 3, hãy lưu ít nhất một ca và kiểm tra giờ ca nằm trong thời gian sự kiện.',
  },
  {
    id: 'dang-tuyen-su-kien',
    title: 'Đăng tuyển sự kiện',
    summary: 'Kiểm tra các ca và mở tuyển theo phương thức đã chọn.',
    before: 'Sự kiện cần có ít nhất một ca đã lưu. Kiểm tra lượt gói dịch vụ nếu dùng điều phối tự động.',
    steps: [
      'Ở bước Xác nhận & Đăng tuyển, kiểm tra địa điểm, giờ từng ca, tổng số người cần và chi phí dự kiến. Nếu đã lưu nháp, mở sự kiện trong Quản lý sự kiện rồi chọn Đăng tuyển.',
      'Kiểm tra phương thức tuyển đã chọn. Với Mời trực tiếp, bạn tự gửi lời mời. Với Điều phối tự động, CANi tìm nhân sự phù hợp theo yêu cầu của ca.',
      'Chọn Đăng Tuyển & Mở Mời Nhân Sự hoặc Đăng Tuyển Sự Kiện Ngay theo phương thức đang dùng. Kiểm tra thông tin và xác nhận nếu có hộp thoại.',
    ],
    result: 'Mở lại sự kiện trong Quản lý sự kiện để theo dõi từng ca và bắt đầu mời người nếu dùng Mời trực tiếp.',
    troubleshooting: 'Nếu hết lượt điều phối, vào Gói dịch vụ để kiểm tra lượt còn lại. Kiểm tra phương thức tuyển trước khi xác nhận đăng.',
  },
  {
    id: 'tuyen-nhan-su',
    title: 'Mời và theo dõi nhân sự',
    summary: 'Gửi mã mời đúng ca và kiểm tra số người đã nhận ca.',
    before: 'Mở một sự kiện đã đăng tuyển trong Quản lý sự kiện.',
    steps: [
      'Chọn Chi tiết ca ở ca cần tuyển để kiểm tra danh sách nhân sự và số vị trí còn thiếu.',
      'Để mời trực tiếp, chọn Mã Mời trong ca rồi gửi liên kết hoặc mã mời cho người bạn muốn mời. Họ mở CANi trên Android để xem thông tin và phản hồi.',
      'Nếu dùng Điều phối tự động, theo dõi tiến độ và danh sách nhân sự của từng ca. Kiểm tra số người đã nhận ca trước giờ bắt đầu.',
    ],
    result: 'Danh sách trong Chi tiết ca cho biết ai đã nhận ca và còn bao nhiêu vị trí cần tuyển.',
    troubleshooting: 'Nếu người được mời chưa thấy ca, kiểm tra liên kết được lấy từ đúng ca và ca vẫn còn mở.',
  },
  {
    id: 'diem-danh-qr',
    title: 'Điểm danh vào ca và kết ca bằng QR',
    summary: 'Mở đúng mã tại địa điểm làm việc và kiểm tra giờ điểm danh.',
    before: 'Sự kiện đã đăng tuyển, ca còn hoạt động và nhân sự đã nhận ca.',
    steps: [
      'Trong Quản lý sự kiện, mở sự kiện rồi chọn Điểm danh & QR ở đúng ca.',
      'Chọn Điểm danh vào ca và cho nhân sự quét mã đang hiển thị bằng ứng dụng CANi tại địa điểm làm việc.',
      'Khi kết thúc công việc, chọn Điểm danh kết ca để nhân sự quét mã kết ca.',
      'Kiểm tra giờ vào và giờ ra trong danh sách điểm danh. Bấm Làm mới điểm danh nếu danh sách chưa cập nhật.',
    ],
    result: 'Danh sách điểm danh hiển thị giờ vào và giờ ra đã ghi nhận cho từng người.',
    troubleshooting: 'Nếu quét lỗi, kiểm tra đúng ca và loại mã, dùng mã đang hiển thị rồi nhờ nhân sự kiểm tra quyền camera và vị trí trên điện thoại.',
  },
  {
    id: 'danh-gia-va-thanh-toan',
    title: 'Đánh giá và ghi nhận đã trả tiền công',
    summary: 'Đánh giá sau ca, ghi lại khoản đã trả và theo dõi xác nhận.',
    before: 'Kiểm tra giờ làm đã ghi nhận và số tiền cần trả cho nhân sự sau ca.',
    steps: [
      'Trong Chi tiết ca, mở thông tin nhân sự đã kết ca. Dùng mục Đánh giá sau ca làm việc để gửi đánh giá khi chức năng khả dụng.',
      'Trả tiền cho nhân sự bằng phương thức hai bên đã thống nhất. Sau khi đã trả, mở Thanh toán & lương, tìm khoản tương ứng rồi chọn Ghi nhận đã trả.',
      'Chọn phương thức đã dùng, kiểm tra số tiền, điền thông tin được yêu cầu và xác nhận. Theo dõi phản hồi của nhân sự sau khi CANi gửi thông báo.',
    ],
    result: 'Khoản chi được ghi nhận trên CANi và nhân sự có thể xác nhận đã nhận tiền trên ứng dụng.',
    troubleshooting: 'Nếu nhân sự chưa xác nhận, đối chiếu phương thức, số tiền và giao dịch thực tế. Nếu hai bên không thống nhất, mở Khiếu nại & Tranh chấp trong Trợ giúp.',
  },
];
