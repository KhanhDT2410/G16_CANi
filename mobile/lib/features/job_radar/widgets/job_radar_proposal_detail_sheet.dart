import 'package:cani/app/cani_tokens.dart';
import 'package:cani/core/constants/api_constants.dart';
import 'package:cani/features/job_proposals/models/proposal_models.dart';
import 'package:cani/features/job_proposals/widgets/eo_public_profile_sheet.dart';
import 'package:flutter/material.dart';

class JobProposalDetailBottomSheet extends StatelessWidget {
  const JobProposalDetailBottomSheet({
    super.key,
    required this.proposal,
    required this.onAccept,
    required this.onReject,
    required this.isAvailable,
  });

  final JobProposalItem proposal;
  final VoidCallback onAccept;
  final VoidCallback onReject;
  final bool isAvailable;

  static String _twoDigits(int value) => value.toString().padLeft(2, '0');

  static String _clock(DateTime date) =>
      '${_twoDigits(date.hour)}:${_twoDigits(date.minute)}';

  static String _date(DateTime date) =>
      '${_twoDigits(date.day)}/${_twoDigits(date.month)}/${date.year}';

  static String _money(double value) =>
      value.toInt().toString().replaceAllMapped(
        RegExp(r'(\d)(?=(\d{3})+(?!\d))'),
        (match) => '${match[1]}.',
      );

  @override
  Widget build(BuildContext context) {
    final theme = Theme.of(context);
    final cani = theme.cani;
    final p = proposal;
    final start = p.startTime;
    final end = p.endTime;
    final shiftTime = DateUtils.isSameDay(start, end)
        ? '${_clock(start)} – ${_clock(end)} · ${_date(start)}'
        : '${_clock(start)} · ${_date(start)} – ${_clock(end)} · ${_date(end)}';
    final arrival = p.arrivalTime;
    final expires = p.expiresAt;
    final organizer = p.eoName?.trim();
    final organizerId = p.eoId?.trim();
    final organizerName = organizer == null || organizer.isEmpty
        ? 'Ban tổ chức'
        : organizer;
    final conflictText = isAvailable
        ? p.isConflicting
              ? p.conflictReason ?? 'Bạn đã có ca nhận rồi.'
              : null
        : 'Lời mời đã hết hạn hoặc không còn khả dụng.';

    return SafeArea(
      top: false,
      child: ConstrainedBox(
        constraints: BoxConstraints(
          maxHeight: MediaQuery.sizeOf(context).height * .83,
        ),
        child: Column(
          mainAxisSize: MainAxisSize.min,
          children: [
            Flexible(
              child: SingleChildScrollView(
                padding: const EdgeInsets.fromLTRB(16, 0, 16, 16),
                child: Column(
                  crossAxisAlignment: CrossAxisAlignment.start,
                  children: [
                    _ProposalCover(imageUrl: p.imageUrl),
                    Text(
                      p.eventName,
                      style: theme.textTheme.titleLarge?.copyWith(
                        fontWeight: FontWeight.w800,
                      ),
                    ),
                    const SizedBox(height: 8),
                    Wrap(
                      spacing: 8,
                      runSpacing: 4,
                      children: [
                        if (p.jobType.isNotEmpty) Chip(label: Text(p.jobType)),
                        if (p.emergency) const Chip(label: Text('Ca khẩn cấp')),
                      ],
                    ),
                    if (organizerId != null && organizerId.isNotEmpty)
                      TextButton.icon(
                        onPressed: () => EoPublicProfileSheet.show(
                          context,
                          eoId: organizerId,
                          fallbackName: organizerName,
                        ),
                        icon: Icon(
                          p.eoVerified ? Icons.verified : Icons.apartment,
                        ),
                        label: Text('$organizerName · Xem hồ sơ'),
                      )
                    else if (organizer != null && organizer.isNotEmpty)
                      Text(organizer),
                    const SizedBox(height: 8),
                    if (p.venueAddress.trim().isNotEmpty)
                      Text(p.venueAddress, style: theme.textTheme.bodyMedium),
                    const SizedBox(height: 4),
                    Text(shiftTime, style: theme.textTheme.titleSmall),
                    if (arrival != null && arrival.isBefore(start))
                      Text('Có mặt lúc ${_clock(arrival)} · ${_date(arrival)}'),
                    if (expires != null)
                      Text(
                        'Phản hồi trước ${_clock(expires)} · ${_date(expires)}',
                        style: theme.textTheme.bodySmall,
                      ),
                    if (p.recommendationReasonVi case final reason?
                        when reason.trim().isNotEmpty) ...[
                      const SizedBox(height: 12),
                      _ProposalNotice(
                        text: reason,
                        background: cani.successBg,
                        color: cani.success,
                      ),
                    ],
                    if (p.description.trim().isNotEmpty) ...[
                      const SizedBox(height: 12),
                      Text(
                        'Mô tả công việc',
                        style: theme.textTheme.titleSmall,
                      ),
                      const SizedBox(height: 4),
                      Text(p.description),
                    ],
                    if (p.performedSkillName case final skill?
                        when skill.trim().isNotEmpty)
                      Padding(
                        padding: const EdgeInsets.only(top: 8),
                        child: Text('Kỹ năng chính: $skill'),
                      ),
                    if (p.requiredSkillNames.isNotEmpty ||
                        p.preferredSkillNames.isNotEmpty)
                      Wrap(
                        spacing: 8,
                        children: [
                          for (final skill in p.requiredSkillNames)
                            Chip(label: Text('Bắt buộc: $skill')),
                          for (final skill in p.preferredSkillNames)
                            Chip(label: Text('Ưu tiên: $skill')),
                        ],
                      ),
                    const SizedBox(height: 12),
                    _ProposalNotice(
                      text: 'Tổng ước tính ${_money(p.totalEstimatedPay)} đ',
                      detail: [
                        '${_money(p.hourlyWage)} đ/giờ',
                        if (p.allowance > 0) '${_money(p.allowance)} đ phụ cấp',
                        if (p.emergencyBonus > 0)
                          '${_money(p.emergencyBonus)} đ thưởng khẩn cấp',
                      ].join(' · '),
                      background: cani.brandSoft.withValues(alpha: .45),
                      color: cani.success,
                    ),
                    const SizedBox(height: 6),
                    Text(
                      'Ban tổ chức thanh toán thù lao trực tiếp sau ca.',
                      style: theme.textTheme.bodySmall,
                    ),
                  ],
                ),
              ),
            ),
            const Divider(height: 1),
            _ProposalActions(
              status: conflictText,
              onAccept: conflictText == null ? onAccept : null,
              onReject: isAvailable ? onReject : null,
            ),
          ],
        ),
      ),
    );
  }
}

