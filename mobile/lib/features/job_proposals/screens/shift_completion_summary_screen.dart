import 'package:cani/app/cani_tokens.dart';
import 'package:cani/app/home_screen.dart';
import 'package:flutter/material.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';

import '../data/proposal_repository.dart';
import '../models/proposal_models.dart';
import '../widgets/shift_workflow_stepper.dart';
import 'rate_eo_screen.dart';

/// Màn hình Tổng kết Hoàn thành Ca (sau khi kết ca; đánh giá Ban tổ chức không bắt buộc).
class ShiftCompletionSummaryScreen extends ConsumerStatefulWidget {
  final ShiftAssignmentItem assignment;
  final double? checkoutHoursWorked;
  final int? workerSubmittedRating;

  const ShiftCompletionSummaryScreen({
    super.key,
    required this.assignment,
    this.checkoutHoursWorked,
    this.workerSubmittedRating,
  });

  @override
  ConsumerState<ShiftCompletionSummaryScreen> createState() =>
      _ShiftCompletionSummaryScreenState();
}

class _ShiftCompletionSummaryScreenState
    extends ConsumerState<ShiftCompletionSummaryScreen> {
  late ShiftAssignmentItem _assignment;
  int? _submittedRating;

  @override
  void initState() {
    super.initState();
    _assignment = widget.assignment;
    _submittedRating = widget.workerSubmittedRating;
  }

  String _formatHm(DateTime dt) {
    final h = dt.hour.toString().padLeft(2, '0');
    final m = dt.minute.toString().padLeft(2, '0');
    return '$h:$m';
  }

  String _formatDate(DateTime dt) {
    final d = dt.day.toString().padLeft(2, '0');
    final m = dt.month.toString().padLeft(2, '0');
    return '$d/$m/${dt.year}';
  }

  String _formatHours(double hours) {
    return ((hours * 10 - (hours * 10).round()).abs() < 0.001)
        ? hours.toStringAsFixed(1)
        : hours.toStringAsFixed(2);
  }

  double _resolveEffectiveHours(ShiftAssignmentItem a) {
    if (widget.checkoutHoursWorked != null && widget.checkoutHoursWorked! > 0) {
      return widget.checkoutHoursWorked!;
    }
    return a.resolveEffectiveHours() ?? a.plannedHours;
  }

  double _resolveActualCalculatedPay(ShiftAssignmentItem a, double effectiveHours) {
    if (a.actualTotalPay != null && a.actualTotalPay! > 0) {
      return a.actualTotalPay!;
    }
    if (widget.checkoutHoursWorked != null &&
        widget.checkoutHoursWorked! > 0 &&
        (a.hoursWorked == null || a.hoursWorked! <= 0) &&
        a.hourlyWage > 0) {
      return (a.hourlyWage * effectiveHours +
              a.allowance +
              a.emergencyBonus)
          .roundToDouble();
    }
    return a.resolveActualPay();
  }

  bool _isPaymentFullySettled(ShiftAssignmentItem a) =>
      a.paymentStatus == 'CONFIRMED_FULL' ||
      a.workerConfirmStatus == 'RECEIVED_FULL';

  void _goToAssignmentsList(BuildContext context) {
    ref.invalidate(assignmentsListProvider);
    ref.invalidate(incomeSummaryProvider);
    ref.read(homeTabIndexProvider.notifier).state = 1;
    final navigator = Navigator.of(context);
    if (navigator.canPop()) {
      navigator.popUntil((route) => route.isFirst);
    }
  }

  Future<void> _openOptionalRating(ShiftAssignmentItem a) async {
    final rating = await Navigator.push<int>(
      context,
      MaterialPageRoute(
        builder: (_) => RateEoScreen(
          assignment: a,
          checkoutHoursWorked: widget.checkoutHoursWorked,
          popWithRatingOnSuccess: true,
        ),
      ),
    );
    if (rating != null && mounted) {
      setState(() => _submittedRating = rating);
    }
  }

  @override
  Widget build(BuildContext context) {
    final liveList = ref.watch(assignmentsListProvider).valueOrNull;
    if (liveList != null) {
      final liveIdx = liveList.indexWhere((item) => item.assignmentId == _assignment.assignmentId);
      if (liveIdx != -1) {
        _assignment = liveList[liveIdx];
      }
    }

    final cani = Theme.of(context).cani;
    final isDark = Theme.of(context).brightness == Brightness.dark;
    final a = _assignment;
    final isReviewed = a.hasWorkerReviewed == true || _submittedRating != null;

    final effectiveHours = _resolveEffectiveHours(a);
    final hoursStr = _formatHours(effectiveHours);
    final calculatedPay = _resolveActualCalculatedPay(a, effectiveHours);
    final finalPay = a.declaredAmount > 0 ? a.declaredAmount : calculatedPay;
    final extraPay = a.allowance + a.emergencyBonus;
    final baseHourlyAmount = (a.hourlyWage * effectiveHours).roundToDouble();

    final checkinStr = a.checkinTime != null ? _formatHm(a.checkinTime!) : _formatHm(a.startTime);
    final checkoutStr = a.checkoutTime != null ? _formatHm(a.checkoutTime!) : _formatHm(a.endTime);
    final performedSkill =
        (a.confirmedPerformedSkillName != null && a.confirmedPerformedSkillName!.trim().isNotEmpty)
            ? a.confirmedPerformedSkillName!.trim()
            : (a.performedSkillName != null && a.performedSkillName!.trim().isNotEmpty
                ? a.performedSkillName!.trim()
                : null);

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
          'Tổng kết hoàn thành ca',
          style: TextStyle(fontSize: 15, fontWeight: FontWeight.w800, color: cani.textMain),
        ),
        centerTitle: true,
      ),
      body: SingleChildScrollView(
        padding: const EdgeInsets.fromLTRB(16, 16, 16, 24),
        child: Column(
          crossAxisAlignment: CrossAxisAlignment.stretch,
          children: [
            // 1. Khối Header chúc mừng
            Container(
              padding: const EdgeInsets.all(20),
              decoration: BoxDecoration(
                color: cani.surface,
                borderRadius: BorderRadius.circular(18),
                border: Border.all(color: cani.success.withValues(alpha: 0.35)),
                boxShadow: [
                  BoxShadow(
                    color: isDark
                        ? Colors.black.withValues(alpha: 0.18)
                        : const Color(0xFF0F172A).withValues(alpha: 0.04),
                    blurRadius: 14,
                    offset: const Offset(0, 4),
                  ),
                ],
              ),
              child: Column(
                children: [
                  Container(
                    width: 64,
                    height: 64,
                    decoration: BoxDecoration(
                      color: cani.successBg,
                      shape: BoxShape.circle,
                    ),
                    child: Icon(Icons.check_circle_rounded, color: cani.success, size: 40),
                  ),
                  const SizedBox(height: 14),
                  Text(
                    'Hoàn thành ca làm việc!',
                    textAlign: TextAlign.center,
                    style: TextStyle(
                      fontSize: 19,
                      fontWeight: FontWeight.w900,
                      color: cani.textMain,
                    ),
                  ),
                  const SizedBox(height: 4),
                  Text(
                    isReviewed
                        ? 'Bạn đã hoàn tất trọn vẹn quy trình 6/6 bước'
                        : 'Đã hoàn tất điểm danh kết ca làm việc',
                    textAlign: TextAlign.center,
                    style: TextStyle(
                      fontSize: 13,
                      fontWeight: FontWeight.w700,
                      color: cani.success,
                    ),
                  ),
                  const SizedBox(height: 14),
                  Container(
                    width: double.infinity,
                    padding: const EdgeInsets.symmetric(horizontal: 14, vertical: 10),
                    decoration: BoxDecoration(
                      color: cani.canvas,
                      borderRadius: BorderRadius.circular(12),
                      border: Border.all(color: cani.border),
                    ),
                    child: Column(
                      children: [
                        Text(
                          a.jobType,
                          textAlign: TextAlign.center,
                          style: TextStyle(
                            fontSize: 14.5,
                            fontWeight: FontWeight.w800,
                            color: cani.textMain,
                          ),
                        ),
                        const SizedBox(height: 3),
                        Text(
                          a.eventName,
                          textAlign: TextAlign.center,
                          style: TextStyle(
                            fontSize: 13,
                            fontWeight: FontWeight.w600,
                            color: cani.brand,
                          ),
                        ),
                        const SizedBox(height: 4),
                        Text(
                          'Ngày tổ chức: ${_formatDate(a.startTime)}',
                          style: TextStyle(fontSize: 12, color: cani.textMuted),
                        ),
                      ],
                    ),
                  ),
                ],
              ),
            ),
            const SizedBox(height: 14),

            // 2. Thẻ Thời gian & Thu nhập thực tế
            _SummaryCard(
              cani: cani,
              isDark: isDark,
              icon: Icons.payments_outlined,
              title: 'Thời gian & Thu nhập thực tế',
              child: Column(
                children: [
                  _SummaryRow(
                    cani: cani,
                    label: 'Giờ vào ca → Giờ kết ca',
                    value: '$checkinStr → $checkoutStr',
                  ),
                  const SizedBox(height: 8),
                  _SummaryRow(
                    cani: cani,
                    label: 'Tổng thời gian làm việc thực tế',
                    value: '$hoursStr giờ',
                  ),
                  const SizedBox(height: 8),
                  _SummaryRow(
                    cani: cani,
                    label: 'Đơn giá × Giờ thực tế (${formatVndCurrency(a.hourlyWage)}/giờ × $hoursStr giờ)',
                    value: formatVndCurrency(baseHourlyAmount),
                  ),
                  if (extraPay > 0) ...[
                    const SizedBox(height: 8),
                    _SummaryRow(
                      cani: cani,
                      label: 'Phụ cấp / Thưởng khẩn cấp',
                      value: '+${formatVndCurrency(extraPay)}',
                      valueColor: cani.brand,
                    ),
                  ],
                  Divider(height: 20, color: cani.border),
                  Row(
                    mainAxisAlignment: MainAxisAlignment.spaceBetween,
                    children: [
                      Expanded(
                        child: Text(
                          'Thù lao thực nhận',
                          style: TextStyle(
                            fontSize: 13.5,
                            fontWeight: FontWeight.w800,
                            color: cani.textMain,
                          ),
                        ),
                      ),
                      Text(
                        formatVndCurrency(finalPay),
                        style: TextStyle(
                          fontSize: 17,
                          fontWeight: FontWeight.w900,
                          color: cani.success,
                        ),
                      ),
                    ],
                  ),
                  const SizedBox(height: 10),
                  Row(
                    mainAxisAlignment: MainAxisAlignment.spaceBetween,
                    children: [
                      Text(
                        'Trạng thái đối soát',
                        style: TextStyle(fontSize: 12.5, color: cani.textMuted),
                      ),
                      Container(
                        padding: const EdgeInsets.symmetric(horizontal: 10, vertical: 4),
                        decoration: BoxDecoration(
                          color: _isPaymentFullySettled(a) ? cani.successBg : cani.warningBg,
                          borderRadius: BorderRadius.circular(999),
                        ),
                        child: Text(
                          _isPaymentFullySettled(a) ? 'Đã nhận đủ' : 'Chờ đối soát',
                          style: TextStyle(
                            fontSize: 11.5,
                            fontWeight: FontWeight.w700,
                            color: _isPaymentFullySettled(a) ? cani.success : cani.warning,
                          ),
                        ),
                      ),
                    ],
                  ),
                ],
              ),
            ),
            const SizedBox(height: 14),

            // 3. Thẻ Ghi nhận & Đánh giá 2 chiều
            _SummaryCard(
              cani: cani,
              isDark: isDark,
              icon: Icons.workspace_premium_outlined,
              title: 'Ghi nhận & Đánh giá 2 chiều',
              child: Column(
                crossAxisAlignment: CrossAxisAlignment.start,
                children: [
                  Container(
                    width: double.infinity,
                    padding: const EdgeInsets.all(12),
                    decoration: BoxDecoration(
                      color: a.spExperienceAwarded
                          ? cani.successBg
                          : (performedSkill != null ? cani.brandSoft : cani.canvas),
                      borderRadius: BorderRadius.circular(12),
                      border: (!a.spExperienceAwarded && performedSkill == null)
                          ? Border.all(color: cani.border)
                          : null,
                    ),
                    child: Row(
                      crossAxisAlignment: CrossAxisAlignment.start,
                      children: [
                        Icon(
                          a.spExperienceAwarded
                              ? Icons.military_tech_rounded
                              : (performedSkill != null
                                  ? Icons.schedule_rounded
                                  : Icons.check_circle_outline_rounded),
                          size: 22,
                          color: a.spExperienceAwarded
                              ? cani.success
                              : (performedSkill != null ? cani.brand : cani.textMuted),
                        ),
                        const SizedBox(width: 10),
                        Expanded(
                          child: Column(
                            crossAxisAlignment: CrossAxisAlignment.start,
                            children: [
                              if (a.spExperienceAwarded) ...[
                                Text(
                                  '+20 điểm kỹ năng đã được cộng',
                                  style: TextStyle(
                                    fontSize: 13,
                                    fontWeight: FontWeight.w800,
                                    color: cani.success,
                                  ),
                                ),
                                if (performedSkill != null) ...[
                                  const SizedBox(height: 2),
                                  Text(
                                    'Kỹ năng thực hiện: $performedSkill',
                                    style: TextStyle(
                                      fontSize: 12,
                                      fontWeight: FontWeight.w600,
                                      color: cani.textBody,
                                    ),
                                  ),
                                ],
                              ] else if (performedSkill != null) ...[
                                Text(
                                  'Chờ Ban tổ chức xác nhận công (+20 điểm kỹ năng)',
                                  style: TextStyle(
                                    fontSize: 12.5,
                                    fontWeight: FontWeight.w800,
                                    color: cani.brand,
                                  ),
                                ),
                                const SizedBox(height: 2),
                                Text(
                                  'Kỹ năng: $performedSkill · Hệ thống tự động ghi nhận sau 24 giờ nếu không phát sinh tranh chấp.',
                                  style: TextStyle(
                                    fontSize: 11.5,
                                    fontWeight: FontWeight.w500,
                                    color: cani.textBody,
                                    height: 1.35,
                                  ),
                                ),
                              ] else ...[
                                Text(
                                  'Ca phổ thông (không tính điểm kỹ năng chuyên môn)',
                                  style: TextStyle(
                                    fontSize: 12.5,
                                    fontWeight: FontWeight.w700,
                                    color: cani.textMain,
                                  ),
                                ),
                                const SizedBox(height: 2),
                                Text(
                                  'Đã ghi nhận +1 ca hoàn thành vào hồ sơ hoạt động của bạn.',
                                  style: TextStyle(
                                    fontSize: 11.5,
                                    color: cani.textMuted,
                                  ),
                                ),
                              ],
                            ],
                          ),
                        ),
                      ],
                    ),
                  ),
                  const SizedBox(height: 12),
                  _ReviewRow(
                    cani: cani,
                    title: 'Đánh giá bạn đã gửi Ban tổ chức',
                    rating: _submittedRating,
                    fallbackStatus: isReviewed
                        ? 'Đã gửi đánh giá'
                        : 'Chưa gửi đánh giá (không bắt buộc)',
                  ),
                  Divider(height: 20, color: cani.border),
                  _ReviewRow(
                    cani: cani,
                    title: 'Đánh giá từ Ban tổ chức dành cho bạn',
                    rating: (a.eoRating != null && a.eoRating! > 0) ? a.eoRating : null,
                    comment: a.eoReviewComment,
                    fallbackStatus: 'Chờ Ban tổ chức đánh giá',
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
              if (!isReviewed) ...[
                OutlinedButton.icon(
                  onPressed: () => _openOptionalRating(a),
                  icon: const Icon(Icons.star_outline_rounded, size: 18),
                  label: const Text(
                    'Đánh giá Ban tổ chức (Không bắt buộc)',
                    style: TextStyle(
                      fontSize: 13,
                      fontWeight: FontWeight.w700,
                    ),
                  ),
                  style: OutlinedButton.styleFrom(
                    backgroundColor: cani.warningBg,
                    foregroundColor: cani.textMain,
                    iconColor: isDark ? cani.warning : cani.textBody,
                    padding: const EdgeInsets.symmetric(vertical: 12),
                    side: BorderSide(color: cani.warning.withValues(alpha: 0.55)),
                    shape: RoundedRectangleBorder(borderRadius: BorderRadius.circular(12)),
                  ),
                ),
                const SizedBox(height: 10),
              ],
              Row(
                children: [
                  Expanded(
                    child: OutlinedButton(
                      onPressed: () => Navigator.pop(context, true),
                      style: OutlinedButton.styleFrom(
                        padding: const EdgeInsets.symmetric(vertical: 13, horizontal: 8),
                        side: BorderSide(color: cani.border),
                        shape: RoundedRectangleBorder(borderRadius: BorderRadius.circular(12)),
                      ),
                      child: Text(
                        'Quay lại chi tiết ca',
                        maxLines: 1,
                        overflow: TextOverflow.ellipsis,
                        style: TextStyle(
                          fontSize: 12.5,
                          fontWeight: FontWeight.w700,
                          color: cani.textMain,
                        ),
                      ),
                    ),
                  ),
                  const SizedBox(width: 10),
                  Expanded(
                    child: FilledButton(
                      onPressed: () => _goToAssignmentsList(context),
                      style: FilledButton.styleFrom(
                        backgroundColor: cani.brand,
                        padding: const EdgeInsets.symmetric(vertical: 13, horizontal: 8),
                        shape: RoundedRectangleBorder(borderRadius: BorderRadius.circular(12)),
                      ),
                      child: const Text(
                        'Về danh sách ca làm',
                        maxLines: 1,
                        overflow: TextOverflow.ellipsis,
                        style: TextStyle(fontSize: 12.5, fontWeight: FontWeight.w800),
                      ),
                    ),
                  ),
                ],
              ),
            ],
          ),
        ),
      ),
    );
  }
}

