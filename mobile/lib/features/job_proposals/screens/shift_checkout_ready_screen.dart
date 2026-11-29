import 'package:cani/app/cani_tokens.dart';
import 'package:flutter/material.dart';

import '../models/proposal_models.dart';
import '../widgets/shift_workflow_stepper.dart';
import 'attendance_qr_scanner_screen.dart';

/// Bước 5: Màn hình Xác nhận Thù lao & Chuẩn bị Kết ca.
/// Tách riêng bước sau khi xác nhận thù lao để Worker chủ động bấm mở camera quét QR kết ca khi sẵn sàng.
class ShiftCheckoutReadyScreen extends StatelessWidget {
  final ShiftAssignmentItem assignment;
  final String confirmStatus;
  final String? fallbackProofImageUrl;

  const ShiftCheckoutReadyScreen({
    super.key,
    required this.assignment,
    required this.confirmStatus,
    this.fallbackProofImageUrl,
  });

  bool get _isIssueReport =>
      confirmStatus == 'RECEIVED_PARTIAL' || confirmStatus == 'NOT_RECEIVED';

  void _openCheckoutScanner(BuildContext context) {
    Navigator.pushReplacement(
      context,
      MaterialPageRoute(
        builder: (_) => AttendanceQrScannerScreen(
          assignment: assignment,
          isCheckin: false,
          proofImageUrl: fallbackProofImageUrl ?? assignment.proofImageUrl,
        ),
      ),
    );
  }

