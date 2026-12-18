import 'package:cani/app/cani_tokens.dart';
import 'package:cani/core/utils/app_error_formatter.dart';
import 'package:flutter/material.dart';

import '../data/proposal_repository.dart';
import '../models/invite_preview.dart';
import 'shift_workflow_stepper.dart';

/// Dialog nhập mã mời tham gia ca làm việc.
///
/// Quản lý vòng đời [TextEditingController] trong [State.dispose] để tránh
/// dispose controller trước khi animation đóng dialog kết thúc.
class InviteCodeDialog extends StatefulWidget {
  final ProposalRepository repository;
  final String? initialCode;
  final String title;
  final double titleFontSize;

  const InviteCodeDialog({
    super.key,
    required this.repository,
    this.initialCode,
    this.title = 'Tham gia ca bằng Mã Mời',
    this.titleFontSize = 16,
  });

  static Future<bool?> show(
    BuildContext context, {
    required ProposalRepository repository,
    String? initialCode,
    String title = 'Tham gia ca bằng Mã Mời',
    double titleFontSize = 16,
  }) {
    return showDialog<bool>(
      context: context,
      barrierDismissible: false,
      builder: (_) => InviteCodeDialog(
        repository: repository,
        initialCode: initialCode,
        title: title,
        titleFontSize: titleFontSize,
      ),
    );
  }

  @override
  State<InviteCodeDialog> createState() => _InviteCodeDialogState();
}

class _InviteCodeDialogState extends State<InviteCodeDialog> {
  late final TextEditingController _controller;
  ({String code, InvitePreview details})? _preview;
  String? _error;
  bool _busy = false;

  @override
  void initState() {
    super.initState();
    _controller = TextEditingController(text: widget.initialCode);
    if (_controller.text.trim().isNotEmpty) {
      WidgetsBinding.instance.addPostFrameCallback((_) {
        if (mounted) _loadPreview();
      });
    }
  }

  @override
  void dispose() {
    _controller.dispose();
    super.dispose();
  }

  Future<void> _loadPreview() async {
    if (_busy) return;
    final code = _controller.text.trim().toUpperCase();
    if (code.isEmpty) {
      setState(() => _error = 'Vui lòng nhập mã mời.');
      return;
    }

    FocusScope.of(context).unfocus();
    setState(() {
      _error = null;
      _busy = true;
    });
    try {
      final details = await widget.repository.fetchInvitePreview(code);
      if (!mounted) return;
      setState(() {
        _preview = (code: code, details: details);
        _busy = false;
      });
    } catch (error) {
      _showError(error, 'Không thể tải thông tin sự kiện. Vui lòng thử lại.');
    }
  }

  Future<void> _confirmJoin() async {
    final preview = _preview;
    if (_busy || preview == null) return;

    setState(() {
      _error = null;
      _busy = true;
    });
    try {
      final joined = await widget.repository.joinViaInviteCode(preview.code);
      if (!joined) throw const RepositoryException('Chưa thể tham gia ca làm. Vui lòng thử lại.');
      if (mounted) Navigator.pop(context, true);
    } catch (error) {
      _showError(error, 'Chưa thể tham gia ca làm. Vui lòng thử lại.');
    }
  }

  void _showError(Object error, String fallback) {
    if (!mounted) return;
    setState(() {
      _busy = false;
      _error = AppErrorFormatter.format(error, fallback: fallback);
    });
  }

  @override
  Widget build(BuildContext context) {
    final theme = Theme.of(context);
    final cani = theme.cani;
    final preview = _preview?.details;
    final isJoining = _busy && preview != null;

    return PopScope(
      canPop: !isJoining,
      child: AlertDialog(
        scrollable: true,
        title: Text(
          preview == null ? widget.title : 'Xác nhận tham gia ca',
          style: TextStyle(fontWeight: FontWeight.bold, fontSize: widget.titleFontSize),
        ),
        content: Column(
          mainAxisSize: MainAxisSize.min,
          crossAxisAlignment: CrossAxisAlignment.start,
          children: [
            if (preview == null) ...[
              const Text('Nhập mã do Ban tổ chức cung cấp để xem thông tin sự kiện.'),
              const SizedBox(height: 12),
              TextField(
                controller: _controller,
                enabled: !_busy,
                textCapitalization: TextCapitalization.characters,
                onSubmitted: (_) => _loadPreview(),
                decoration: const InputDecoration(
                  hintText: 'CANI-XXXXXX',
                  border: OutlineInputBorder(),
                  prefixIcon: Icon(Icons.confirmation_number_outlined),
                ),
              ),
            ] else
              _InviteDetails(preview: preview),
            if (_busy) ...[
              const SizedBox(height: 12),
              const LinearProgressIndicator(),
            ],
            if (_error case final String error) ...[
              const SizedBox(height: 12),
              Text(error, style: TextStyle(color: theme.colorScheme.error)),
            ],
          ],
        ),
        actions: [
          TextButton(
            onPressed: isJoining ? null : () => Navigator.pop(context, false),
            child: const Text('Hủy'),
          ),
          if (preview != null)
            TextButton(
              onPressed: _busy ? null : () => setState(() {
                _preview = null;
                _error = null;
              }),
              child: const Text('Đổi mã'),
            ),
          FilledButton(
            onPressed: _busy ? null : (preview == null ? _loadPreview : _confirmJoin),
            style: FilledButton.styleFrom(backgroundColor: cani.brand),
            child: Text(preview == null ? 'Xem thông tin' : 'Xác nhận tham gia'),
          ),
        ],
      ),
    );
  }
}

class _InviteDetails extends StatelessWidget {
  const _InviteDetails({required this.preview});

  final InvitePreview preview;

  @override
  Widget build(BuildContext context) {
    final localizations = MaterialLocalizations.of(context);
    String formatTime(DateTime time) {
      final date = localizations.formatCompactDate(time);
      final hour = localizations.formatTimeOfDay(TimeOfDay.fromDateTime(time), alwaysUse24HourFormat: true);
      return '$hour, $date';
    }

    final details = [
      if (preview.jobType case final String job when job.trim().isNotEmpty) 'Ca làm: $job',
      if (preview.venueAddress case final String address when address.trim().isNotEmpty) 'Địa điểm: $address',
      if (preview.startTime case final DateTime start) 'Bắt đầu: ${formatTime(start)}',
      if (preview.endTime case final DateTime end) 'Kết thúc: ${formatTime(end)}',
      if (preview.hourlyWage case final num wage) 'Lương: ${formatVndCurrency(wage)}/giờ',
    ];
    return Column(
      crossAxisAlignment: CrossAxisAlignment.start,
      mainAxisSize: MainAxisSize.min,
      children: [
        Text(preview.eventName, style: Theme.of(context).textTheme.titleMedium),
        for (final detail in details)
          Padding(padding: const EdgeInsets.only(top: 6), child: Text(detail)),
      ],
    );
  }
}
