import 'package:flutter/material.dart';
import 'package:flutter_secure_storage/flutter_secure_storage.dart';

import 'skill_hub_theme.dart';

class SkillPointPolicyDialog extends StatefulWidget {
  final String? userId;
  final VoidCallback onDismissed;

  const SkillPointPolicyDialog({
    super.key,
    this.userId,
    required this.onDismissed,
  });

  /// Open on-demand when tapping the info [!] button on AppBar
  static Future<void> show(BuildContext context, {String? userId}) {
    return showDialog(
      context: context,
      builder: (ctx) => SkillPointPolicyDialog(
        userId: userId,
        onDismissed: () => Navigator.of(ctx).pop(),
      ),
    );
  }

  /// Automatically check and show modal for users entering the Skill Hub for the first time
  static Future<void> checkAndShow(BuildContext context, String userId) async {
    const storage = FlutterSecureStorage();
    final seen = await storage.read(key: 'cani_skill_guide_seen_$userId');
    if (seen != 'true' && context.mounted) {
      showDialog(
        context: context,
        barrierDismissible: true,
        builder: (ctx) => SkillPointPolicyDialog(
          userId: userId,
          onDismissed: () async {
            await storage.write(key: 'cani_skill_guide_seen_$userId', value: 'true');
            if (ctx.mounted) {
              Navigator.of(ctx).pop();
            }
          },
        ),
      );
    }
  }

  @override
  State<SkillPointPolicyDialog> createState() => _SkillPointPolicyDialogState();
}

class _SkillPointPolicyDialogState extends State<SkillPointPolicyDialog> {
  bool _isUnderstood = true;