  @override
  Widget build(BuildContext context) {
    final cani = Theme.of(context).cani;
    final isDark = Theme.of(context).brightness == Brightness.dark;
    final isPaymentConfirmed = isAssignmentPaymentConfirmed(assignment);
    final amount = assignment.declaredAmount > 0
        ? assignment.declaredAmount
        : assignment.resolveActualPay();

    final statusTitle = confirmStatus == 'NOT_RECEIVED'
        ? 'Đã ghi nhận phản hồi chưa nhận thù lao'
        : (confirmStatus == 'RECEIVED_PARTIAL'
            ? 'Đã ghi nhận phản hồi nhận một phần thù lao'
            : 'Đã xác nhận nhận đủ thù lao!');

    final statusSubtitle = _isIssueReport
        ? 'Hệ thống đã lưu lại phản hồi đối soát của bạn. Bạn vẫn có thể tiến hành quét QR Kết ca để ghi nhận giờ công hoàn thành.'
        : 'Hai bên đã đối soát xong thù lao cho ca làm việc. Bạn đã sẵn sàng thực hiện bước quét QR Kết ca.';

    return Scaffold(
      backgroundColor: cani.canvas,
      appBar: AppBar(
        backgroundColor: cani.surface,
        elevation: 0,
        scrolledUnderElevation: 0.5,
        surfaceTintColor: Colors.transparent,
        bottom: PreferredSize(
          preferredSize: const Size.fromHeight(1),
          child: Container(height: 1, color: cani.border),
        ),
        leading: IconButton(
          icon: Icon(Icons.arrow_back_ios_new_rounded, size: 19, color: cani.textMain),
          onPressed: () => Navigator.pop(context, true),
        ),
        title: Text(
          'Chuẩn bị kết ca · Bước 5/6',
          style: TextStyle(fontSize: 15, fontWeight: FontWeight.w800, color: cani.textMain),
        ),
        centerTitle: true,
      ),
      body: SingleChildScrollView(
        padding: const EdgeInsets.fromLTRB(16, 16, 16, 24),
        child: Column(
          crossAxisAlignment: CrossAxisAlignment.stretch,
          children: [
            Container(
              padding: const EdgeInsets.all(14),
              decoration: BoxDecoration(
                color: cani.surface,
                borderRadius: BorderRadius.circular(16),
                border: Border.all(color: cani.border),
              ),
              child: ShiftWorkflowStepper(
                isExpired: false,
                isCheckedIn: true,
                isWorkReady: true,
                isEoConfirmed: true,
                isPaymentConfirmed: isPaymentConfirmed,
                isCompleted: false,
                isReviewed: assignment.hasWorkerReviewed == true,
                forcedCurrentStep: 5,
              ),
            ),
            const SizedBox(height: 14),
            Container(
              padding: const EdgeInsets.all(20),
              decoration: BoxDecoration(
                color: cani.surface,
                borderRadius: BorderRadius.circular(18),
                border: Border.all(
                  color: (_isIssueReport ? cani.warning : cani.success).withValues(alpha: 0.35),
                ),
                boxShadow: [
                  BoxShadow(
                    color: isDark
                        ? Colors.black.withValues(alpha: 0.16)
                        : const Color(0xFF0F172A).withValues(alpha: 0.04),
                    blurRadius: 14,
                    offset: const Offset(0, 4),
                  ),
                ],
              ),
              child: Column(
                children: [
                  Container(
                    width: 60,
                    height: 60,
                    decoration: BoxDecoration(
                      color: _isIssueReport ? cani.warningBg : cani.successBg,
                      shape: BoxShape.circle,
                    ),
                    child: Icon(
                      _isIssueReport ? Icons.info_outline_rounded : Icons.verified_rounded,
                      color: _isIssueReport ? cani.warning : cani.success,
                      size: 34,
                    ),
                  ),
                  const SizedBox(height: 14),
                  Text(
                    statusTitle,
                    textAlign: TextAlign.center,
                    style: TextStyle(
                      fontSize: 17,
                      fontWeight: FontWeight.w900,
                      color: cani.textMain,
                    ),
                  ),
                  const SizedBox(height: 6),
                  Text(
                    statusSubtitle,
                    textAlign: TextAlign.center,
                    style: TextStyle(
                      fontSize: 13,
                      height: 1.45,
                      color: cani.textMuted,
                    ),
                  ),
                  const SizedBox(height: 16),
                  Container(
                    width: double.infinity,
                    padding: const EdgeInsets.all(14),
                    decoration: BoxDecoration(
                      color: cani.canvas,
                      borderRadius: BorderRadius.circular(12),
                      border: Border.all(color: cani.border),
                    ),
                    child: Column(
                      children: [
                        _InfoLine(
                          cani: cani,
                          label: 'Vị trí & Sự kiện',
                          value: '${assignment.jobType} · ${assignment.eventName}',
                        ),
                        const SizedBox(height: 8),
                        _InfoLine(
                          cani: cani,
                          label: 'Thù lao ghi nhận',
                          value: formatVndCurrency(amount),
                          valueColor: _isIssueReport ? cani.warning : cani.success,
                        ),
                      ],
                    ),
                  ),
                ],
              ),
            ),
            const SizedBox(height: 14),
            Container(
              padding: const EdgeInsets.all(14),
              decoration: BoxDecoration(
                color: cani.brandSoft,
                borderRadius: BorderRadius.circular(14),
                border: Border.all(color: cani.brand.withValues(alpha: 0.25)),
              ),
              child: Row(
                crossAxisAlignment: CrossAxisAlignment.start,
                children: [
                  Icon(Icons.qr_code_scanner_rounded, color: cani.brand, size: 22),
                  const SizedBox(width: 10),
                  Expanded(
                    child: Text(
                      'Bước tiếp theo: Khi đã sẵn sàng kết thúc ca làm việc, hãy gặp Ban tổ chức và nhấn nút bên dưới để mở camera quét mã QR Kết ca.',
                      style: TextStyle(
                        fontSize: 12.5,
                        fontWeight: FontWeight.w600,
                        color: cani.brand,
                        height: 1.4,
                      ),
                    ),
                  ),
                ],
              ),
            ),
          ],
        ),
      ),
      bottomNavigationBar: Container(
        padding: const EdgeInsets.fromLTRB(16, 12, 16, 14),
        decoration: BoxDecoration(
          color: cani.surface,
          border: Border(top: BorderSide(color: cani.border)),
        ),
        child: SafeArea(
          top: false,
          child: Column(
            mainAxisSize: MainAxisSize.min,
            crossAxisAlignment: CrossAxisAlignment.stretch,
            children: [
              Container(
                height: 50,
                decoration: BoxDecoration(
                  gradient: LinearGradient(
                    colors: cani.brandGradient,
                    begin: Alignment.centerLeft,
                    end: Alignment.centerRight,
                  ),
                  borderRadius: BorderRadius.circular(14),
                ),
                child: ElevatedButton.icon(
                  onPressed: () => _openCheckoutScanner(context),
                  icon: const Icon(Icons.qr_code_scanner_rounded, size: 19, color: Colors.white),
                  label: const Text(
                    'MỞ CAMERA QUÉT QR KẾT CA (BƯỚC 5)',
                    style: TextStyle(fontSize: 13.5, fontWeight: FontWeight.w800, color: Colors.white),
                  ),
                  style: ElevatedButton.styleFrom(
                    backgroundColor: Colors.transparent,
                    shadowColor: Colors.transparent,
                    shape: RoundedRectangleBorder(borderRadius: BorderRadius.circular(14)),
                  ),
                ),
              ),
              const SizedBox(height: 8),
              OutlinedButton(
                onPressed: () => Navigator.pop(context, true),
                style: OutlinedButton.styleFrom(
                  padding: const EdgeInsets.symmetric(vertical: 12),
                  side: BorderSide(color: cani.border),
                  shape: RoundedRectangleBorder(borderRadius: BorderRadius.circular(12)),
                ),
                child: Text(
                  'Quay lại chi tiết ca làm',
                  style: TextStyle(fontSize: 13, fontWeight: FontWeight.w700, color: cani.textMain),
                ),
              ),
            ],
          ),
        ),
      ),
    );
  }
}

class _InfoLine extends StatelessWidget {
  final CaniTokens cani;
  final String label;
  final String value;
  final Color? valueColor;

  const _InfoLine({
    required this.cani,
    required this.label,
    required this.value,
    this.valueColor,
  });

  @override
  Widget build(BuildContext context) {
    return Row(
      mainAxisAlignment: MainAxisAlignment.spaceBetween,
      children: [
        Text(
          label,
          style: TextStyle(fontSize: 12.5, color: cani.textMuted),
        ),
        const SizedBox(width: 10),
        Flexible(
          child: Text(
            value,
            textAlign: TextAlign.end,
            style: TextStyle(
              fontSize: 13,
              fontWeight: FontWeight.w800,
              color: valueColor ?? cani.textMain,
            ),
          ),
        ),
      ],
    );
  }
}