class _SummaryCard extends StatelessWidget {
  final CaniTokens cani;
  final bool isDark;
  final IconData icon;
  final String title;
  final Widget child;

  const _SummaryCard({
    required this.cani,
    required this.isDark,
    required this.icon,
    required this.title,
    required this.child,
  });

  @override
  Widget build(BuildContext context) {
    return Container(
      padding: const EdgeInsets.all(16),
      decoration: BoxDecoration(
        color: cani.surface,
        borderRadius: BorderRadius.circular(18),
        border: Border.all(color: cani.border),
        boxShadow: [
          BoxShadow(
            color: isDark
                ? Colors.black.withValues(alpha: 0.16)
                : const Color(0xFF0F172A).withValues(alpha: 0.03),
            blurRadius: 12,
            offset: const Offset(0, 4),
          ),
        ],
      ),
      child: Column(
        crossAxisAlignment: CrossAxisAlignment.start,
        children: [
          Row(
            children: [
              Container(
                padding: const EdgeInsets.all(7),
                decoration: BoxDecoration(
                  color: cani.brandSoft,
                  borderRadius: BorderRadius.circular(10),
                ),
                child: Icon(icon, size: 18, color: cani.brand),
              ),
              const SizedBox(width: 10),
              Expanded(
                child: Text(
                  title,
                  style: TextStyle(
                    fontSize: 14.5,
                    fontWeight: FontWeight.w800,
                    color: cani.textMain,
                  ),
                ),
              ),
            ],
          ),
          const SizedBox(height: 14),
          child,
        ],
      ),
    );
  }
}