  @override
  Widget build(BuildContext context) {
    return Dialog(
      shape: RoundedRectangleBorder(borderRadius: BorderRadius.circular(20)),
      insetPadding: const EdgeInsets.symmetric(horizontal: 20, vertical: 24),
      backgroundColor: Colors.white,
      child: ConstrainedBox(
        constraints: const BoxConstraints(maxWidth: 500, maxHeight: 620),
        child: Padding(
          padding: const EdgeInsets.all(20),
          child: Column(
            mainAxisSize: MainAxisSize.min,
            crossAxisAlignment: CrossAxisAlignment.stretch,
            children: [
              // 1. Icon & Header
              Row(
                children: [
                  Container(
                    padding: const EdgeInsets.all(10),
                    decoration: BoxDecoration(
                      color: SkillHubColors.ctaPrimary.withValues(alpha: 0.15),
                      shape: BoxShape.circle,
                    ),
                    child: const Icon(
                      Icons.workspace_premium,
                      color: SkillHubColors.ctaHover,
                      size: 26,
                    ),
                  ),
                  const SizedBox(width: 14),
                  const Expanded(
                    child: Column(
                      crossAxisAlignment: CrossAxisAlignment.start,
                      children: [
                        Text(
                          'Quy Chế Điểm Kỹ Năng',
                          style: TextStyle(
                            fontSize: 17,
                            fontWeight: FontWeight.w800,
                            color: SkillHubColors.textPrimary,
                          ),
                        ),
                        Text(
                          'Hướng dẫn cấp bậc hạng và quyền ưu tiên nhận ca',
                          style: TextStyle(fontSize: 11.5, color: SkillHubColors.textSecondary),
                        ),
                      ],
                    ),
                  ),
                  IconButton(
                    icon: const Icon(Icons.close, size: 20, color: Colors.grey),
                    onPressed: widget.onDismissed,
                    tooltip: 'Đóng',
                  ),
                ],
              ),
              const SizedBox(height: 12),
              const Divider(height: 1, color: SkillHubColors.borderSoft),
              const SizedBox(height: 12),

              // 2. Scrollable Policy Terms
              Expanded(
                child: Scrollbar(
                  thumbVisibility: true,
                  child: SingleChildScrollView(
                    padding: const EdgeInsets.only(right: 8),
                    child: Column(
                      crossAxisAlignment: CrossAxisAlignment.start,
                      children: [
                        _buildSection(
                          '1. Điểm Kỹ Năng là gì?',
                          'Điểm kỹ năng định lượng năng lực chuyên môn và độ tin cậy của bạn trên nền tảng CANi. Điểm kỹ năng trực tiếp quyết định cấp bậc hạng tài khoản và quyền ưu tiên nhận các ca sự kiện có thù lao cao.',
                        ),
                        _buildSection(
                          '2. Cơ Chế Tính Điểm Minh Bạch Theo Từng Kỹ Năng',
                          'Tổng điểm kỹ năng = Điểm xác minh + Điểm kinh nghiệm + Điểm đánh giá\n\n'
                          '• Điểm xác minh: +25 điểm kỹ năng khi chứng chỉ hợp lệ được thẩm định tự động qua AI Vision và khớp danh tính eKYC; nâng lên +50 điểm kỹ năng khi đạt chuẩn chứng minh qua ca làm thực tế.\n'
                          '• Điểm kinh nghiệm (+20 điểm kỹ năng/ca): Tự động tích lũy cho kỹ năng gắn với ca sau khi hoàn thành và được Ban tổ chức xác nhận (hoặc hệ thống tự động ghi nhận sau 24 giờ nếu không phát sinh tranh chấp).\n'
                          '• Điểm đánh giá (+15 điểm cho 5 sao, +5 điểm cho 4 sao): Chỉ tính từ đánh giá thật do Ban tổ chức gửi sau ca làm (đánh giá thấp không trừ điểm kỹ năng).',
                        ),
                        _buildSection(
                          '3. Phân Biệt 2 Trục: Hạng Kỹ Năng & Mức Xác Minh',
                          'Hai hệ thống này hoạt động hoàn toàn độc lập cho từng kỹ năng:\n\n'
                          'A. 7 Hạng năng lực (tính theo Tổng điểm của riêng từng kỹ năng):\n'
                          '• Khởi đầu (0–99) · Đồng (100–199) · Bạc (200–349) · Vàng (350–499)\n'
                          '• Bạch kim (500–699) · Kim cương (700–899) · Tinh anh (900+ điểm)\n\n'
                          'B. 3 Mức xác minh bằng chứng:\n'
                          '• Tự khai báo (0 điểm xác minh): Bạn tự thêm kỹ năng vào hồ sơ.\n'
                          '• Đã xác thực tài liệu (+25 điểm): Chứng chỉ được thẩm định tự động qua AI Vision (hiệu lực tối đa 24 tháng).\n'
                          '• Đã chứng minh qua ca làm (+50 điểm): Đạt tối thiểu 3 ca hoàn thành, tỷ lệ hoàn thành ≥ 85%, điểm uy tín ≥ 70, tỷ lệ vắng mặt ≤ 5% và đánh giá thật ≥ 4.5 sao.',
                        ),
                        _buildSection(
                          '4. Chế Tài Kỷ Luật (Hủy ca & Vắng mặt không báo trước)',
                          '• Hệ thống tách biệt Điểm Kỹ Năng (năng lực) và Điểm Uy Tín (kỷ luật): vắng mặt không báo trước (No-Show) hoặc hủy ca sát giờ sẽ bị trừ Điểm Uy Tín (RS) — KHÔNG trừ Điểm Kỹ Năng đã tích lũy.\n'
                          '• Tuy nhiên, tự hủy ca nhiều lần (tỷ lệ hoàn thành < 85%), Điểm Uy Tín < 70 hoặc tỷ lệ vắng mặt > 5% sẽ khiến kỹ năng không đủ điều kiện thăng bậc "Đã chứng minh qua ca làm".',
                        ),
                        _buildSection(
                          '5. Tiêu Chuẩn Thẩm Định Chứng Chỉ',
                          'Chỉ chấp nhận các chứng chỉ hợp lệ, chính chủ (An toàn thực phẩm, Pha chế, Nghiệp vụ bàn/lễ tân, Ngoại ngữ...). Hành vi nộp tài liệu giả mạo sẽ dẫn tới khóa tài khoản vĩnh viễn.',
                        ),
                      ],
                    ),
                  ),
                ),
              ),

              const SizedBox(height: 12),
              const Divider(height: 1, color: SkillHubColors.borderSoft),
              const SizedBox(height: 8),

              // 3. Checkbox Confirmation
              InkWell(
                borderRadius: BorderRadius.circular(8),
                onTap: () => setState(() => _isUnderstood = !_isUnderstood),
                child: Padding(
                  padding: const EdgeInsets.symmetric(vertical: 4),
                  child: Row(
                    children: [
                       Checkbox(
                        value: _isUnderstood,
                        activeColor: SkillHubColors.ctaPrimary,
                        onChanged: (val) => setState(() => _isUnderstood = val ?? false),
                      ),
                      const Expanded(
                        child: Text(
                          'Tôi đã đọc, hiểu rõ quy chế điểm kỹ năng và lộ trình thăng hạng.',
                          style: TextStyle(fontSize: 12, fontWeight: FontWeight.w600, color: SkillHubColors.textPrimary),
                        ),
                      ),
                    ],
                  ),
                ),
              ),

              const SizedBox(height: 10),

              // 4. Action Button
              SizedBox(
                height: 44,
                child: FilledButton(
                  onPressed: _isUnderstood ? widget.onDismissed : null,
                  style: FilledButton.styleFrom(
                    backgroundColor: SkillHubColors.ctaPrimary,
                    shape: RoundedRectangleBorder(borderRadius: BorderRadius.circular(10)),
                  ),
                  child: const Text(
                    'Tôi đã hiểu & Bắt đầu',
                    style: TextStyle(fontWeight: FontWeight.bold, fontSize: 14, color: Colors.white),
                  ),
                ),
              ),
            ],
          ),
        ),
      ),
    );
  }

  Widget _buildSection(String title, String body) {
    return Padding(
      padding: const EdgeInsets.only(bottom: 12),
      child: Column(
        crossAxisAlignment: CrossAxisAlignment.start,
        children: [
          Text(
            title,
            style: const TextStyle(fontWeight: FontWeight.w800, fontSize: 13, color: SkillHubColors.textPrimary),
          ),
          const SizedBox(height: 4),
          Text(
            body,
            style: const TextStyle(fontSize: 12, color: Color(0xFF334155), height: 1.45),
          ),
        ],
      ),
    );
  }
}