class _ProposalActions extends StatelessWidget {
  const _ProposalActions({
    required this.status,
    required this.onAccept,
    required this.onReject,
  });

  final String? status;
  final VoidCallback? onAccept;
  final VoidCallback? onReject;

  @override
  Widget build(BuildContext context) {
    final cani = Theme.of(context).cani;
    return Padding(
      padding: const EdgeInsets.fromLTRB(16, 10, 16, 12),
      child: Column(
        children: [
          if (status case final message?) ...[
            Text(message, style: TextStyle(color: cani.warning)),
            const SizedBox(height: 6),
          ],
          Row(
            children: [
              Expanded(
                child: OutlinedButton(
                  onPressed: onReject ?? () => Navigator.pop(context),
                  style: onReject == null
                      ? null
                      : OutlinedButton.styleFrom(
                          foregroundColor: cani.danger,
                          side: BorderSide(
                            color: cani.danger.withValues(alpha: .65),
                          ),
                        ),
                  child: Text(onReject == null ? 'Đóng' : 'Từ chối'),
                ),
              ),
              const SizedBox(width: 10),
              Expanded(
                flex: 2,
                child: FilledButton(
                  onPressed: onAccept,
                  child: const Text('Nhận ca'),
                ),
              ),
            ],
          ),
        ],
      ),
    );
  }
}

class _ProposalCover extends StatelessWidget {
  const _ProposalCover({required this.imageUrl});

  final String? imageUrl;

  @override
  Widget build(BuildContext context) {
    final raw = imageUrl?.trim() ?? '';
    final uri = Uri.tryParse(raw);
    if (raw.isEmpty || uri == null) return const SizedBox.shrink();
    final resolved = Uri.parse(ApiConstants.baseUrl).resolveUri(uri);
    if (!resolved.isScheme('http') && !resolved.isScheme('https')) {
      return const SizedBox.shrink();
    }
    return Padding(
      padding: const EdgeInsets.only(bottom: 12),
      child: ClipRRect(
        borderRadius: BorderRadius.circular(12),
        child: Image.network(
          resolved.toString(),
          height: 132,
          width: double.infinity,
          fit: BoxFit.cover,
          semanticLabel: 'Ảnh bìa sự kiện',
          errorBuilder: (_, _, _) => const SizedBox.shrink(),
        ),
      ),
    );
  }
}

class _ProposalNotice extends StatelessWidget {
  const _ProposalNotice({
    required this.text,
    required this.background,
    required this.color,
    this.detail,
  });

  final String text;
  final Color background;
  final Color color;
  final String? detail;

  @override
  Widget build(BuildContext context) {
    final theme = Theme.of(context);
    return Container(
      width: double.infinity,
      padding: const EdgeInsets.all(12),
      decoration: BoxDecoration(
        color: background,
        borderRadius: BorderRadius.circular(12),
      ),
      child: Column(
        crossAxisAlignment: CrossAxisAlignment.start,
        children: [
          Text(
            text,
            style: theme.textTheme.titleSmall?.copyWith(
              color: color,
              fontWeight: FontWeight.w700,
            ),
          ),
          if (detail case final detail?)
            Text(detail, style: theme.textTheme.bodySmall),
        ],
      ),
    );
  }
}
