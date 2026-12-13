import '../models/worker_guide.dart';

const workerAttendanceGuide = WorkerGuide(
  title: 'Điểm danh vào ca và kết ca bằng QR',
  summary: 'Quét đúng mã của Ban tổ chức và kiểm tra kết quả điểm danh.',
  before:
      'Đến đúng địa điểm và giờ điểm danh. Bật vị trí, cấp quyền camera và kiểm tra kết nối mạng.',
  steps: [
    'Vào Ca làm → Sắp tới & Đang làm. Tìm đúng ca và chọn Quét QR Vào ca.',
    'Đưa mã QR vào ca do Ban tổ chức hiển thị vào khung camera. Chờ thông báo Điểm danh vào ca thành công.',
    'Hoàn thành đầu việc, gửi ảnh nghiệm thu theo yêu cầu và chờ Ban tổ chức duyệt công. Sau đó kiểm tra và phản hồi khoản thù lao trong app.',
    'Ở màn Chuẩn bị kết ca, mở camera và quét mã QR kết ca do Ban tổ chức hiển thị. Chọn Xem tổng kết ca để kiểm tra thông tin.',
  ],
  result: 'Tổng kết ca hiển thị giờ vào và giờ kết ca đã ghi nhận.',
  troubleshooting:
      'Nếu báo sai mã, nhờ Ban tổ chức mở đúng mã vào ca hoặc kết ca. Nếu app báo vị trí chưa hợp lệ, kiểm tra quyền vị trí chính xác và thử lại tại địa điểm làm việc.',
);

const workerGuides = [
  WorkerGuide(
    title: 'Xác thực danh tính',
    summary: 'Gửi ảnh căn cước và ảnh khuôn mặt để xác thực tài khoản.',
    before: 'Chuẩn bị căn cước của bạn, dùng nơi đủ sáng và bật camera.',
    steps: [
      'Mở bước Xác thực danh tính khi thiết lập tài khoản. Nếu đã bỏ qua bước này, vào Cá nhân → Căn cước công dân để mở lại.',
      'Chụp các mặt căn cước theo hướng dẫn. Giữ giấy tờ trong khung, đủ sáng và rõ thông tin.',
      'Chụp khuôn mặt theo chỉ dẫn trên màn hình. Kiểm tra lại ảnh và gửi hồ sơ.',
    ],
    result:
        'Xem kết quả xác thực ngay trong ứng dụng hoặc theo dõi trạng thái nếu hồ sơ cần được duyệt.',
    troubleshooting:
        'Nếu ảnh bị từ chối, đọc lý do trên màn kết quả và chụp lại ảnh được yêu cầu.',
  ),
  WorkerGuide(
    title: 'Tìm và nhận ca làm',
    summary: 'Xem ca được đề xuất hoặc tham gia bằng mã mời.',
    before:
        'Hoàn tất xác thực danh tính và kiểm tra lịch rảnh trước khi nhận ca.',
    steps: [
      'Mở Trang chủ để xem ca được đề xuất. Mở chi tiết và kiểm tra địa điểm, giờ làm, yêu cầu công việc và thù lao.',
      'Nếu phù hợp, chọn Nhận ca. Nếu Ban tổ chức gửi mã mời, vào Ca làm, chọn Nhập mã mời ca làm và nhập mã được gửi.',
      'Mở Ca làm → Sắp tới & Đang làm để kiểm tra ca đã xuất hiện trong danh sách của bạn.',
    ],
    result: 'Ca đã nhận hiển thị cùng giờ và địa điểm để bạn chuẩn bị đi làm.',
    troubleshooting:
        'Nếu ca báo hết hạn hoặc trùng giờ, kiểm tra lịch trong Ca làm. Với mã mời không dùng được, nhờ Ban tổ chức kiểm tra lại mã và trạng thái ca.',
  ),
  workerAttendanceGuide,
  WorkerGuide(
    title: 'Kiểm tra và xác nhận thù lao',
    summary: 'Phản hồi đã nhận đủ, nhận một phần hoặc chưa nhận tiền.',
    before:
        'Hoàn thành đầu việc và chờ Ban tổ chức duyệt công, thanh toán và ghi nhận khoản đã trả trên CANi.',
    steps: [
      'Mở ca đang làm, vào bước Thù lao và đối chiếu số tiền, phương thức trả và chứng từ với khoản thực tế bạn nhận được.',
      'Nếu đã nhận đúng số tiền, chọn Xác nhận đã nhận đủ thù lao. Nếu nhận thiếu hoặc chưa nhận, chọn phản hồi phù hợp và điền thông tin được yêu cầu.',
      'Sau khi gửi phản hồi, làm theo chỉ dẫn ở màn Chuẩn bị kết ca để tiếp tục điểm danh kết ca.',
    ],
    result:
        'Ứng dụng lưu phản hồi của bạn. Nếu có vấn đề cần giải quyết, mở Khiếu nại ca làm trong chi tiết ca.',
    troubleshooting:
        'Nếu chưa thấy khoản thanh toán, kiểm tra ca đã được duyệt công và hỏi Ban tổ chức xem khoản đã trả đã được ghi nhận trong app chưa.',
  ),
  WorkerGuide(
    title: 'Gửi yêu cầu hỗ trợ',
    summary: 'Gửi vấn đề cho bộ phận Chăm sóc khách hàng và theo dõi phản hồi.',
    before: 'Chuẩn bị mô tả sự cố và thông tin ca hoặc tài khoản có liên quan.',
    steps: [
      'Vào Cá nhân → Trung tâm Trợ giúp & Câu hỏi thường gặp rồi chọn Gửi yêu cầu hỗ trợ mới.',
      'Chọn nhóm vấn đề và mô tả điều đã xảy ra. Ghi tên sự kiện, thời gian hoặc mã ca nếu có, rồi chọn Gửi Yêu Cầu Hỗ Trợ.',
      'Quay lại Trung tâm Trợ giúp để mở yêu cầu của bạn, xem trạng thái và phản hồi.',
    ],
    result: 'Yêu cầu đã gửi hiển thị trong danh sách hỗ trợ của bạn.',
    troubleshooting:
        'Nếu vấn đề cần giải quyết theo một ca cụ thể, mở chi tiết ca rồi chọn Khiếu nại ca làm.',
  ),
];