class _SummaryRow extends StatelessWidget {
  final CaniTokens cani;
  final String label;
  final String value;
  final Color? valueColor;

  const _SummaryRow({
    required this.cani,
    required this.label,
    required this.value,
    this.valueColor,
  });

  @override
  Widget build(BuildContext context) {
    return Row(
      crossAxisAlignment: CrossAxisAlignment.start,
      mainAxisAlignment: MainAxisAlignment.spaceBetween,
      children: [
        Expanded(
          child: Text(
            label,
            style: TextStyle(fontSize: 12.5, color: cani.textMuted),
          ),
        ),
        const SizedBox(width: 12),
        Text(
          value,
          textAlign: TextAlign.right,
          style: TextStyle(
            fontSize: 13,
            fontWeight: FontWeight.w700,
            color: valueColor ?? cani.textMain,
          ),
        ),
      ],
    );
  }
}

class _ReviewRow extends StatelessWidget {
  final CaniTokens cani;
  final String title;
  final int? rating;
  final String? comment;
  final String fallbackStatus;

  const _ReviewRow({
    required this.cani,
    required this.title,
    this.rating,
    this.comment,
    required this.fallbackStatus,
  });

  @override
  Widget build(BuildContext context) {
    return Column(
      crossAxisAlignment: CrossAxisAlignment.start,
      children: [
        Text(
          title,
          style: TextStyle(fontSize: 12.5, color: cani.textMuted, fontWeight: FontWeight.w600),
        ),
        const SizedBox(height: 6),
        if (rating != null) ...[
          Row(
            children: [
              ...List.generate(5, (i) {
                return Icon(
                  i < rating! ? Icons.star_rounded : Icons.star_border_rounded,
                  size: 18,
                  color: cani.warning,
                );
              }),
              const SizedBox(width: 8),
              Text(
                '$rating/5 sao',
                style: TextStyle(fontSize: 13, fontWeight: FontWeight.w800, color: cani.textMain),
              ),
            ],
          ),
          if (comment != null && comment!.trim().isNotEmpty) ...[
            const SizedBox(height: 6),
            Container(
              width: double.infinity,
              padding: const EdgeInsets.all(10),
              decoration: BoxDecoration(
                color: cani.canvas,
                borderRadius: BorderRadius.circular(10),
                border: Border.all(color: cani.border),
              ),
              child: Text(
                '"${comment!.trim()}"',
                style: TextStyle(
                  fontSize: 12.2,
                  color: cani.textBody,
                  fontStyle: FontStyle.italic,
                  height: 1.35,
                ),
              ),
            ),
          ],
        ] else
          Text(
            fallbackStatus,
            style: TextStyle(
              fontSize: 13,
              fontWeight: FontWeight.w700,
              color: cani.textBody,
            ),
          ),
      ],
    );
  }
}
